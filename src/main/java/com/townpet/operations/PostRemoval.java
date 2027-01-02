package com.townpet.operations;

import com.townpet.common.DomainProblemException;
import com.townpet.common.ModeratedContent;
import com.townpet.notification.api.NotificationEvent;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets an operator erase a post or a comment now instead of a year after hiding it. Nothing brings it back. */
@Service
class PostRemoval {
  private final NamedParameterJdbcTemplate jdbc;
  private final PostEraser eraser;
  private final List<ModeratedContent> contents;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  PostRemoval(
      NamedParameterJdbcTemplate jdbc,
      PostEraser eraser,
      List<ModeratedContent> contents,
      ApplicationEventPublisher events,
      Clock clock) {
    this.jdbc = jdbc;
    this.eraser = eraser;
    this.contents = contents;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  void remove(UUID moderator, String kind, UUID id, String reason) {
    MapSqlParameterSource parameters =
        new MapSqlParameterSource("id", id)
            .addValue("kind", kind)
            .addValue("now", Timestamp.from(Instant.now(clock)))
            .addValue("erased", PostEraser.ERASED);
    Post post =
        switch (kind) {
          case "PUBLICATION" -> publication(parameters);
          case "COMMENT" -> comment(parameters);
          default -> content(kind, id, parameters);
        };
    requireNoOpenReport(parameters);
    switch (kind) {
      case "PUBLICATION" -> eraser.publications(List.of(id));
      case "COMMENT" -> eraser.comments("c.id = :id", parameters);
      case "HOSPITAL_REVIEW" -> eraser.hospitalReviews("id = :id", parameters);
      case "SIGHTING" -> eraser.sightings("s.id = :id", parameters);
      default -> eraser.emptyPosts(kind, "id = :id", parameters);
    }
    if (kind.equals("LOST_FOUND")) eraser.sightings("s.alert_id = :id", parameters);
    if (kind.equals("LOST_FOUND") || kind.equals("SIGHTING")) {
      jdbc.update(
          "UPDATE lost_found_sighting_report"
              + " SET exact_location = NULL, visibility = 'PUBLIC_APPROXIMATE'"
              + " WHERE (id = :id OR alert_id = :id) AND exact_location IS NOT NULL",
          parameters);
    }
    jdbc.update(
        "INSERT INTO moderation_action"
            + " (id, actor_member_id, target_member_id, target_type, target_id, action, reason)"
            + " VALUES (gen_random_uuid(), :moderator, :author, :kind, :id, 'ERASE', :reason)",
        parameters
            .addValue("moderator", moderator)
            .addValue("author", post.author())
            .addValue("reason", reason));
    // Whoever could not see it any more was told when it was hidden.
    if (!post.visible()) return;
    if (post.author() != null) {
      events.publishEvent(
          NotificationEvent.erased(
              post.author(),
              kind.equals("COMMENT") ? "쓴 댓글이" : "쓴 글이",
              post.title(),
              reason));
    }
    for (UUID member : post.involved()) {
      events.publishEvent(NotificationEvent.planTakenDown(member, post.title()));
    }
  }

  /** Locked, so that nobody shows or changes it in between. */
  private Post publication(MapSqlParameterSource parameters) {
    return jdbc
        .query(
            "SELECT title, author_member_id, lifecycle = 'ACTIVE' AS visible FROM publication"
                + " WHERE id = :id AND lifecycle IN ('ACTIVE', 'HIDDEN') FOR UPDATE",
            parameters,
            PostRemoval::post)
        .stream()
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }

  /** The title is how the comment starts. */
  private Post comment(MapSqlParameterSource parameters) {
    return jdbc
        .query(
            "SELECT CASE WHEN length(body) > 60 THEN left(body, 60) || '...' ELSE body END AS title,"
                + " author_member_id, lifecycle = 'ACTIVE' AS visible FROM engagement_comment"
                + " WHERE id = :id AND lifecycle IN ('ACTIVE', 'MODERATOR_DELETED') FOR UPDATE",
            parameters,
            PostRemoval::post)
        .stream()
        .findFirst()
        .orElseThrow(NotFoundException::new);
  }

  private static Post post(ResultSet row, int index) throws SQLException {
    return new Post(
        row.getString("title"),
        row.getObject("author_member_id", UUID.class),
        row.getBoolean("visible"),
        Set.of());
  }

  private Post content(String kind, UUID id, MapSqlParameterSource parameters) {
    ModeratedContent content =
        contents.stream()
            .filter(candidate -> candidate.kind().equals(kind))
            .findFirst()
            .orElseThrow(NotFoundException::new);
    List<Boolean> visible =
        jdbc.queryForList(
            "SELECT hidden_at IS NULL FROM "
                + table(kind)
                + " WHERE id = :id AND deleted_at IS NULL FOR UPDATE",
            parameters,
            Boolean.class);
    if (visible.isEmpty()) throw new NotFoundException();
    ModeratedContent.Item item = content.find(id).orElseThrow(NotFoundException::new);
    return new Post(
        item.title(), item.authorMemberId(), visible.getFirst(), content.involvedMembers(id));
  }

  private static String table(String kind) {
    return switch (kind) {
      case "HOSPITAL_REVIEW" -> "hospital_review";
      case "SIGHTING" -> "lost_found_sighting_report";
      default -> {
        PostEraser.Table table = PostEraser.EMPTIED.get(kind);
        if (table == null) throw new NotFoundException();
        yield table.name();
      }
    };
  }

  /** Erasing would take away what a report is about, also one about a comment or a sighting. */
  private void requireNoOpenReport(MapSqlParameterSource parameters) {
    boolean open =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM trust_report r WHERE r.status = 'OPEN' AND ("
                    + "(r.target_type = :kind AND r.target_id = :id)"
                    + " OR (r.target_type = 'COMMENT' AND r.target_id IN ("
                    + "SELECT c.id FROM engagement_comment c"
                    + " WHERE c.publication_id = :id OR c.content_id = :id))"
                    + " OR (r.target_type = 'SIGHTING' AND r.target_id IN ("
                    + "SELECT s.id FROM lost_found_sighting_report s WHERE s.alert_id = :id))))",
                parameters,
                Boolean.class));
    if (open) throw new OpenReportException();
  }

  private record Post(
      String title, @Nullable UUID author, boolean visible, Set<UUID> involved) {}

  static final class NotFoundException extends DomainProblemException {
    NotFoundException() {
      super(HttpStatus.NOT_FOUND, "POST_NOT_FOUND");
    }
  }

  static final class OpenReportException extends DomainProblemException {
    OpenReportException() {
      super(HttpStatus.CONFLICT, "OPEN_REPORT");
    }
  }
}
