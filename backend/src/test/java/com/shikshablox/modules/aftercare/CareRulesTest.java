package com.shikshablox.modules.aftercare;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class CareRulesTest {

  private static CareRules.Stay stay(String from, String to) {
    return new CareRules.Stay(LocalTime.parse(from), LocalTime.parse(to));
  }

  @Test
  void aStartedHalfHourCountsInFull() {
    assertThat(CareRules.halfHours(stay("15:00", "15:00"))).isEqualTo(1);
    assertThat(CareRules.halfHours(stay("15:00", "15:30"))).isEqualTo(1);
    assertThat(CareRules.halfHours(stay("15:00", "15:31"))).isEqualTo(2);
    assertThat(CareRules.halfHours(stay("15:00", "18:00"))).isEqualTo(6);
  }

  @Test
  void aMonthIsAddedUpAtTheHourlyRate() {
    var stays = List.of(stay("15:00", "16:10"), stay("15:00", "15:20"));
    assertThat(CareRules.hourly(stays, 10_000)).isEqualTo(20_000);
    assertThat(CareRules.hourly(List.of(), 10_000)).isZero();
  }
}
