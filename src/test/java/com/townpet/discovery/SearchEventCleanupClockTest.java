package com.townpet.discovery;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SearchEventCleanupClockTest {
  @Test
  void deletesEventsOlderThanTheRetentionInBatchesUntilNoneAreLeft() {
    Instant now = Instant.parse("2026-05-15T00:00:00Z");
    SearchEventRepository events = mock(SearchEventRepository.class);
    SearchEventCleanup cleanup =
        new SearchEventCleanup(events, Duration.ofDays(30), Clock.fixed(now, ZoneOffset.UTC));

    Timestamp cutoff = Timestamp.from(Instant.parse("2026-04-15T00:00:00Z"));
    when(events.deleteOldestBefore(cutoff, SearchEventCleanup.BATCH_SIZE))
        .thenReturn(SearchEventCleanup.BATCH_SIZE, SearchEventCleanup.BATCH_SIZE, 5);

    cleanup.deleteExpired();

    verify(events, times(3)).deleteOldestBefore(cutoff, SearchEventCleanup.BATCH_SIZE);
  }
}
