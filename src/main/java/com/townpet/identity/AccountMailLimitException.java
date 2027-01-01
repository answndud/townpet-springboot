package com.townpet.identity;

import com.townpet.common.DomainProblemException;
import com.townpet.common.RequestRateLimiter;
import java.time.Duration;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/** Too many mails were requested for one address. */
final class AccountMailLimitException extends DomainProblemException {
  private static final int MAX_REQUESTS_PER_HOUR = 3;

  /** All addresses together: the site can send about 100 mails a day. */
  private static final int MAX_REQUESTS_PER_CALLER_AND_DAY = 20;

  private AccountMailLimitException(String code) {
    super(HttpStatus.TOO_MANY_REQUESTS, code);
  }

  /** Counts every address, with an account or not, so that the answer does not tell which it is. */
  static void requireCapacity(
      RequestRateLimiter limiter, String bucket, String email, String clientAddress) {
    if (!limiter.acquire(bucket, accountKey(email), MAX_REQUESTS_PER_HOUR, Duration.ofHours(1))) {
      throw new AccountMailLimitException("ACCOUNT_MAIL_LIMIT");
    }
    requireDailyCapacity(limiter, clientAddress);
  }

  /**
   * The same key for every spelling that finds the same account. The database compares upper-case
   * letters, where the dotless "ı" and the long "ſ" become an ordinary I and S.
   */
  static String accountKey(String email) {
    return email.trim().toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
  }

  static void requireDailyCapacity(RequestRateLimiter limiter, String clientAddress) {
    if (!limiter.acquire(
        "account-mail-ip-day",
        clientAddress,
        MAX_REQUESTS_PER_CALLER_AND_DAY,
        Duration.ofDays(1))) {
      throw new AccountMailLimitException("ACCOUNT_MAIL_DAILY_LIMIT");
    }
  }
}
