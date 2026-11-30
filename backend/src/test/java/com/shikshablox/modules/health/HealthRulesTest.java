package com.shikshablox.modules.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class HealthRulesTest {

  private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

  private static String refusal(String status, int given, int perDay) {
    return HealthRules.refusal(status, DAY.minusDays(1), DAY.plusDays(1), DAY, given, perDay);
  }

  @Test
  void aDoseNeedsStandingConsent() {
    assertThat(refusal("CONSENTED", 0, 1)).isNull();
    assertThat(refusal("WAITING", 0, 1)).contains("not yet agreed");
    assertThat(refusal("REFUSED", 0, 1)).contains("refused");
    assertThat(refusal("STOPPED", 0, 1)).contains("stopped");
  }

  @Test
  void aDoseRespectsDatesAndTheDailyLimit() {
    assertThat(refusal("CONSENTED", 1, 2)).isNull();
    assertThat(refusal("CONSENTED", 2, 2)).contains("limit of 2");
    assertThat(HealthRules.refusal("CONSENTED", DAY.plusDays(1), DAY.plusDays(2), DAY, 0, 1))
        .contains("starts later");
    assertThat(HealthRules.refusal("CONSENTED", DAY.minusDays(5), DAY.minusDays(1), DAY, 0, 1))
        .contains("ended");
    assertThat(HealthRules.refusal("CONSENTED", DAY, DAY, DAY, 0, 1)).isNull();
  }

  @Test
  void bodyMassIndex() {
    assertThat(HealthRules.bmi(new BigDecimal("150"), new BigDecimal("45")))
        .isEqualByComparingTo("20.0");
    assertThat(HealthRules.bmi(null, new BigDecimal("45"))).isNull();
    assertThat(HealthRules.bmi(new BigDecimal("150"), null)).isNull();
  }
}
