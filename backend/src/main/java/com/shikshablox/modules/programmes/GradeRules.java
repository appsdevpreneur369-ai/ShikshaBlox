package com.shikshablox.modules.programmes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Grading arithmetic, with no database. The thresholds and diploma conditions follow commonly
 * published rules; a school's coordinator must check them against the current regulations of its
 * board, so every result drawn from them is labelled as indicative.
 */
final class GradeRules {

  /** Lowest criterion total (0–32) for grades 1 to 7. */
  static final List<Integer> DEFAULT_BOUNDARIES = List.of(1, 6, 10, 15, 19, 24, 28);

  private static final Map<String, Set<String>> GRADES =
      Map.of(
          "CRITERIA", Set.of("N", "1", "2", "3", "4", "5", "6", "7"),
          "SEVEN", Set.of("N", "1", "2", "3", "4", "5", "6", "7"),
          "LETTER", Set.of("A*", "A", "B", "C", "D", "E", "F", "G", "U"),
          "NINE", Set.of("9", "8", "7", "6", "5", "4", "3", "2", "1", "U"),
          "FIVE", Set.of("5", "4", "3", "2", "1"),
          "GPA", Set.of("A+", "A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D+", "D", "D-", "F"),
          "NARRATIVE", Set.of());

  private static final Map<String, String> POINTS =
      Map.ofEntries(
          Map.entry("A+", "4.0"),
          Map.entry("A", "4.0"),
          Map.entry("A-", "3.7"),
          Map.entry("B+", "3.3"),
          Map.entry("B", "3.0"),
          Map.entry("B-", "2.7"),
          Map.entry("C+", "2.3"),
          Map.entry("C", "2.0"),
          Map.entry("C-", "1.7"),
          Map.entry("D+", "1.3"),
          Map.entry("D", "1.0"),
          Map.entry("D-", "0.7"),
          Map.entry("F", "0.0"));

  /** Core points by theory of knowledge grade (row) and extended essay grade (column), A to D. */
  private static final int[][] CORE = {
    {3, 3, 2, 2},
    {3, 2, 2, 1},
    {2, 2, 1, 0},
    {2, 1, 0, 0},
  };

  record Subject(String level, String grade) {}

  /**
   * @param assessable whether there is enough to check the conditions at all
   * @param unmet what is missing, or which conditions fail
   */
  record Diploma(boolean assessable, Integer total, Integer core, List<String> unmet) {}

  record Mark(BigDecimal credits, boolean weighted, String grade) {}

  record Gpa(BigDecimal unweighted, BigDecimal weighted, BigDecimal credits) {}

  private GradeRules() {}

  static boolean valid(String grading, String grade) {
    return grade != null && GRADES.getOrDefault(grading, Set.of()).contains(grade);
  }

  /** The grade for four criterion levels, or null until all four are given. */
  static String criteriaGrade(
      List<Integer> boundaries, Integer a, Integer b, Integer c, Integer d) {
    if (a == null || b == null || c == null || d == null) {
      return null;
    }
    int total = a + b + c + d;
    for (int grade = boundaries.size(); grade >= 1; grade--) {
      if (total >= boundaries.get(grade - 1)) {
        return String.valueOf(grade);
      }
    }
    return "N";
  }

  /**
   * A starting point for the teacher's best-fit judgement: for one criterion, the level seen most
   * often in the three latest pieces of work, and the latest of those when they all differ.
   *
   * @param latestFirst levels in order of assessment, newest first; nulls are work that did not
   *     assess this criterion
   */
  static Integer suggest(List<Integer> latestFirst) {
    List<Integer> recent = latestFirst.stream().filter(x -> x != null).limit(3).toList();
    Integer best = null;
    long times = 0;
    for (Integer level : recent) {
      long n = recent.stream().filter(level::equals).count();
      if (n > times) {
        best = level;
        times = n;
      }
    }
    return best;
  }

  private static int letter(String g) {
    return "ABCD".indexOf(g);
  }

