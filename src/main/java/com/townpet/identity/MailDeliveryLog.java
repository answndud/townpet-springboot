package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Counts the mails of every kind, for the operator console and the daily limit. */
@Component
class MailDeliveryLog {
  private static final Duration KEPT = Duration.ofDays(7);

  /** The provider sends 100 mails a day. The rest is for members who cannot sign in. */
  private static final int SIGN_UP_STOPS_AT = 80;

  private final JdbcTemplate jdbc;
  private final Clock clock;

  MailDeliveryLog(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** Call this before looking up the address, so that the answer does not tell who is a member. */
  void requireRoomForSignUp() {
    Integer sent =
        jdbc.queryForObject(
            "SELECT count(*) FROM mail_delivery WHERE created_at >= ?",
            Integer.class,
            Timestamp.from(Instant.now(clock).minus(Duration.ofDays(1))));
    if (sent != null && sent >= SIGN_UP_STOPS_AT) throw new SignUpMailLimitException();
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

final class SignUpMailLimitException extends DomainProblemException {
  SignUpMailLimitException() {
    super(HttpStatus.TOO_MANY_REQUESTS, "SIGN_UP_MAIL_LIMIT");
  }
}
