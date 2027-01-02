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

  static final String ERASED = PostEraser.ERASED;

  private static final Logger log = LoggerFactory.getLogger(RetentionCleanup.class);
  private static final int BATCH = 200;

  private final NamedParameterJdbcTemplate jdbc;
  private final MediaOperations media;
  private final PostEraser eraser;
  private final MaintenanceMode maintenance;
  private final TransactionTemplate transaction;
  private final Clock clock;

  RetentionCleanup(
      NamedParameterJdbcTemplate jdbc,
      MediaOperations media,
      PostEraser eraser,
      MaintenanceMode maintenance,
      TransactionTemplate transaction,
      Clock clock) {
    this.jdbc = jdbc;
    this.media = media;
    this.eraser = eraser;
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
    String expired = "(deleted_at < :deleted OR (deleted_at IS NULL AND hidden_at < :takenDown))";
    PostEraser.EMPTIED.forEach(
        (kind, table) -> run(table.name(), () -> eraser.emptyPosts(kind, expired, times)));
    run("hospital_reviews", () -> eraser.hospitalReviews(expired, times));
    run("comments", () -> comments(times));
    run(
        "sightings",
        () ->
            eraser.sightings(
                "(s.deleted_at < :deleted OR s.hidden_at < :takenDown"
                    + " OR EXISTS (SELECT 1 FROM lost_found_alert a WHERE a.id = s.alert_id"
                    + " AND a.deleted_at IS NOT NULL AND a.description = :erased))",
                times));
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
    return eraser.publications(posts);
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
    eraser.deleteGuests(PostEraser.guestsOf(deleted));
    return emptied + deleted.size();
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
