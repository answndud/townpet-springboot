package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.common.ModeratedContent;
import com.townpet.engagement.api.CommentModeration;
import com.townpet.member.api.MemberRegistration;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.publication.api.PublicationModeration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/moderation/users")
@PreAuthorize("hasRole('MODERATOR')")
class MemberModerationController {
  private final CredentialRepository credentials;
  private final MemberRegistration members;
  private final JdbcTemplate jdbc;
  private final PublicationModeration publications;
  private final CommentModeration comments;
  private final SessionRevocationService sessionRevocation;
  private final List<ModeratedContent> contents;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  MemberModerationController(
      CredentialRepository credentials,
      MemberRegistration members,
      JdbcTemplate jdbc,
      PublicationModeration publications,
      CommentModeration comments,
      SessionRevocationService sessionRevocation,
      List<ModeratedContent> contents,
      ApplicationEventPublisher events,
      Clock clock) {
    this.members = members;
    this.contents = contents;
    this.events = events;
    this.clock = clock;
    this.credentials = credentials;
    this.jdbc = jdbc;
    this.publications = publications;
    this.comments = comments;
    this.sessionRevocation = sessionRevocation;
  }

  @PostMapping({"/hide-content", "/restore-content"})
  @Transactional
  Response content(
      @RequestBody @Valid MemberRequest request,
      @CurrentMember UUID currentMemberId,
      jakarta.servlet.http.HttpServletRequest http) {
    // A member who deleted the account has no credential left, but may have left posts.
    boolean known =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM member_account WHERE id = ?)",
                Boolean.class,
                request.memberId()));
    if (!known) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    if (request.memberId().equals(currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot target self");
    }
    String action =
        http.getRequestURI().endsWith("restore-content") ? "RESTORE_CONTENT" : "HIDE_CONTENT";
    boolean restore = action.equals("RESTORE_CONTENT");
    // PostgreSQL keeps microseconds; the posts and the record must carry the same time.
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    int affected = publications.setAuthorContentVisibility(request.memberId(), restore);
    affected +=
        restore ? comments.showAllBy(request.memberId()) : comments.hideAllBy(request.memberId());
    if (restore) {
      List<Instant> hiddenAt = bulkHideTimes(request.memberId());
      for (ModeratedContent content : contents) {
        affected += content.showAllBy(request.memberId(), hiddenAt);
      }
    } else {
      for (ModeratedContent content : contents) {
        List<UUID> hidden = content.hideAllBy(request.memberId(), now);
        affected += hidden.size();
        for (UUID id : hidden) tellInvolved(content, id);
      }
    }
    recordAction(currentMemberId, request.memberId(), action, request.reason(), now);
    if (affected > 0 && credentials.findByMemberId(request.memberId()).isPresent()) {
      if (restore) {
        tell(request.memberId(), "숨겼던 글과 댓글이 다시 공개되었습니다", "이제 다른 회원도 볼 수 있습니다.");
      } else {
        tell(request.memberId(), "쓴 글과 댓글이 모두 숨겨졌습니다", "사유: " + request.reason());
      }
    }
    return new Response(request.memberId(), action, affected);
  }

  @PostMapping("/sanction")
  @Transactional
  Response sanction(
      @RequestBody @Valid MemberRequest request, @CurrentMember UUID currentMemberId) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (request.memberId().equals(currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot target self");
    }
    if ("MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot be sanctioned");
    }
    Instant now = Instant.now(clock);
    Instant until = request.days() == null ? null : now.plus(Duration.ofDays(request.days()));
    credential.suspend(until, request.reason());
    credentials.saveAndFlush(credential);
    recordAction(
        currentMemberId,
        request.memberId(),
        until == null ? "SANCTION" : "SUSPEND_" + request.days() + "_DAYS",
        request.reason(),
        now);
    sessionRevocation.revokeAllAfterCommit(request.memberId());
    return new Response(credential.getMemberId(), "SANCTION", 0);
  }

  @PostMapping("/lift-sanction")
  @Transactional
  Response liftSanction(
      @RequestBody @Valid MemberRequest request, @CurrentMember UUID currentMemberId) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    // Moderators are disabled outside this API, so it must not switch one back on.
    if (!credential.isSuspended(Instant.now(clock)) || "MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Member is not sanctioned");
    }
    credential.liftSuspension();
    credentials.saveAndFlush(credential);
    recordAction(
        currentMemberId,
        request.memberId(),
        "LIFT_SANCTION",
        request.reason(),
        Instant.now(clock));
    tell(request.memberId(), "이용 정지가 풀렸습니다", "다시 글과 댓글을 쓸 수 있습니다.");
    return new Response(credential.getMemberId(), "LIFT_SANCTION", 0);
  }

  /** Leaves a record and tells the member; the account stays as it is. */
  @PostMapping("/warn")
  @Transactional
  Response warn(@RequestBody @Valid MemberRequest request, @CurrentMember UUID currentMemberId) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if ("MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot be warned");
    }
    recordAction(
        currentMemberId, request.memberId(), "WARN", request.reason(), Instant.now(clock));
    tell(
        request.memberId(),
        "운영자가 경고했습니다",
        "사유: " + request.reason() + " 계속되면 이용이 정지될 수 있습니다.");
    return new Response(credential.getMemberId(), "WARN", 0);
  }

  /** For a name or an introduction that breaks the rules; the member may choose another at once. */
  @PostMapping({"/reset-nickname", "/reset-bio"})
  @Transactional
  Response resetProfile(
      @RequestBody @Valid MemberRequest request,
      @CurrentMember UUID currentMemberId,
      jakarta.servlet.http.HttpServletRequest http) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if ("MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot be reset");
    }
    boolean nickname = http.getRequestURI().endsWith("reset-nickname");
    Instant now = Instant.now(clock);
    if (nickname) members.resetNickname(request.memberId());
    else members.resetBio(request.memberId(), now);
    String action = nickname ? "RESET_NICKNAME" : "RESET_BIO";
    recordAction(currentMemberId, request.memberId(), action, request.reason(), now);
    tell(
        request.memberId(),
        nickname ? "운영자가 닉네임을 바꿨습니다" : "운영자가 소개를 지웠습니다",
        "사유: " + request.reason() + " 내 프로필에서 다시 정할 수 있습니다.");
    return new Response(request.memberId(), action, 0);
  }

  private void tellInvolved(ModeratedContent content, UUID id) {
    Set<UUID> involved = content.involvedMembers(id);
    if (involved.isEmpty()) return;
    String title = content.find(id).orElseThrow().title();
    for (UUID member : involved) {
      events.publishEvent(NotificationEvent.planTakenDown(member, title));
    }
  }

  private void tell(UUID member, String title, String body) {
    events.publishEvent(NotificationEvent.fromOperators(member, title, body));
  }

  private List<Instant> bulkHideTimes(UUID member) {
    return jdbc.query(
        "SELECT created_at FROM moderation_action WHERE target_member_id = ?"
            + " AND action = 'HIDE_CONTENT'",
        (row, index) -> row.getTimestamp("created_at").toInstant(),
        member);
  }

  private void recordAction(
      UUID actor, UUID targetMember, String action, String reason, Instant now) {
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type, target_id, action, reason, created_at) VALUES (?, ?, ?, 'MEMBER', ?, ?, ?, ?)",
        UUID.randomUUID(),
        actor,
        targetMember,
        targetMember,
        action,
        reason,
        Timestamp.from(now));
  }

  record MemberRequest(
      @NotNull UUID memberId,
      @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500)
          String reason,
      @Nullable @Min(1) @Max(365) Integer days) {}

  record Response(UUID memberId, String action, int affectedPublications) {}
}
