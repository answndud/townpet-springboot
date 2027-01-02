package com.townpet.operations;

import com.townpet.media.api.MediaOperations;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Erases posts for good with their photos and comments, or a single comment, whether their time is over or an operator
 * decided so. The conditions go into SQL as they are, so they must be constants; their parameters
 * must include {@code now} and {@code erased}.
 */
@Component
class PostEraser {
  static final String ERASED = "삭제된 글입니다.";

  /**
   * Posts that stay as an empty row, because agreements, participants and the record of who saw an
   * exact location point at them. {@code more} says what else the member wrote there.
   */
  static final Map<String, Table> EMPTIED =
      Map.of(
          "MARKETPLACE", new Table("market_listing", ""),
          "ADOPTION", new Table("adoption_listing", ", breed = NULL"),
          "GATHERING", new Table("gathering", ", location = '-'"),
          "CARE_REQUEST", new Table("care_request", ", location = '-', reward_hint = NULL"),
          "VOLUNTEER",
              new Table("volunteer_opportunity", ", location = '-', organization = '-'"),
          "LOST_FOUND",
              new Table(
                  "lost_found_alert",
                  ", reopen_reason = NULL"
                      + ", resolution_outcome = CASE WHEN resolution_outcome IS NOT NULL THEN '-' END"
                      + ", close_reason = CASE WHEN close_reason IS NOT NULL THEN '-' END"));

  private final NamedParameterJdbcTemplate jdbc;
  private final MediaOperations media;

  PostEraser(NamedParameterJdbcTemplate jdbc, MediaOperations media) {
    this.jdbc = jdbc;
    this.media = media;
  }

  int publications(List<UUID> posts) {
    if (posts.isEmpty()) return 0;
    deleteCommentsOf("publication_id", posts);
    media.deleteAttached(posts);
    MapSqlParameterSource ids = new MapSqlParameterSource("ids", posts);
    jdbc.update("DELETE FROM engagement_reaction WHERE publication_id IN (:ids)", ids);
    jdbc.update("DELETE FROM engagement_bookmark WHERE publication_id IN (:ids)", ids);
    jdbc.update("DELETE FROM publication_metric WHERE publication_id IN (:ids)", ids);
    jdbc.update(
        "DELETE FROM content_animal_community"
            + " WHERE content_kind = 'PUBLICATION' AND content_id IN (:ids)",
        ids);
    List<UUID> guests =
        jdbc.queryForList(
            "SELECT guest_author_id FROM publication"
                + " WHERE id IN (:ids) AND guest_author_id IS NOT NULL",
            ids,
            UUID.class);
    int deleted = jdbc.update("DELETE FROM publication WHERE id IN (:ids)", ids);
    deleteGuests(guests);
    return deleted;
  }

  int emptyPosts(String kind, String condition, MapSqlParameterSource parameters) {
    Table table = Objects.requireNonNull(EMPTIED.get(kind));
    List<UUID> posts =
        jdbc.queryForList(
            // A deletion time also keeps an operator from showing the empty post again.
            "UPDATE "
                + table.name()
                + " SET title = '삭제된 글', description = :erased,"
                + " hidden_at = COALESCE(hidden_at, :now), deleted_at = COALESCE(deleted_at, :now),"
                + " version = version + 1"
                + table.more()
                + " WHERE "
                + condition
                + " AND description <> :erased RETURNING id",
            parameters,
            UUID.class);
    forgetAround(posts);
    return posts.size();
  }

  int hospitalReviews(String condition, MapSqlParameterSource parameters) {
    List<UUID> reviews =
        jdbc.queryForList(
            "DELETE FROM hospital_review WHERE " + condition + " RETURNING id",
            parameters,
            UUID.class);
    forgetAround(reviews);
    return reviews.size();
  }

  /** In the condition, {@code s} is the sighting. */
  int sightings(String condition, MapSqlParameterSource parameters) {
    return jdbc.update(
        "UPDATE lost_found_sighting_report s SET description = :erased,"
            + " hidden_at = COALESCE(s.hidden_at, :now),"
            + " deleted_at = COALESCE(s.deleted_at, :now), version = version + 1"
            + " WHERE s.description <> :erased AND "
            + condition,
        parameters);
  }

  /** In the condition, {@code c} is the comment. */
  int comments(String condition, MapSqlParameterSource parameters) {
    // One with an answer keeps its row, so that the answer keeps its place.
    int emptied =
        jdbc.update(
            "UPDATE engagement_comment c SET body = :erased, lifecycle = 'DELETED' WHERE "
                + condition
                + " AND c.body <> :erased AND EXISTS (SELECT 1 FROM engagement_comment answer"
                + " WHERE answer.parent_comment_id = c.id)",
            parameters);
    List<Map<String, Object>> deleted =
        jdbc.queryForList(
            "DELETE FROM engagement_comment c WHERE "
                + condition
                + " AND NOT EXISTS (SELECT 1 FROM engagement_comment answer"
                + " WHERE answer.parent_comment_id = c.id) RETURNING c.guest_author_id",
            parameters);
    deleteGuests(guestsOf(deleted));
    return emptied + deleted.size();
  }

  private void forgetAround(List<UUID> posts) {
    if (posts.isEmpty()) return;
    deleteCommentsOf("content_id", posts);
    jdbc.update(
        "UPDATE lost_found_alert_status_history SET reason = NULL WHERE alert_id IN (:ids)",
        new MapSqlParameterSource("ids", posts));
    media.deleteAttached(posts);
  }

  private void deleteCommentsOf(String column, List<UUID> posts) {
    MapSqlParameterSource ids = new MapSqlParameterSource("ids", posts);
    List<Map<String, Object>> deleted;
    do { // Answers first, because they point at the comment above them.
      deleted =
          jdbc.queryForList(
              "DELETE FROM engagement_comment c WHERE c."
                  + column
                  + " IN (:ids) AND NOT EXISTS (SELECT 1 FROM engagement_comment answer"
                  + " WHERE answer.parent_comment_id = c.id) RETURNING c.guest_author_id",
              ids);
      deleteGuests(guestsOf(deleted));
    } while (!deleted.isEmpty());
  }

  static List<UUID> guestsOf(List<Map<String, Object>> rows) {
    return rows.stream()
        .map(row -> (UUID) row.get("guest_author_id"))
        .filter(Objects::nonNull)
        .toList();
  }

  /** The password of a guest is of no use without anything it opens. */
  void deleteGuests(List<UUID> guests) {
    if (guests.isEmpty()) return;
    jdbc.update(
        "DELETE FROM guest_author g WHERE g.id IN (:ids)"
            + " AND NOT EXISTS (SELECT 1 FROM publication p WHERE p.guest_author_id = g.id)"
            + " AND NOT EXISTS (SELECT 1 FROM engagement_comment c WHERE c.guest_author_id = g.id)",
        new MapSqlParameterSource("ids", guests));
  }

  record Table(String name, String more) {}
}
