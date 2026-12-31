package com.townpet.operations;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Forgets the addresses of guests whose inquiry nobody closed, or whose answer never got through. */
@Component
class GuestReplyAddressCleanup {
  private static final Logger log = LoggerFactory.getLogger(GuestReplyAddressCleanup.class);

  /** The privacy policy names this period. */
  static final Duration KEPT = Duration.ofDays(90);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  GuestReplyAddressCleanup(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "PT6H")
  void deleteExpired() {
    int deleted =
        jdbc.update(
            "UPDATE correction_request SET reply_email = NULL"
                + " WHERE reply_email IS NOT NULL AND created_at < ?",
            Timestamp.from(Instant.now(clock).minus(KEPT)));
    log.info(
        "event=scheduled_job job=guest_reply_address_cleanup outcome=success deleted={}", deleted);
  }
}
