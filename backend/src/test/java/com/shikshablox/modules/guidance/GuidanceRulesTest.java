package com.shikshablox.modules.guidance;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class GuidanceRulesTest {

  @Test
  void eachAreaIsTheSumOfItsThreeStatements() {
    List<Integer> answers = new ArrayList<>(Collections.nCopies(18, 1));
    answers.set(1, 5);
    answers.set(7, 5);
    answers.set(13, 4);
    answers.set(3, 3);
    var areas = GuidanceRules.score(answers);
    assertThat(areas.get(0).code()).isEqualTo("INVESTIGATIVE");
    assertThat(areas.get(0).score()).isEqualTo(14);
    assertThat(areas.get(1).code()).isEqualTo("HELPING");
    assertThat(areas.get(2).code()).isEqualTo("PRACTICAL");
  }

  @Test
  void anUnfinishedSurveyHasNoScore() {
    assertThat(GuidanceRules.score(List.of(1, 2, 3))).isEmpty();
    assertThat(GuidanceRules.complete(Collections.nCopies(18, 6))).isFalse();
    assertThat(GuidanceRules.STATEMENTS).hasSize(18);
  }

  @Test
  void applicationsMoveForwardInSteps() {
    assertThat(GuidanceRules.mayMove("SHORTLISTED", "APPLYING")).isTrue();
    assertThat(GuidanceRules.mayMove("SHORTLISTED", "OFFER")).isFalse();
    assertThat(GuidanceRules.mayMove("SUBMITTED", "ACCEPTED")).isFalse();
    assertThat(GuidanceRules.mayMove("OFFER", "ACCEPTED")).isTrue();
  }
}
