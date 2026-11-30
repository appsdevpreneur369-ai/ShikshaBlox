package com.shikshablox.modules.staffhr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Staff attendance and leave arithmetic with no database. */
final class HrRules {

  private static final BigDecimal HALF = new BigDecimal("0.5");

  private HrRules() {}

  /** The days in a range that are neither a weekly off nor a holiday. */
  static List<LocalDate> workingDays(
      LocalDate from, LocalDate to, Set<Integer> weeklyOffs, Set<LocalDate> holidays) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
      if (!weeklyOffs.contains(d.getDayOfWeek().getValue()) && !holidays.contains(d)) {
        out.add(d);
      }
    }
    return out;
  }

  /** The calendar year in which the leave year containing {@code day} starts. */
  static int leaveYear(LocalDate day, int startMonth) {
    return day.getMonthValue() >= startMonth ? day.getYear() : day.getYear() - 1;
  }

  /** Great-circle distance in metres. */
  static int distanceMetres(double lat1, double lon1, double lat2, double lon2) {
    double r = 6_371_000;
    double dLat = Math.toRadians(lat2 - lat1);
    double dLon = Math.toRadians(lon2 - lon1);
    double a =
        Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2)
                * Math.sin(dLon / 2);
    return (int) Math.round(2 * r * Math.asin(Math.min(1, Math.sqrt(a))));
  }

  static boolean isLate(LocalTime arrived, LocalTime dayStarts, int graceMinutes) {
    return arrived.isAfter(dayStarts.plusMinutes(graceMinutes));
  }

  /** What was recorded for one day: the attendance status and any approved leave covering it. */
  record Day(String status, boolean late) {}

  /** Leave on a day: whether it is paid, and whether it covers only half the day. */
  record Leave(boolean paid, boolean half) {}

  /** A month for one person, as payroll needs it. Days are in halves. */
  record Month(
      int workingDays,
      BigDecimal present,
      BigDecimal paidLeave,
      BigDecimal unpaidLeave,
      BigDecimal absent,
      int unmarked,
      int lateDays,
      BigDecimal lossOfPay) {}

  /**
   * Totals the working days a person was employed for. Approved leave counts first; the rest of a
   * day follows the attendance mark. A half day without leave is half present, half absent. Loss of
   * pay is absence plus unpaid leave; unmarked days are reported, not deducted.
   */
  static Month month(
      List<LocalDate> employedDays, Map<LocalDate, Day> marks, Map<LocalDate, Leave> leave) {
    BigDecimal present = BigDecimal.ZERO;
    BigDecimal paid = BigDecimal.ZERO;
    BigDecimal unpaid = BigDecimal.ZERO;
    BigDecimal absent = BigDecimal.ZERO;
    int unmarked = 0;
    int late = 0;
    for (LocalDate d : employedDays) {
      Day mark = marks.get(d);
      Leave l = leave.get(d);
      if (mark != null && mark.late()) {
        late++;
      }
      BigDecimal left = BigDecimal.ONE;
      if (l != null) {
        BigDecimal part = l.half() ? HALF : BigDecimal.ONE;
        if (l.paid()) {
          paid = paid.add(part);
        } else {
          unpaid = unpaid.add(part);
        }
        left = left.subtract(part);
      }
      if (left.signum() == 0) {
        continue;
      }
      if (mark == null) {
        if (l == null) {
          unmarked++;
        } else {
          // The other half of a half-day leave was not marked: treated as worked.
          present = present.add(left);
        }
        continue;
      }
      switch (mark.status()) {
        case "P", "OD" -> present = present.add(left);
        case "A" -> absent = absent.add(left);
        case "H" -> {
          if (l != null) {
            present = present.add(left);
          } else {
            present = present.add(HALF);
            absent = absent.add(HALF);
          }
        }
        // Marked "on leave" without an approved application: unpaid until one is approved.
        default -> unpaid = unpaid.add(left);
      }
    }
    return new Month(
        employedDays.size(), present, paid, unpaid, absent, unmarked, late, absent.add(unpaid));
  }
}
