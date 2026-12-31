package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.operations.api.GuestInquiryAnswered;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('MODERATOR')")
class AdminOperationsController {
  private final CorrectionRequestRepository corrections;
  private final MemberDirectory members;
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  AdminOperationsController(
      CorrectionRequestRepository corrections,
      MemberDirectory members,
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    this.members = members;
    this.events = events;
    this.clock = clock;
    this.corrections = corrections;
    this.jdbc = jdbc;
  }

  @GetMapping("/corrections")
  List<CorrectionResponse> corrections() {
    List<CorrectionRequestEntity> found = corrections.findTop100ByOrderByCreatedAtDescIdDesc();
    Map<UUID, String> nicknames =
        members.nicknames(
            found.stream()
                .map(CorrectionRequestEntity::getMemberId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
    return found.stream()
        .map(correction -> response(correction, nicknames))
        .toList();
  }

  /** The member hears that it was handled. A guest gets the answer by mail, if there is one. */
  @PatchMapping("/corrections/{id}")
  @Transactional
  CorrectionResponse handle(
      @CurrentMember UUID moderator,
      @PathVariable UUID id,
      @Valid @RequestBody HandleRequest request) {
    CorrectionRequestEntity correction =
        corrections
            .findLockedById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!correction.getStatus().equals("OPEN")) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Already handled");
    }
    UUID member = correction.getMemberId();
    String answer =
        request.answer() == null || request.answer().isBlank() ? null : request.answer().trim();
    if (answer != null && member == null && !correction.hasReplyEmail()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The guest left no address");
    }
    correction.handle(request.status(), answer, moderator, Instant.now(clock));
    if (member == null) {
      correction.mailAnswer();
      if (answer != null) events.publishEvent(new GuestInquiryAnswered(id));
    } else {
      boolean done = request.status().equals("REVIEWED");
      events.publishEvent(
          new NotificationEvent(
              member,
              UuidV7.randomUuid(),
              null,
              "INQUIRY",
              answer != null
                  ? "보내신 문의에 답변이 왔습니다"
                  : done ? "보내신 문의를 처리했습니다" : "보내신 문의를 확인했습니다",
              "\""
                  + correction.getTitle()
                  + "\""
                  + (answer != null
                      ? " 문의에 운영자가 답변했습니다."
                      : done ? " 문의를 처리했습니다." : " 문의는 반영하지 않기로 했습니다."),
              "/contact/mine"));
    }
    return response(
        correction, member == null ? Map.of() : members.nicknames(List.of(member)));
  }

  /** For an answer that the mail server did not take. */
  @PostMapping("/corrections/{id}/mail")
  @Transactional
  CorrectionResponse mailAgain(@PathVariable UUID id) {
    CorrectionRequestEntity correction =
        corrections
            .findLockedById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!"FAILED".equals(correction.getReplyStatus()) || !correction.hasReplyEmail()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Nothing to send again");
    }
    correction.mailAnswer();
    events.publishEvent(new GuestInquiryAnswered(id));
    return response(correction, Map.of());
  }

  private static CorrectionResponse response(
      CorrectionRequestEntity correction, Map<UUID, String> nicknames) {
    UUID member = correction.getMemberId();
    return new CorrectionResponse(
        correction.getId(),
        member,
        member == null ? null : nicknames.get(member),
        correction.getKind(),
        correction.getTitle(),
        correction.getBody(),
        correction.getStatus(),
        correction.getAnswer(),
        member != null || correction.hasReplyEmail(),
        correction.getReplyStatus(),
        correction.getCreatedAt());
  }

  @GetMapping("/moderation-logs")
  ModerationLogPage moderationLogs(
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "50") int limit) {
    PageCursor.requireLimit(limit, 100);
    String sql =
        """
        SELECT m.id, m.actor_member_id, actor.nickname AS actor_nickname,
               m.target_member_id, target.nickname AS target_nickname, m.target_type,
               (SELECT i.title FROM moderated_item i
                 WHERE i.kind = m.target_type AND i.id = m.target_id) AS target_title,
               m.action, m.reason, m.created_at
          FROM moderation_action m
          JOIN member_account actor ON actor.id = m.actor_member_id
          LEFT JOIN member_account target ON target.id = m.target_member_id
        """;
    List<Object> arguments = new ArrayList<>();
    if (cursor != null && !cursor.isBlank()) {
      PageCursor position = PageCursor.decode(cursor);
      sql += " WHERE (m.created_at, m.id) < (?, ?)";
      arguments.add(Timestamp.from(position.createdAt()));
      arguments.add(position.id());
    }
    arguments.add(limit + 1);
    List<ModerationLogResponse> found =
        jdbc.query(
            sql + " ORDER BY m.created_at DESC, m.id DESC LIMIT ?",
            (rs, row) ->
                new ModerationLogResponse(
                    rs.getObject("id", UUID.class),
                    rs.getObject("actor_member_id", UUID.class),
                    rs.getString("actor_nickname"),
                    rs.getObject("target_member_id", UUID.class),
                    rs.getString("target_nickname"),
                    rs.getString("target_type"),
                    rs.getString("target_title"),
                    rs.getString("action"),
                    rs.getString("reason"),
                    rs.getTimestamp("created_at").toInstant()),
            arguments.toArray());
    if (found.size() <= limit) return new ModerationLogPage(found, null);
    List<ModerationLogResponse> page = found.subList(0, limit);
    return new ModerationLogPage(
        page, new PageCursor(page.getLast().createdAt(), page.getLast().id()).encode());
  }

  record HandleRequest(
      @NotNull @Pattern(regexp = "REVIEWED|REJECTED") String status,
      @Nullable @Size(max = 2000) String answer) {}

  record CorrectionResponse(
      UUID id,
      @Nullable UUID memberId,
      @Nullable String memberNickname,
      String kind,
      String title,
      String body,
      String status,
      @Nullable String answer,
      boolean answerable,
      @Nullable String replyStatus,
      Instant createdAt) {}

  record ModerationLogPage(List<ModerationLogResponse> items, @Nullable String nextCursor) {}

  record ModerationLogResponse(
      UUID id,
      UUID actorMemberId,
      String actorNickname,
      @Nullable UUID targetMemberId,
      @Nullable String targetNickname,
      String targetType,
      @Nullable String targetTitle,
      String action,
      @Nullable String reason,
      Instant createdAt) {}
}
