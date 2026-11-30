package com.shikshablox.modules.health;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Medicine and measurement rules with no database. */
final class HealthRules {

  private HealthRules() {}

  /**
   * Why a dose may not be given now, or null when it may: the parent's consent must stand, today
   * must fall within its dates, and the day's limit must not be reached.
   */
  static String refusal(
      String status, LocalDate from, LocalDate to, LocalDate today, int givenToday, int perDay) {
    if (!"CONSENTED".equals(status)) {
      return switch (status) {
        case "WAITING" -> "A parent has not yet agreed to this medicine.";
        case "REFUSED" -> "The parent refused this medicine.";
        default -> "This medicine has been stopped.";
      };
    }
    if (today.isBefore(from)) {
      return "This consent starts later.";
    }
    if (today.isAfter(to)) {
      return "This consent has ended.";
    }
    if (givenToday >= perDay) {
      return "Today's limit of " + perDay + " dose(s) has been reached.";
    }
    return null;
  }

  /** Body mass index to one decimal, or null without both measurements. */
  static BigDecimal bmi(BigDecimal heightCm, BigDecimal weightKg) {
    if (heightCm == null || weightKg == null || heightCm.signum() <= 0) {
      return null;
    }
    BigDecimal metres = heightCm.movePointLeft(2);
    return weightKg.divide(metres.multiply(metres), 1, RoundingMode.HALF_UP);
  }
}
