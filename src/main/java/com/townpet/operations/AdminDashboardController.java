package com.townpet.operations;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The numbers on the first page of the console: what is new and what waits for an operator. */
@RestController
@PreAuthorize("hasRole('MODERATOR')")
class AdminDashboardController {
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
    return new Dashboard(
        count("SELECT count(*) FROM member_account WHERE created_at >= ?", today),
        count("SELECT count(*) FROM member_account WHERE created_at >= ?", week),
        count("SELECT count(*) FROM townpet_public_feed_item WHERE created_at >= ?", today),
        count("SELECT count(*) FROM townpet_public_feed_item WHERE created_at >= ?", week),
        count("SELECT count(*) FROM trust_report WHERE status = 'OPEN'"),
        count("SELECT count(*) FROM correction_request WHERE status = 'OPEN'"),
        // A word that only one search used may say who searched it.
        top(
            "SELECT query_text AS label, count(*) AS uses FROM search_event WHERE created_at >= ?"
                + " AND query_text IS NOT NULL GROUP BY query_text HAVING count(*) > 1",
            week),
        top(
            "SELECT coalesce(referrer_host, '') AS label, count(*) AS uses FROM acquisition_event"
                + " WHERE created_at >= ? AND event_name = 'VISIT' GROUP BY 1",
            week));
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

  record Usage(String label, long count) {}

  record Dashboard(
      long membersToday,
      long membersThisWeek,
      long postsToday,
      long postsThisWeek,
      long openReports,
      long openInquiries,
      List<Usage> searches,
      List<Usage> referrers) {}
}
