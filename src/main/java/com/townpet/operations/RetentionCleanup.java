package com.townpet.operations;

import com.townpet.common.MaintenanceMode;
import com.townpet.media.api.MediaOperations;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forgets what members deleted and what operators finished, once the periods of the privacy policy
 * are over. A change of a period here needs a change of that policy.
 */
@Component
class RetentionCleanup {
  /** Kept that long, so that a late report can still be looked into. */
  static final Duration DELETED_BY_AUTHOR = Duration.ofDays(90);

  static final Duration TAKEN_DOWN = Duration.ofDays(365);
  static final Duration FINISHED_RECORDS = Duration.ofDays(365);
  static final Duration EXACT_LOCATION = Duration.ofDays(90);
  static final Duration EXACT_LOCATION_VIEWS = Duration.ofDays(183);

  /** Notifications name the title of a deleted post, so they go no later than the post. */
  static final Duration NOTIFICATIONS = Duration.ofDays(90);

  static final Duration SENT_EVENTS = Duration.ofDays(7);

  static final Duration CLIENT_ERRORS = Duration.ofDays(30);

  /** Visits, the sites they came from and how fast pages open; nobody can be told from them. */
  static final Duration STATISTICS = Duration.ofDays(365);

  /** {@code RegistrationService} keeps them from others for as long. */
  static final Duration NICKNAMES = Duration.ofDays(7);

  /** Counted from the end of the hour that a member has for the upload. */
  static final Duration UNUSED_FILES = Duration.ofDays(1);

  static final String ERASED = "삭제된 글입니다.";

  private static final Logger log = LoggerFactory.getLogger(RetentionCleanup.class);
  private static final int BATCH = 200;

  /**
   * Posts that stay as an empty row, because agreements, participants and the record of who saw an
   * exact location point at them. The value says what else the member wrote there.
   */
  private static final Map<String, String> EMPTIED_POSTS =
      Map.of(
          "market_listing", "",
          "adoption_listing", ", breed = NULL",
          "gathering", ", location = '-'",
          "care_request", ", location = '-', reward_hint = NULL",
          "volunteer_opportunity", ", location = '-', organization = '-'",
          "lost_found_alert",
              ", reopen_reason = NULL"
                  + ", resolution_outcome = CASE WHEN resolution_outcome IS NOT NULL THEN '-' END"
                  + ", close_reason = CASE WHEN close_reason IS NOT NULL THEN '-' END");

  private final NamedParameterJdbcTemplate jdbc;
  private final MediaOperations media;
  private final MaintenanceMode maintenance;
  private final TransactionTemplate transaction;
  private final Clock clock;

  RetentionCleanup(
      NamedParameterJdbcTemplate jdbc,
      MediaOperations media,
      MaintenanceMode maintenance,
      TransactionTemplate transaction,
      Clock clock) {
    this.jdbc = jdbc;
    this.media = media;
    this.maintenance = maintenance;
    this.transaction = transaction;
    this.clock = clock;
  }

  @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT6H")
  void deleteExpired() {
    // A backup copies the database and the files one after the other, so nothing may go in between.
    if (!maintenance.tryEnterWrite()) {
      log.info("event=scheduled_job job=retention_cleanup outcome=skipped reason=maintenance");
      return;
    }
    try {
      deleteExpired(Instant.now(clock));
    } finally {
      maintenance.leaveWrite();
    }
  }

  private void deleteExpired(Instant now) {
    MapSqlParameterSource times = times(now);
    run("publications", () -> publications(times));
    EMPTIED_POSTS.forEach((table, more) -> run(table, () -> emptiedPosts(table, more, times)));
    run("hospital_reviews", () -> hospitalReviews(times));
    run("comments", () -> comments(times));
    run("sightings", () -> sightings(times));
    run("exact_locations", () -> exactLocations(times));
    run("notifications", () -> notifications(times));
    run(
        "client_errors",
        () -> jdbc.update("DELETE FROM client_error WHERE created_at < :broken", times));
    run(
        "nicknames",
        () -> jdbc.update("DELETE FROM nickname_reservation WHERE reserved_at < :reserved", times));
    run(
        "statistics",
        () ->
            jdbc.update("DELETE FROM acquisition_event WHERE created_at < :counted", times)
                + jdbc.update("DELETE FROM web_vital_metric WHERE observed_at < :counted", times));
    run(
        "unused_files",
        () -> media.cleanupExpiredUploads(now.minus(UNUSED_FILES)).deletedCount());
    // Last, because the steps above ask when an operator took something down.
    run("records", () -> records(times));
  }

