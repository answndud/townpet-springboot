package com.townpet.discovery;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class SearchEventCleanup {
  private static final Logger log = LoggerFactory.getLogger(SearchEventCleanup.class);
  static final int BATCH_SIZE = 10_000;
  private final SearchEventRepository events;
  private final Duration retention;
  private final Clock clock;

  SearchEventCleanup(
      SearchEventRepository events,
      @Value("${townpet.security.search-event-retention:30d}") Duration retention,
      Clock clock) {
    if (retention.isNegative() || retention.isZero()) {
      throw new IllegalArgumentException("Search event retention must be positive");
    }
    this.events = events;
    this.retention = retention;
    this.clock = clock;
  }

  /** Each batch commits on its own, so a large backlog neither fills memory nor holds locks. */
  @Scheduled(fixedDelayString = "${townpet.security.search-event-cleanup-ms:3600000}")
  void deleteExpired() {
    Instant startedAt = Instant.now(clock);
    try {
      Timestamp cutoff = Timestamp.from(startedAt.minus(retention));
      long deleted = 0;
      int batch;
      do {
        batch = events.deleteOldestBefore(cutoff, BATCH_SIZE);
        deleted += batch;
      } while (batch == BATCH_SIZE);
      log.info(
          "event=scheduled_job job=search_event_cleanup outcome=success deleted={} duration_ms={}",
          deleted,
          Duration.between(startedAt, Instant.now(clock)).toMillis());
    } catch (RuntimeException exception) {
      log.error(
          "event=scheduled_job job=search_event_cleanup outcome=failure duration_ms={}",
          Duration.between(startedAt, Instant.now(clock)).toMillis(),
          exception);
      throw exception;
    }
  }
}