  static Diploma diploma(List<Subject> subjects, String tok, String ee, boolean casMet) {
    List<String> missing = new ArrayList<>();
    long graded = subjects.stream().filter(s -> s.grade() != null).count();
    long higher = subjects.stream().filter(s -> "HL".equals(s.level())).count();
    if (subjects.size() != 6 || graded != 6) {
      missing.add("Six subjects, each with a grade, are needed (" + graded + " graded).");
    }
    if (higher < 3 || higher > 4) {
      missing.add("Three or four subjects must be at higher level.");
    }
    if (tok == null || ee == null) {
      missing.add("Grades for theory of knowledge and the extended essay are needed.");
    }
    if (!missing.isEmpty()) {
      return new Diploma(false, null, null, missing);
    }
    List<String> unmet = new ArrayList<>();
    boolean coreFailed = tok.equals("E") || ee.equals("E");
    int core = coreFailed ? 0 : CORE[letter(tok)][letter(ee)];
    List<Integer> all = subjects.stream().map(s -> points(s.grade())).toList();
    int total = all.stream().mapToInt(Integer::intValue).sum() + core;
    if (!casMet) {
      unmet.add("Creativity, activity and service is not marked as met.");
    }
    if (total < 24) {
      unmet.add("Fewer than 24 points.");
    }
    if (coreFailed) {
      unmet.add("A grade E in theory of knowledge or the extended essay.");
    }
    if (subjects.stream().anyMatch(s -> s.grade().equals("N"))) {
      unmet.add("A subject without a grade (N).");
    }
    if (subjects.stream().anyMatch(s -> s.grade().equals("1"))) {
      unmet.add("A grade 1 in a subject.");
    }
    if (all.stream().filter(p -> p == 2).count() > 2) {
      unmet.add("More than two grades of 2.");
    }
    if (all.stream().filter(p -> p > 0 && p <= 3).count() > 3) {
      unmet.add("More than three grades of 3 or below.");
    }
    // Only the best three count when four subjects are at higher level.
    int hl =
        subjects.stream()
            .filter(s -> s.level().equals("HL"))
            .map(s -> points(s.grade()))
            .sorted((x, y) -> y - x)
            .limit(3)
            .mapToInt(Integer::intValue)
            .sum();
    if (hl < 12) {
      unmet.add("Fewer than 12 points at higher level.");
    }
    List<Subject> standard = subjects.stream().filter(s -> !"HL".equals(s.level())).toList();
    int sl = standard.stream().mapToInt(s -> points(s.grade())).sum();
    int needed = standard.size() == 2 ? 5 : 9;
    if (sl < needed) {
      unmet.add("Fewer than " + needed + " points at standard level.");
    }
    return new Diploma(true, total, core, unmet);
  }

  private static int points(String grade) {
    return grade.equals("N") ? 0 : Integer.parseInt(grade);
  }

  /** Credit-weighted averages over courses graded A to F; weighted courses add one point. */
  static Gpa gpa(List<Mark> marks) {
    BigDecimal credits = BigDecimal.ZERO;
    BigDecimal plain = BigDecimal.ZERO;
    BigDecimal extra = BigDecimal.ZERO;
    for (Mark m : marks) {
      String p = m.grade() == null ? null : POINTS.get(m.grade());
      if (p == null || m.credits().signum() == 0) {
        continue;
      }
      BigDecimal points = new BigDecimal(p);
      credits = credits.add(m.credits());
      plain = plain.add(points.multiply(m.credits()));
      BigDecimal bonus = m.weighted() && !m.grade().equals("F") ? BigDecimal.ONE : BigDecimal.ZERO;
      extra = extra.add(points.add(bonus).multiply(m.credits()));
    }
    if (credits.signum() == 0) {
      return null;
    }
    return new Gpa(
        plain.divide(credits, 2, RoundingMode.HALF_UP),
        extra.divide(credits, 2, RoundingMode.HALF_UP),
        credits);
  }
}
