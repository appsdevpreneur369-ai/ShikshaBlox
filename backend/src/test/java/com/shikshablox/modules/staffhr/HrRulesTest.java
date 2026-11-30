package com.shikshablox.modules.staffhr;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HrRulesTest {

  private static final LocalDate MON = LocalDate.of(2026, 11, 2);

  @Test
  void weeklyOffsAndHolidaysAreNotWorkingDays() {
    assertThat(HrRules.workingDays(MON, MON.plusDays(6), Set.of(7), Set.of(MON.plusDays(1))))
        .containsExactly(MON, MON.plusDays(2), MON.plusDays(3), MON.plusDays(4), MON.plusDays(5));
    assertThat(HrRules.workingDays(MON.plusDays(5), MON.plusDays(6), Set.of(6, 7), Set.of()))
        .isEmpty();
  }

  @Test
  void leaveYearsStartInTheChosenMonth() {
    assertThat(HrRules.leaveYear(LocalDate.of(2027, 3, 31), 4)).isEqualTo(2026);
    assertThat(HrRules.leaveYear(LocalDate.of(2027, 4, 1), 4)).isEqualTo(2027);
    assertThat(HrRules.leaveYear(LocalDate.of(2027, 1, 1), 1)).isEqualTo(2027);
  }

  @Test
  void distanceAndLateness() {
    assertThat(HrRules.distanceMetres(17.44, 78.3489, 17.44, 78.3489)).isZero();
    // About 111 m per 0.001 degree of latitude.
    assertThat(HrRules.distanceMetres(17.440, 78.3489, 17.441, 78.3489)).isBetween(108, 114);
    assertThat(HrRules.isLate(LocalTime.of(8, 15), LocalTime.of(8, 0), 15)).isFalse();
    assertThat(HrRules.isLate(LocalTime.of(8, 16), LocalTime.of(8, 0), 15)).isTrue();
  }

  @Test
  void monthTotalsForPayroll() {
    List<LocalDate> days = HrRules.workingDays(MON, MON.plusDays(11), Set.of(7), Set.of());
    assertThat(days).hasSize(11);
    HrRules.Month m =
        HrRules.month(
            days,
            Map.of(
                days.get(0), new HrRules.Day("P", true),
                days.get(1), new HrRules.Day("OD", false),
                days.get(2), new HrRules.Day("A", false),
                days.get(3), new HrRules.Day("H", false),
                days.get(4), new HrRules.Day("H", false),
                days.get(5), new HrRules.Day("LV", false),
                days.get(8), new HrRules.Day("LV", false)),
            Map.of(
                days.get(4), new HrRules.Leave(true, true),
                days.get(6), new HrRules.Leave(true, false),
                days.get(7), new HrRules.Leave(false, false),
                days.get(9), new HrRules.Leave(false, true)));
    // present: P 1 + OD 1 + H 0.5 + half-leave day 0.5 + unpaid half-leave's other half 0.5
    assertThat(m.present()).isEqualByComparingTo(new BigDecimal("3.5"));
    assertThat(m.paidLeave()).isEqualByComparingTo(new BigDecimal("1.5"));
    // unpaid: LV without application 2 + unpaid day 1 + unpaid half 0.5
    assertThat(m.unpaidLeave()).isEqualByComparingTo(new BigDecimal("3.5"));
    assertThat(m.absent()).isEqualByComparingTo(new BigDecimal("1.5"));
    assertThat(m.unmarked()).isEqualTo(1);
    assertThat(m.lateDays()).isEqualTo(1);
    assertThat(m.lossOfPay()).isEqualByComparingTo(new BigDecimal("5.0"));
    assertThat(
            m.present()
                .add(m.paidLeave())
                .add(m.unpaidLeave())
                .add(m.absent())
                .add(BigDecimal.valueOf(m.unmarked())))
        .isEqualByComparingTo(BigDecimal.valueOf(m.workingDays()));
  }
}
