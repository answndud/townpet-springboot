package com.townpet.identity;

import com.townpet.common.RequestRateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Keeps failed sign-ins to a moderator account, so that the operators can see someone trying. The
 * address of the caller is not kept, and nothing is kept for other members.
 */
@Component
class ModeratorSignInFailures {
  static final int DAILY_LIMIT = 100;

  private final AuthAuditRepository audits;
  private final RequestRateLimiter limiter;
  private final Clock clock;

  ModeratorSignInFailures(AuthAuditRepository audits, RequestRateLimiter limiter, Clock clock) {
    this.audits = audits;
    this.limiter = limiter;
    this.clock = clock;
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
