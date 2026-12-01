package com.shikshablox.modules.behaviour;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Which follow-up step a student's recent concerns reach. It only ever suggests. */
final class BehaviourRules {

  record Step(int points, int windowDays, String suggestion) {}

  record Concern(LocalDate on, int points) {}

  record Reached(Step step, int points) {}

  private BehaviourRules() {}

  static int pointsWithin(List<Concern> concerns, int days, LocalDate today) {
    LocalDate from = today.minusDays(days - 1L);
    return concerns.stream()
        .filter(c -> !c.on().isBefore(from) && !c.on().isAfter(today))
        .mapToInt(Concern::points)
        .sum();
  }

  /** The highest step reached, if any. */
  static Optional<Reached> reached(List<Step> steps, List<Concern> concerns, LocalDate today) {
    return steps.stream()
        .map(s -> new Reached(s, pointsWithin(concerns, s.windowDays(), today)))
        .filter(r -> r.points() >= r.step().points())
        .max(Comparator.comparingInt(r -> r.step().points()));
  }
}
