package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresTestContainer;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// A long retention keeps the job that runs at startup away from the rows below.
@SpringBootTest(properties = "townpet.security.search-event-retention=36500d")
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Tag("integration")
class SearchEventCleanupTest {
  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    PostgresTestContainer.register(registry);
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired SearchEventRepository events;

  @Test
  void deletesOnlyExpiredEventsOldestFirst() {
    UUID kept = insert(Duration.ofDays(1));
    UUID newerExpired = insert(Duration.ofDays(31));
    insert(Duration.ofDays(40));
    insert(Duration.ofDays(41));

    Timestamp cutoff = Timestamp.from(Instant.now().minus(Duration.ofDays(30)));

    assertThat(events.deleteOldestBefore(cutoff, 2)).isEqualTo(2);
    assertThat(ids()).containsExactlyInAnyOrder(kept, newerExpired);

    assertThat(events.deleteOldestBefore(cutoff, 2)).isEqualTo(1);
    assertThat(ids()).containsExactly(kept);
  }

  private java.util.List<UUID> ids() {
    return jdbc.queryForList("SELECT id FROM search_event", UUID.class);
  }

  private UUID insert(Duration age) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO search_event (id, query_hash, route, created_at) VALUES (?, ?, '/', ?)",
        id,
        "0".repeat(64),
        Timestamp.from(Instant.now().minus(age)));
    return id;
  }
}
