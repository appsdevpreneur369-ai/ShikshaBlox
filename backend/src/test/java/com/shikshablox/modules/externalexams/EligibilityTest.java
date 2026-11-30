package com.shikshablox.modules.externalexams;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EligibilityTest {

  private static final UUID ENG = UUID.randomUUID();
  private static final UUID MATH = UUID.randomUUID();
  private static final ExternalExamService.Session CBSE =
      new ExternalExamService.Session(
          UUID.randomUUID(),
          "CBSE",
          "LOC",
          "Class 10 LOC",
          List.of("Class 10"),
          150000,
          null,
          2,
          2,
          "OPEN",
          0,
          List.of(
              new ExternalExamService.Subject(ENG, "184", "English", true),
              new ExternalExamService.Subject(MATH, "041", "Mathematics", false)));

  private static ExternalExamService.Candidate cand(
      LocalDate dob, String mother, String apaar, List<UUID> subjects, boolean fee) {
    return new ExternalExamService.Candidate(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "A",
        "1",
        "Class 10 A",
        dob,
        "MALE",
        mother,
        "Father",
        apaar,
        subjects,
        null,
        null,
        fee,
        null,
        null,
        null,
        false,
        List.of(),
        Map.of());
  }

  @Test
  void aCompleteCandidateHasNoProblems() {
    assertThat(
            ExternalExamService.problems(
                cand(LocalDate.of(2010, 5, 1), "Mother", "123456789012", List.of(ENG, MATH), true),
                CBSE,
                90.0))
        .isEmpty();
  }

  @Test
  void missingDataSubjectsFeesAndAttendanceAreReported() {
    List<String> p =
        ExternalExamService.problems(cand(null, null, null, List.of(MATH), false), CBSE, 60.0);
    assertThat(p)
        .contains(
            "Date of birth missing",
            "Mother's name missing",
            "APAAR ID missing",
            "Choose 2 subjects (now 1)",
            "English is compulsory",
            "Exam fee not paid",
            "Attendance 60% (below 75%)");
  }

  @Test
  void csvCellsAreSafe() {
    assertThat(ExternalExamService.cell("=1+1")).isEqualTo("'=1+1");
    assertThat(ExternalExamService.cell("Rao, R")).isEqualTo("\"Rao, R\"");
    assertThat(ExternalExamService.cell("scribe\nextra time")).isEqualTo("\"scribe\nextra time\"");
    assertThat(ExternalExamService.cell("=a\nb")).isEqualTo("\"'=a\nb\"");
  }
}
