package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class SecurityWatchTest {
  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private final List<Object> alerts = new ArrayList<>();
  private final Clock clock = mock(Clock.class);
  private boolean databaseDown;
  private final SecurityWatch watch =
      new SecurityWatch(
          metrics,
          event -> {
            if (databaseDown) throw new IllegalStateException("database unavailable");
            alerts.add(event);
          },
          TransactionOperations.withoutTransaction(),
          clock);
  private Instant now = Instant.parse("2027-01-01T00:00:00Z");

  @BeforeEach
  void startTheClock() {
    passes(Duration.ZERO);
  }

  @Test
  void manyErrorsAtOnceAreReportedOnceAnHour() {
    errors(19);
    watch.checkServerErrors();
    passes(Duration.ofMinutes(5));
    errors(19);
    watch.checkServerErrors();
    assertThat(alerts).isEmpty();

    errors(20);
    watch.checkServerErrors();
    assertThat(alerts).hasSize(1);

    passes(Duration.ofMinutes(59));
    errors(50);
    watch.checkServerErrors();
    assertThat(alerts).hasSize(1);

    // Errors from the quiet hour are not reported afterwards.
    passes(Duration.ofMinutes(1));
    watch.checkServerErrors();
    assertThat(alerts).hasSize(1);
    errors(20);
    watch.checkServerErrors();
    assertThat(alerts).hasSize(2);
  }

  @Test
  void anAlertThatCouldNotBeStoredComesTheNextTime() {
    errors(20);
    databaseDown = true;
    assertThatThrownBy(watch::checkServerErrors).isInstanceOf(IllegalStateException.class);
    databaseDown = false;
    watch.checkServerErrors();
    assertThat(alerts).hasSize(1);
  }

  private void errors(int count) {
    for (int number = 0; number < count; number++) {
      metrics
          .timer("http.server.requests", "outcome", "SERVER_ERROR", "status", "500")
          .record(Duration.ofMillis(1));
      metrics
          .timer("http.server.requests", "outcome", "SUCCESS", "status", "200")
          .record(Duration.ofMillis(1));
    }
  }

  private void passes(Duration time) {
    now = now.plus(time);
    when(clock.instant()).thenReturn(now);
  }
}
