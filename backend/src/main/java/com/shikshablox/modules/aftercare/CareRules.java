package com.shikshablox.modules.aftercare;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;

/** Day-care time and money. */
final class CareRules {

  record Stay(LocalTime arrived, LocalTime left) {}

  private CareRules() {}

  /** Each day counts in half hours, a started half hour in full, and at least one. */
  static long halfHours(Stay stay) {
    long minutes = Duration.between(stay.arrived(), stay.left()).toMinutes();
    return Math.max(1, (minutes + 29) / 30);
  }

  /** The charge for a month of stays at a rate per hour, in whole paise. */
  static long hourly(List<Stay> stays, long ratePerHourPaise) {
    long half = stays.stream().mapToLong(CareRules::halfHours).sum();
    return Math.round(half * ratePerHourPaise / 2.0);
  }
}
