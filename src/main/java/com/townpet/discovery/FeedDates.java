package com.townpet.discovery;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Converts feed date filters, which users pick as Korean calendar days, to instants. */
final class FeedDates {
  private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

  private FeedDates() {}

  static Instant startOf(LocalDate date) {
    return date.atStartOfDay(ZONE).toInstant();
  }

  /** Returns the exclusive end of the day. */
  static Instant endOf(LocalDate date) {
    return startOf(date.plusDays(1));
  }
}
