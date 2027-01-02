package com.townpet.publication;

import com.townpet.common.CurrentMember;
import com.townpet.notification.api.NotificationEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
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

@RestController
@RequestMapping("/api/admin/moderation/posts")
@PreAuthorize("hasRole('MODERATOR')")
class PublicationModerationController {
  private final PublicationRepository publications;
  private final Clock clock;
  private final ApplicationEventPublisher events;
  private final JdbcTemplate jdbc;

  PublicationModerationController(PublicationRepository publications, JdbcTemplate jdbc,
      Clock clock, ApplicationEventPublisher events) {
    this.events = events;
    this.publications = publications;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** The posts hidden last, with the reason if a moderator hid the post itself and not its author. */
  @GetMapping
  List<HiddenPost> hidden() {
    return jdbc.query(
        """
        SELECT p.id, p.title, LEFT(p.body, 200) AS excerpt, p.author_member_id IS NULL AS guest,
               CASE WHEN m.action = 'HIDE' THEN m.reason END AS reason, p.updated_at
        FROM publication p
        LEFT JOIN LATERAL (
            SELECT action, reason
            FROM moderation_action
            WHERE target_type = 'PUBLICATION' AND target_id = p.id
              AND action IN ('HIDE', 'MAKE_VISIBLE')
            ORDER BY created_at DESC
            LIMIT 1
        ) m ON TRUE
        WHERE p.lifecycle = 'HIDDEN'
        ORDER BY p.updated_at DESC, p.id DESC
        LIMIT 100
        """,
        (row, index) ->
            new HiddenPost(
                row.getObject("id", UUID.class),
                row.getString("title"),
                row.getString("excerpt"),
                row.getBoolean("guest"),
                row.getString("reason"),
                row.getTimestamp("updated_at").toInstant()));
  }

  @PatchMapping("/{id}/visibility")
  @Transactional
  Response visibility(
      @PathVariable UUID id,
      @Valid @RequestBody VisibilityRequest request,
      @CurrentMember UUID currentMemberId) {
    PublicationEntity publication =
        publications
            .findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    boolean showsAgain =
        request.visible() && publication.getLifecycle() == PublicationLifecycle.HIDDEN;
    boolean takesDown = !request.visible() && publication.getLifecycle() == PublicationLifecycle.ACTIVE;
    Instant now = Instant.now(clock);
    if (request.visible()) publication.makeVisible(now);
    else publication.hide(now);
    publications.saveAndFlush(publication);
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type, target_id, action, reason) VALUES (?, ?, ?, 'PUBLICATION', ?, ?, ?)",
        UUID.randomUUID(),
        currentMemberId,
        publication.getAuthorMemberId(),
        id,
        action(request.visible(), publication.isDeleted()),
        request.reason());
    if (takesDown && publication.getAuthorMemberId() != null) {
      events.publishEvent(
          NotificationEvent.takenDown(
              publication.getAuthorMemberId(), "쓴 글이", publication.getTitle(), request.reason()));
    }
    if (showsAgain && publication.getAuthorMemberId() != null) {
      events.publishEvent(
          NotificationEvent.shownAgain(
              publication.getAuthorMemberId(), "글이", publication.getTitle()));
    }
    return new Response(id, publication.getLifecycle().name());
  }

  /** {@code HIDE_DELETED} is what stops the author from restoring the publication later. */
  private static String action(boolean visible, boolean deleted) {
    if (visible) return "MAKE_VISIBLE";
    return deleted ? "HIDE_DELETED" : "HIDE";
  }

  record HiddenPost(
      UUID id,
      String title,
      String excerpt,
      boolean guest,
      @Nullable String reason,
      Instant hiddenAt) {}

  record VisibilityRequest(
      @NotNull Boolean visible, @NotBlank @Size(max = 500) String reason) {}

  record Response(UUID id, String lifecycle) {}
}
