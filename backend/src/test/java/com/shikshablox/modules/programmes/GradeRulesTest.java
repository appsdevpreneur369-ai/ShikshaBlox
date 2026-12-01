package com.shikshablox.modules.programmes;

import static org.assertj.core.api.Assertions.assertThat;

import com.shikshablox.modules.programmes.GradeRules.Mark;
import com.shikshablox.modules.programmes.GradeRules.Subject;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class GradeRulesTest {

  private static String grade(int a, int b, int c, int d) {
    return GradeRules.criteriaGrade(GradeRules.DEFAULT_BOUNDARIES, a, b, c, d);
  }

  @Test
  void criterionTotalsFallIntoBoundaries() {
    assertThat(grade(0, 0, 0, 0)).isEqualTo("N");
    assertThat(grade(2, 1, 1, 1)).isEqualTo("1");
    assertThat(grade(2, 2, 1, 1)).isEqualTo("2");
    assertThat(grade(5, 5, 5, 4)).isEqualTo("5");
    assertThat(grade(7, 7, 7, 7)).isEqualTo("7");
    assertThat(GradeRules.criteriaGrade(GradeRules.DEFAULT_BOUNDARIES, 8, null, 8, 8)).isNull();
  }

  @Test
  void theSuggestionFollowsTheRecentPattern() {
    assertThat(GradeRules.suggest(Arrays.asList(4, null, 6, 6, 2, 2, 2))).isEqualTo(6);
    assertThat(GradeRules.suggest(Arrays.asList(5, 6, 7))).isEqualTo(5);
    assertThat(GradeRules.suggest(Arrays.asList(null, null))).isNull();
  }

  private static List<Subject> subjects(String... grades) {
    return List.of(
        new Subject("HL", grades[0]),
        new Subject("HL", grades[1]),
        new Subject("HL", grades[2]),
        new Subject("SL", grades[3]),
        new Subject("SL", grades[4]),
        new Subject("SL", grades[5]));
  }

  @Test
  void aPassingDiplomaHasNothingUnmet() {
    var d = GradeRules.diploma(subjects("5", "4", "4", "4", "4", "3"), "B", "C", true);
    assertThat(d.assessable()).isTrue();
    assertThat(d.core()).isEqualTo(2);
    assertThat(d.total()).isEqualTo(26);
    assertThat(d.unmet()).isEmpty();
  }

  @Test
  void failingConditionsAreNamed() {
    var d = GradeRules.diploma(subjects("3", "3", "3", "2", "2", "2"), "E", "A", false);
    assertThat(d.total()).isEqualTo(15);
    assertThat(String.join(" ", d.unmet()))
        .contains(
            "24 points",
            "grade E",
            "grades of 2",
            "3 or below",
            "higher level",
            "standard",
            "service");
    assertThat(GradeRules.diploma(subjects("7", "7", "7", "7", "7", "1"), "A", "A", true).unmet())
        .containsExactly("A grade 1 in a subject.");
  }

  @Test
  void anIncompleteRecordIsNotJudged() {
    var d = GradeRules.diploma(List.of(new Subject("HL", "6")), null, null, true);
    assertThat(d.assessable()).isFalse();
    assertThat(d.total()).isNull();
  }

  @Test
  void gradePointAveragesAreWeightedByCredit() {
    var g =
        GradeRules.gpa(
            List.of(
                new Mark(new BigDecimal("1"), true, "A"),
                new Mark(new BigDecimal("0.5"), false, "B"),
                new Mark(new BigDecimal("1"), false, "7")));
    assertThat(g.unweighted()).isEqualByComparingTo("3.67");
    assertThat(g.weighted()).isEqualByComparingTo("4.33");
    assertThat(GradeRules.gpa(List.of())).isNull();
  }
}
