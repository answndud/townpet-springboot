package com.townpet.identity;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Forgets where guests wrote from. What they wrote stays. */
@Component
class GuestSenderCleanup {
  private static final Logger log = LoggerFactory.getLogger(GuestSenderCleanup.class);

  /** The privacy policy names this period. */
  static final Duration KEPT = Duration.ofDays(30);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  GuestSenderCleanup(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "PT6H")
  void deleteExpired() {
    int deleted =
        jdbc.update(
            "UPDATE guest_author SET sender_key = NULL"
                + " WHERE sender_key IS NOT NULL AND created_at < ?",
            Timestamp.from(Instant.now(clock).minus(KEPT)));
    log.info("event=scheduled_job job=guest_sender_cleanup outcome=success deleted={}", deleted);
  }
}
