package com.shikshablox.modules.growth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GrowthRulesTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

  @Test
  void trainingYearStartsInTheChosenMonth() {
    assertThat(GrowthRules.yearStart(TODAY, 4)).isEqualTo(LocalDate.of(2026, 4, 1));
    assertThat(GrowthRules.yearStart(LocalDate.of(2027, 3, 31), 4))
        .isEqualTo(LocalDate.of(2026, 4, 1));
    assertThat(GrowthRules.yearStart(LocalDate.of(2027, 4, 1), 4))
        .isEqualTo(LocalDate.of(2027, 4, 1));
  }

  @Test
  void certificatesExpireAndAreFlagged() {
    assertThat(GrowthRules.expiry(LocalDate.of(2026, 1, 15), 12))
        .isEqualTo(LocalDate.of(2027, 1, 14));
    assertThat(GrowthRules.expiry(TODAY, null)).isNull();
    assertThat(GrowthRules.standing(List.of(), false, TODAY)).isEqualTo("MISSING");
    assertThat(GrowthRules.standing(List.of(), true, TODAY)).isEqualTo("CURRENT");
    assertThat(GrowthRules.standing(List.of(TODAY.minusDays(1)), false, TODAY))
        .isEqualTo("EXPIRED");
    assertThat(GrowthRules.standing(List.of(TODAY), false, TODAY)).isEqualTo("EXPIRING");
    assertThat(GrowthRules.standing(List.of(TODAY.plusDays(60)), false, TODAY))
        .isEqualTo("EXPIRING");
    // The newest certificate counts.
    assertThat(
            GrowthRules.standing(List.of(TODAY.minusYears(1), TODAY.plusDays(200)), false, TODAY))
        .isEqualTo("CURRENT");
  }

  @Test
  void overallScoreIsWeightedAndNeedsEveryWeightedPoint() {
    var criteria =
        List.of(
            new GrowthRules.Criterion("Teaching", 60),
            new GrowthRules.Criterion("Care", 40),
            new GrowthRules.Criterion("Notes only", 0));
    assertThat(GrowthRules.overall(criteria, Map.of("Teaching", 5, "Care", 3)))
        .isEqualByComparingTo("4.20");
    assertThat(GrowthRules.overall(criteria, Map.of("Teaching", 5))).isNull();
    assertThat(
            GrowthRules.overall(
                List.of(
                    new GrowthRules.Criterion("A", 1),
                    new GrowthRules.Criterion("B", 1),
                    new GrowthRules.Criterion("C", 1)),
                Map.of("A", 4, "B", 4, "C", 3)))
        .isEqualByComparingTo("3.67");
  }

  @Test
  void stagesFollowSelfReviewAndSignOff() {
    assertThat(GrowthRules.stage(false, false, false)).isEqualTo("STARTED");
    assertThat(GrowthRules.stage(true, false, false)).isEqualTo("SELF_DONE");
    assertThat(GrowthRules.stage(true, true, false)).isEqualTo("REVIEWED");
    assertThat(GrowthRules.stage(true, true, true)).isEqualTo("SIGNED_OFF");
  }
}
