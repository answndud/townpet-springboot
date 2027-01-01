package com.townpet.operations;

import com.townpet.notification.api.OperatorAlert;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/** Tells the operators when many requests fail at once. Counting starts over with the server. */
@Component
class SecurityWatch {
  static final int SERVER_ERRORS = 20;
  private static final Duration QUIET_AFTER_ALERT = Duration.ofHours(1);

  private final MeterRegistry metrics;
  private final ApplicationEventPublisher events;
  private final TransactionOperations transaction;
  private final Clock clock;
  private long countedErrors;
  private @Nullable Instant alertedAt;

  SecurityWatch(
      MeterRegistry metrics,
      ApplicationEventPublisher events,
      TransactionOperations transaction,
      Clock clock) {
    this.metrics = metrics;
    this.events = events;
    this.transaction = transaction;
    this.clock = clock;
  }

  @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT5M")
  void checkServerErrors() {
    long errors =
        metrics.find("http.server.requests").tag("outcome", "SERVER_ERROR").timers().stream()
            .mapToLong(Timer::count)
            .sum();
    Instant now = Instant.now(clock);
    boolean quiet = alertedAt != null && now.isBefore(alertedAt.plus(QUIET_AFTER_ALERT));
    if (errors - countedErrors >= SERVER_ERRORS && !quiet) {
      // Without the database this fails, and the errors are counted again the next time.
      transaction.executeWithoutResult(
          status ->
              events.publishEvent(
                  new OperatorAlert(
                      "SERVER_ERROR",
                      "5분 동안 서버 오류가 %d번 이상 났습니다".formatted(SERVER_ERRORS),
                      "사이트가 열리는지 먼저 확인해 주세요. 한 시간 안에는 다시 알리지 않습니다.",
                      "/admin/ops")));
      alertedAt = now;
    }
    countedErrors = errors;
  }
}
