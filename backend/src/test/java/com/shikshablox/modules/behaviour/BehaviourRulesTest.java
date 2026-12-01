package com.shikshablox.modules.behaviour;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BehaviourRulesTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

  private final List<BehaviourRules.Step> steps =
      List.of(
          new BehaviourRules.Step(5, 30, "Talk"), new BehaviourRules.Step(10, 30, "Meet parents"));

  @Test
  void onlyConcernsInsideTheWindowCount() {
    var concerns =
        List.of(
            new BehaviourRules.Concern(TODAY, 3),
            new BehaviourRules.Concern(TODAY.minusDays(29), 2),
            new BehaviourRules.Concern(TODAY.minusDays(30), 5));
    assertThat(BehaviourRules.pointsWithin(concerns, 30, TODAY)).isEqualTo(5);
    assertThat(BehaviourRules.reached(steps, concerns, TODAY))
        .hasValueSatisfying(r -> assertThat(r.step().suggestion()).isEqualTo("Talk"));
  }

  @Test
  void theHighestStepWins() {
    var concerns = List.of(new BehaviourRules.Concern(TODAY, 12));
    assertThat(BehaviourRules.reached(steps, concerns, TODAY))
        .hasValueSatisfying(r -> assertThat(r.step().suggestion()).isEqualTo("Meet parents"));
    assertThat(BehaviourRules.reached(steps, List.of(), TODAY)).isEmpty();
  }
}
