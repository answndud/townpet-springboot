package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FeedDatesTest {
  @Test
  void coversOneKoreanCalendarDay() {
    LocalDate date = LocalDate.of(2026, 12, 24);

    assertThat(FeedDates.startOf(date)).isEqualTo(Instant.parse("2026-12-23T15:00:00Z"));
    assertThat(FeedDates.endOf(date)).isEqualTo(Instant.parse("2026-12-24T15:00:00Z"));
  }
}
