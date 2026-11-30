package com.shikshablox.modules.growth;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Training expiry and appraisal scoring with no database. */
final class GrowthRules {

  static final int WARNING_DAYS = 60;

  private GrowthRules() {}

  record Criterion(String name, int weight) {}

  /** The first day of the training year containing {@code day}. */
  static LocalDate yearStart(LocalDate day, int startMonth) {
    LocalDate start = LocalDate.of(day.getYear(), startMonth, 1);
    return day.isBefore(start) ? start.minusYears(1) : start;
  }

  /** When a certificate runs out: the day before the same date, some months later. */
  static LocalDate expiry(LocalDate completed, Integer validMonths) {
    return validMonths == null ? null : completed.plusMonths(validMonths).minusDays(1);
  }

  /**
   * Where someone stands on a required course, from the latest expiry dates of their verified
   * records: MISSING, EXPIRED, EXPIRING or CURRENT. A record without an expiry date never lapses.
   */
  static String standing(List<LocalDate> expiries, boolean neverLapses, LocalDate today) {
    if (neverLapses) {
      return "CURRENT";
    }
    LocalDate latest = expiries.stream().max(LocalDate::compareTo).orElse(null);
    if (latest == null) {
      return "MISSING";
    }
    if (latest.isBefore(today)) {
      return "EXPIRED";
    }
    return latest.isAfter(today.plusDays(WARNING_DAYS)) ? "CURRENT" : "EXPIRING";
  }

  /**
   * The weighted average of the scores, to two decimals. Every criterion with a weight above zero
   * must be scored; null when one is missing.
   */
  static BigDecimal overall(List<Criterion> criteria, Map<String, Integer> scores) {
    long weighted = 0;
    long weights = 0;
    for (Criterion c : criteria) {
      if (c.weight() == 0) {
        continue;
      }
      Integer s = scores.get(c.name());
      if (s == null) {
        return null;
      }
      weighted += (long) s * c.weight();
      weights += c.weight();
    }
    return weights == 0
        ? null
        : BigDecimal.valueOf(weighted).divide(BigDecimal.valueOf(weights), 2, RoundingMode.HALF_UP);
  }

  /** How far an appraisal has got. */
  static String stage(boolean self, boolean review, boolean acknowledged) {
    if (acknowledged) {
      return "SIGNED_OFF";
    }
    if (review) {
      return "REVIEWED";
    }
    return self ? "SELF_DONE" : "STARTED";
  }
}
