package com.townpet.operations;

import java.io.File;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The numbers on the first page of the console: what is new and what waits for an operator. */
@RestController
@PreAuthorize("hasRole('MODERATOR')")
class AdminDashboardController {
  // Not the public feed, which drops a gathering once it has begun.
  private static final String NEW_POSTS =
      "SELECT count(*) FROM moderated_item WHERE NOT hidden AND kind NOT IN ('COMMENT', 'SIGHTING')"
          + " AND created_at >= ?";
  private static final Duration LATE = Duration.ofMinutes(10);
  private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

  private final JdbcTemplate jdbc;
  private final Clock clock;

  AdminDashboardController(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @GetMapping("/api/admin/dashboard")
  Dashboard dashboard() {
    Instant now = Instant.now(clock);
    Timestamp today =
        Timestamp.from(LocalDate.ofInstant(now, KOREA).atStartOfDay(KOREA).toInstant());
    Timestamp week = Timestamp.from(now.minus(Duration.ofDays(7)));
    Timestamp dayAgo = Timestamp.from(now.minus(Duration.ofDays(1)));
    return new Dashboard(
        count("SELECT count(*) FROM member_account WHERE created_at >= ?", today),
        count("SELECT count(*) FROM member_account WHERE created_at >= ?", week),
        count(NEW_POSTS, today),
        count(NEW_POSTS, week),
        count("SELECT count(*) FROM trust_report WHERE status = 'OPEN'"),
        count("SELECT count(*) FROM correction_request WHERE status = 'OPEN'"),
        count("SELECT count(*) FROM mail_delivery WHERE delivered AND created_at >= ?", dayAgo),
        count("SELECT count(*) FROM mail_delivery WHERE NOT delivered AND created_at >= ?", dayAgo),
        // A word that only one search used may say who searched it.
        top(
            "SELECT query_text AS label, count(*) AS uses FROM search_event WHERE created_at >= ?"
                + " AND query_text IS NOT NULL GROUP BY query_text HAVING count(*) > 1",
            week),
        top(
            "SELECT coalesce(referrer_host, '') AS label, count(*) AS uses FROM acquisition_event"
                + " WHERE created_at >= ? AND event_name = 'VISIT' GROUP BY 1",
            week),
        server(now));
  }

  private Server server(Instant now) {
    // The container stands on the disk of the server, so this is the space of that disk.
    File disk = new File("/");
    return new Server(
        disk.getUsableSpace(),
        disk.getTotalSpace(),
        jdbc
            .query(
                "SELECT finished_at FROM last_backup",
                (rs, row) -> rs.getTimestamp("finished_at").toInstant())
            .stream()
            .findFirst()
            .orElse(null),
        // One that was just published is on its way, not late.
        count(
            "SELECT count(*) FROM event_publication WHERE completion_date IS NULL"
                + " AND publication_date < ?",
            Timestamp.from(now.minus(LATE))));
  }

  private long count(String sql, Object... arguments) {
    Long result = jdbc.queryForObject(sql, Long.class, arguments);
    return result == null ? 0 : result;
  }

  private List<Usage> top(String sql, Timestamp since) {
    return jdbc.query(
        sql + " ORDER BY uses DESC, label LIMIT 10",
        (rs, row) -> new Usage(rs.getString("label"), rs.getLong("uses")),
        since);
  }

  record Server(
      long freeBytes, long totalBytes, @Nullable Instant lastBackupAt, long lateNotifications) {}

  record Usage(String label, long count) {}

  record Dashboard(
      long membersToday,
      long membersThisWeek,
      long postsToday,
      long postsThisWeek,
      long openReports,
      long openInquiries,
      long mailsLastDay,
      long failedMailsLastDay,
      List<Usage> searches,
      List<Usage> referrers,
      Server server) {}
}
