package com.townpet.identity;

import com.townpet.common.RequestRateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Keeps failed sign-ins to a moderator account, so that the operators can see someone trying. The
 * address of the caller is not kept, and nothing is kept for other members.
 */
@Component
class ModeratorSignInFailures {
  static final int DAILY_LIMIT = 100;

  /** Whoever gets this far knows the password, so the codes must not be guessable. */
  static final int SECOND_FACTOR_LIMIT = 20;

  private final AuthAuditRepository audits;
  private final RequestRateLimiter limiter;
  private final Clock clock;

  ModeratorSignInFailures(AuthAuditRepository audits, RequestRateLimiter limiter, Clock clock) {
    this.audits = audits;
    this.limiter = limiter;
    this.clock = clock;
  }

  /** Refuses the second factor after too many wrong codes in a day. */
  void requireSecondFactorCapacity(UUID memberId) {
    Instant dayAgo = Instant.now(clock).minus(Duration.ofDays(1));
    if (audits.countSecondFactorFailures(memberId, dayAgo) >= SECOND_FACTOR_LIMIT) {
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Too many wrong codes today");
    }
  }

  /** Call this outside the transaction of the failed attempt, which is rolled back. */
  void record(CredentialEntity credential, String action) {
    if (!"MODERATOR".equals(credential.getRole())) return;
    // Anyone can fail on purpose, so the number of rows has an end.
    if (limiter.acquire(
        "sign-in-failure-record",
        action + ":" + credential.getMemberId(),
        DAILY_LIMIT,
        Duration.ofDays(1))) {
      audits.save(new AuthAuditEntity(credential.getMemberId(), action, Instant.now(clock)));
    }
  }
}
