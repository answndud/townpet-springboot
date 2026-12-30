package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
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
  private final JdbcTemplate jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  AdminOperationsController(
      CorrectionRequestRepository corrections,
      JdbcTemplate jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    this.events = events;
    this.clock = clock;
    this.corrections = corrections;
    this.jdbc = jdbc;
  }

  @GetMapping("/corrections")
  List<CorrectionResponse> corrections() {
    return corrections.findTop100ByOrderByCreatedAtDescIdDesc().stream()
        .map(AdminOperationsController::response)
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
    correction.handle(request.status(), moderator, Instant.now(clock));
    UUID member = correction.getMemberId();
    if (member != null) {
      boolean done = request.status().equals("REVIEWED");
      events.publishEvent(
          new NotificationEvent(
              member,
              UuidV7.randomUuid(),
              null,
              "INQUIRY",
              done ? "보내신 문의를 처리했습니다" : "보내신 문의를 확인했습니다",
              "\"" + correction.getTitle() + "\"" + (done ? " 문의를 처리했습니다." : " 문의는 반영하지 않기로 했습니다."),
              null));
    }
    return response(correction);
  }

  private static CorrectionResponse response(CorrectionRequestEntity correction) {
    return new CorrectionResponse(
        correction.getId(),
        correction.getMemberId(),
        correction.getKind(),
        correction.getTitle(),
        correction.getBody(),
        correction.getStatus(),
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

  record HandleRequest(@NotNull @Pattern(regexp = "REVIEWED|REJECTED") String status) {}

  record CorrectionResponse(
      UUID id,
      @Nullable UUID memberId,
      String kind,
      String title,
      String body,
      String status,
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