  private static MapSqlParameterSource times(Instant now) {
    return new MapSqlParameterSource("now", Timestamp.from(now))
        .addValue("deleted", Timestamp.from(now.minus(DELETED_BY_AUTHOR)))
        .addValue("takenDown", Timestamp.from(now.minus(TAKEN_DOWN)))
        .addValue("finished", Timestamp.from(now.minus(FINISHED_RECORDS)))
        .addValue("located", Timestamp.from(now.minus(EXACT_LOCATION)))
        .addValue("viewed", Timestamp.from(now.minus(EXACT_LOCATION_VIEWS)))
        .addValue("notified", Timestamp.from(now.minus(NOTIFICATIONS)))
        .addValue("broken", Timestamp.from(now.minus(CLIENT_ERRORS)))
        .addValue("counted", Timestamp.from(now.minus(STATISTICS)))
        .addValue("reserved", Timestamp.from(now.minus(NICKNAMES)))
        .addValue("sent", Timestamp.from(now.minus(SENT_EVENTS)))
        .addValue("erased", ERASED);
  }

  /** One step that fails must not keep the others from running. */
  private void run(String step, IntSupplier work) {
    try {
      int deleted =
          Objects.requireNonNull(
              transaction.execute(
                  status -> {
                    // Production ends every other query after 10 seconds.
                    jdbc.getJdbcOperations().execute("SET LOCAL statement_timeout = 0");
                    return work.getAsInt();
                  }));
      log.info(
          "event=scheduled_job job=retention_cleanup step={} outcome=success deleted={}",
          step,
          deleted);
    } catch (RuntimeException exception) {
      log.error(
          "event=scheduled_job job=retention_cleanup step={} outcome=failure", step, exception);
    }
  }

