package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.UuidV7;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.NotificationEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

  /** The member hears that it was handled; a guest left no way to be told. */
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
    if (answer != null && member == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A guest cannot read an answer");
    }
    correction.handle(request.status(), answer, moderator, Instant.now(clock));
    if (member != null) {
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
        correction.getCreatedAt());
  }

  @GetMapping("/moderation-logs")
  List<ModerationLogResponse> moderationLogs() {
    return jdbc.query(
        "SELECT id, actor_member_id, target_member_id, target_type, target_id, action, reason, created_at "
            + "FROM moderation_action ORDER BY created_at DESC LIMIT 100",
        (rs, row) ->
            new ModerationLogResponse(
                rs.getObject("id", UUID.class),
                rs.getObject("actor_member_id", UUID.class),
                rs.getObject("target_member_id", UUID.class),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class),
                rs.getString("action"),
                rs.getString("reason"),
                rs.getTimestamp("created_at").toInstant()));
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
      Instant createdAt) {}

  record ModerationLogResponse(
      UUID id,
      UUID actorMemberId,
      UUID targetMemberId,
      String targetType,
      UUID targetId,
      String action,
      String reason,
      Instant createdAt) {}
}
