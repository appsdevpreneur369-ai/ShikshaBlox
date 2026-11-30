package com.shikshablox.modules.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HiringRulesTest {

  @Test
  void offersAndJoiningCannotBeSetByHand() {
    assertThat(HiringRules.canMove("NEW", "SHORTLISTED")).isTrue();
    assertThat(HiringRules.canMove("REJECTED", "SHORTLISTED")).isTrue();
    assertThat(HiringRules.canMove("SELECTED", "REJECTED")).isTrue();
    assertThat(HiringRules.canMove("SELECTED", "OFFERED")).isFalse();
    assertThat(HiringRules.canMove("ACCEPTED", "REJECTED")).isFalse();
    assertThat(HiringRules.canMove("JOINED", "NEW")).isFalse();
    assertThat(HiringRules.canMove("NEW", "NEW")).isFalse();
  }

  @Test
  void scoresAreAveragedPerCriterion() {
    assertThat(
            HiringRules.averages(
                List.of(
                    Map.of("Communication", 4, "Subject", 5),
                    Map.of("Communication", 3),
                    Map.of("Communication", 3))))
        .containsEntry("Communication", 3.3)
        .containsEntry("Subject", 5.0);
    assertThat(HiringRules.averages(List.of())).isEmpty();
  }

  @Test
  void lettersFillFieldsAndDropEmptyLines() {
    String template =
        "Dear {{name}},\nSalary: {{monthlyPay}} a month.\nReply by {{ respondBy }}.\n\nRegards";
    assertThat(HiringRules.letter(template, Map.of("name", "Asha", "respondBy", "1 May")))
        .isEqualTo("Dear Asha,\nReply by 1 May.\n\nRegards");
    // Text with a replacement character is inserted as typed.
    assertThat(HiringRules.letter("{{name}}", Map.of("name", "A $1 \\ B"))).isEqualTo("A $1 \\ B");
    assertThat(HiringRules.unknownFields("{{name}} {{salary}}")).containsExactly("salary");
    assertThat(HiringRules.unknownFields(RecruitmentSupport.DEFAULTS.offerTemplate())).isEmpty();
  }
}