  private int publications(MapSqlParameterSource times) {
    // Locked, so that the author does not bring one back in between.
    List<UUID> posts =
        jdbc.queryForList(
            "SELECT id FROM publication"
                + " WHERE (lifecycle = 'DELETED' AND updated_at < :deleted)"
                + " OR (lifecycle = 'HIDDEN' AND updated_at < :takenDown)"
                + " ORDER BY updated_at LIMIT "
                + BATCH
                + " FOR UPDATE SKIP LOCKED",
            times,
            UUID.class);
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

  private int emptiedPosts(String table, String more, MapSqlParameterSource times) {
    List<UUID> posts =
        jdbc.queryForList(
            // A deletion time also keeps an operator from showing the empty post again.
            "UPDATE "
                + table
                + " SET title = '삭제된 글', description = :erased,"
                + " deleted_at = COALESCE(deleted_at, :now), version = version + 1"
                + more
                + " WHERE (deleted_at < :deleted OR (deleted_at IS NULL AND hidden_at < :takenDown))"
                + " AND description <> :erased RETURNING id",
            times,
            UUID.class);
    forgetAround(posts);
    return posts.size();
  }

  private int hospitalReviews(MapSqlParameterSource times) {
    List<UUID> reviews =
        jdbc.queryForList(
            "DELETE FROM hospital_review WHERE deleted_at < :deleted"
                + " OR (deleted_at IS NULL AND hidden_at < :takenDown) RETURNING id",
            times,
            UUID.class);
    forgetAround(reviews);
    return reviews.size();
  }

  private void forgetAround(List<UUID> posts) {
    if (posts.isEmpty()) return;
    deleteCommentsOf("content_id", posts);
    jdbc.update(
        "UPDATE lost_found_alert_status_history SET reason = NULL WHERE alert_id IN (:ids)",
        new MapSqlParameterSource("ids", posts));
    media.deleteAttached(posts);
  }

  private int comments(MapSqlParameterSource times) {
    // A moderator's deletion leaves updated_at alone, so its time comes from the action.
    String expired =
        "((c.lifecycle = 'DELETED' AND c.updated_at < :deleted)"
            + " OR (c.lifecycle = 'MODERATOR_DELETED' AND COALESCE((SELECT MAX(a.created_at)"
            + " FROM moderation_action a WHERE a.target_type = 'COMMENT' AND a.target_id = c.id),"
            + " c.updated_at) < :takenDown))";
    // One with an answer keeps its row, so that the answer keeps its place.
    int emptied =
        jdbc.update(
            "UPDATE engagement_comment c SET body = :erased, lifecycle = 'DELETED' WHERE "
                + expired
                + " AND c.body <> :erased AND EXISTS (SELECT 1 FROM engagement_comment answer"
                + " WHERE answer.parent_comment_id = c.id)",
            times);
    List<Map<String, Object>> deleted =
        jdbc.queryForList(
            "DELETE FROM engagement_comment c WHERE "
                + expired
                + " AND NOT EXISTS (SELECT 1 FROM engagement_comment answer"
                + " WHERE answer.parent_comment_id = c.id) RETURNING c.guest_author_id",
            times);
    deleteGuests(guestsOf(deleted));
    return emptied + deleted.size();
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

  private static List<UUID> guestsOf(List<Map<String, Object>> rows) {
    return rows.stream()
        .map(row -> (UUID) row.get("guest_author_id"))
        .filter(Objects::nonNull)
        .toList();
  }

  /** The password of a guest is of no use without anything it opens. */
  private void deleteGuests(List<UUID> guests) {
    if (guests.isEmpty()) return;
    jdbc.update(
        "DELETE FROM guest_author g WHERE g.id IN (:ids)"
            + " AND NOT EXISTS (SELECT 1 FROM publication p WHERE p.guest_author_id = g.id)"
            + " AND NOT EXISTS (SELECT 1 FROM engagement_comment c WHERE c.guest_author_id = g.id)",
        new MapSqlParameterSource("ids", guests));
  }

  private int sightings(MapSqlParameterSource times) {
    return jdbc.update(
        "UPDATE lost_found_sighting_report s SET description = :erased,"
            + " deleted_at = COALESCE(s.deleted_at, :now), version = version + 1"
            + " WHERE s.description <> :erased AND (s.deleted_at < :deleted"
            + " OR s.hidden_at < :takenDown OR EXISTS (SELECT 1 FROM lost_found_alert a"
            + " WHERE a.id = s.alert_id AND a.deleted_at IS NOT NULL"
                + " AND a.description = :erased))",
        times);
  }

  private int exactLocations(MapSqlParameterSource times) {
    int forgotten =
        jdbc.update(
            "UPDATE lost_found_sighting_report s"
                + " SET exact_location = NULL, visibility = 'PUBLIC_APPROXIMATE'"
                + " WHERE s.exact_location IS NOT NULL AND (s.created_at < :located"
                + " OR EXISTS (SELECT 1 FROM lost_found_alert a"
                + " WHERE a.id = s.alert_id AND a.deleted_at IS NOT NULL))",
            times);
    return forgotten
        + jdbc.update(
            "DELETE FROM lost_found_location_access_audit WHERE accessed_at < :viewed", times);
  }

  /** The event of a notification holds a copy of its text, also after the member has left. */
  private int notifications(MapSqlParameterSource times) {
    return jdbc.update("DELETE FROM notification WHERE created_at < :notified", times)
        + jdbc.update(
            "DELETE FROM event_publication"
                + " WHERE completion_date < :sent OR publication_date < :notified",
            times);
  }

  private int records(MapSqlParameterSource times) {
    return jdbc.update(
            "DELETE FROM trust_report"
                + " WHERE status <> 'OPEN' AND COALESCE(reviewed_at, created_at) < :finished",
            times)
        + jdbc.update(
            "DELETE FROM correction_request"
                + " WHERE status <> 'OPEN' AND COALESCE(handled_at, created_at) < :finished",
            times)
        + jdbc.update(
            "DELETE FROM moderator_case"
                + " WHERE status <> 'OPEN' AND COALESCE(resolved_at, created_at) < :finished",
            times)
        + jdbc.update("DELETE FROM identity_auth_audit WHERE created_at < :finished", times)
        // The reason of a suspension stays as long as the suspension.
        + jdbc.update(
            "DELETE FROM moderation_action a WHERE a.created_at < :finished"
                + " AND NOT EXISTS (SELECT 1 FROM identity_credential c"
                + " WHERE c.member_id = a.target_member_id AND NOT c.enabled"
                + " AND (c.suspended_until IS NULL OR c.suspended_until > :now))",
            times);
  }
}
