package com.townpet.common;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresTestContainer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;

@Tag("integration")
class RequestRateLimiterPostgresTest {
  private static final PostgresTestContainer.Database DATABASE = PostgresTestContainer.migrated();

  @Test
  void twoLimiterInstancesShareOneAtomicWindow() {
    JdbcTemplate database =
        new JdbcTemplate(
            new DriverManagerDataSource(
                DATABASE.url(), DATABASE.username(), DATABASE.password()));
    RequestRateLimiter first = new RequestRateLimiter(database, new SimpleMeterRegistry());
    RequestRateLimiter second = new RequestRateLimiter(database, new SimpleMeterRegistry());

    first.requireCapacity("shared", "same-key", 2, Duration.ofMinutes(1));
    second.requireCapacity("shared", "same-key", 2, Duration.ofMinutes(1));
    String storedKey = database.queryForObject(
        "SELECT rate_key FROM security_rate_limit_window WHERE bucket = 'shared'", String.class);
    assertThat(storedKey).isNotEqualTo("same-key").hasSize(43);

    assertThrows(
        ResponseStatusException.class,
        () -> first.requireCapacity("shared", "same-key", 2, Duration.ofMinutes(1)));
  }
}
