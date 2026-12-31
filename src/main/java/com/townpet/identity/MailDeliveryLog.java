package com.townpet.identity;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Counts the mails of every kind for the operator console. */
@Component
class MailDeliveryLog {
  private static final Duration KEPT = Duration.ofDays(7);

  private final JdbcTemplate jdbc;
  private final Clock clock;

  MailDeliveryLog(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** In a transaction of its own: a listener that gives up rolls its own back. */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  void record(boolean delivered) {
    Instant now = Instant.now(clock);
    jdbc.update(
        "DELETE FROM mail_delivery WHERE created_at < ?", Timestamp.from(now.minus(KEPT)));
    jdbc.update(
        "INSERT INTO mail_delivery (id, delivered, created_at) VALUES (?, ?, ?)",
        UUID.randomUUID(),
        delivered,
        Timestamp.from(now));
  }
}
