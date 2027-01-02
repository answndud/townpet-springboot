package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import com.townpet.common.ModeratedContent;
import com.townpet.notification.api.NotificationEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Takes down and brings back every kind of post other than publications. */
@RestController
@RequestMapping("/api/admin/moderation/content")
@PreAuthorize("hasRole('MODERATOR')")
class ContentModerationController {
  private static final int LIMIT = 100;
  private final List<ModeratedContent> contents;
  private final JdbcTemplate jdbc;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  ContentModerationController(
      List<ModeratedContent> contents,
      JdbcTemplate jdbc,
      Clock clock,
      ApplicationEventPublisher events) {
    this.events = events;
    this.contents = contents;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @GetMapping
  @Transactional(readOnly = true)
  List<HiddenContent> hidden() {
    return contents.stream()
        .flatMap(content -> content.hidden(LIMIT).stream())
        .sorted(
            Comparator.comparing(
                ModeratedContent.Item::hiddenAt, Comparator.nullsLast(Comparator.reverseOrder())))
        .limit(LIMIT)
        .map(
            item ->
                new HiddenContent(
                    item.kind(),
                    item.id(),
                    item.title(),
                    item.excerpt(),
                    lastReason(item),
                    item.hiddenAt()))
        .toList();
  }

  @PatchMapping("/{kind}/{id}/visibility")
  @Transactional
  Response visibility(
      @PathVariable String kind,
      @PathVariable UUID id,
      @Valid @RequestBody VisibilityRequest request,
      @CurrentMember UUID currentMemberId) {
    ModeratedContent content =
        contents.stream()
            .filter(candidate -> candidate.kind().equals(kind))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    ModeratedContent.Item item =
        content.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (content.setHidden(id, request.visible() ? null : Instant.now(clock))) {
      jdbc.update(
          "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type, target_id, action, reason) VALUES (?, ?, ?, ?, ?, ?, ?)",
          UUID.randomUUID(),
          currentMemberId,
          item.authorMemberId(),
          kind,
          id,
          request.visible() ? "MAKE_VISIBLE" : "HIDE",
          request.reason());
      if (!request.visible()) {
        events.publishEvent(
            NotificationEvent.takenDown(
                item.authorMemberId(), "쓴 글이", item.title(), request.reason()));
        for (UUID member : content.involvedMembers(id)) {
          events.publishEvent(NotificationEvent.planTakenDown(member, item.title()));
        }
      } else {
        events.publishEvent(
            NotificationEvent.shownAgain(item.authorMemberId(), "글이", item.title()));
      }
    }
    return new Response(kind, id, request.visible());
  }

  @Nullable
  private String lastReason(ModeratedContent.Item item) {
    return jdbc
        .query(
            "SELECT reason FROM moderation_action WHERE target_type = ? AND target_id = ?"
                + " AND action = 'HIDE' ORDER BY created_at DESC LIMIT 1",
            (row, index) -> row.getString("reason"),
            item.kind(),
            item.id())
        .stream()
        .findFirst()
        .orElse(null);
  }

  record HiddenContent(
      String kind,
      UUID id,
      String title,
      String excerpt,
      @Nullable String reason,
      @Nullable Instant hiddenAt) {}

  record VisibilityRequest(
      @NotNull Boolean visible, @NotBlank @Size(max = 500) String reason) {}

  record Response(String kind, UUID id, boolean visible) {}
}
