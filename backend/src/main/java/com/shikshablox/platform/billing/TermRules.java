package com.shikshablox.platform.billing;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

/** Subscription terms: where a term stands today and which plan a school should be on. Pure. */
final class TermRules {

  private TermRules() {}

  /** Days after the end date during which the school keeps its plan while a renewal is arranged. */
  static final int GRACE_DAYS = 15;

  /** Days before the end date from which a term is shown as ending soon. */
  static final int ENDING_SOON_DAYS = 30;

  static final String LAPSED_PLAN = "WEB_FREE";

  enum State {
    UPCOMING,
    ACTIVE,
    ENDING_SOON,
    GRACE,
    ENDED,
    CANCELLED
  }

  record Term(UUID id, String planCode, LocalDate startsOn, LocalDate endsOn, boolean cancelled) {}

  static State state(Term t, LocalDate today) {
    if (t.cancelled()) {
      return State.CANCELLED;
    }
    if (today.isBefore(t.startsOn())) {
      return State.UPCOMING;
    }
    if (!today.isAfter(t.endsOn())) {
      return ChronoUnit.DAYS.between(today, t.endsOn()) < ENDING_SOON_DAYS
          ? State.ENDING_SOON
          : State.ACTIVE;
    }
    return today.isAfter(t.endsOn().plusDays(GRACE_DAYS)) ? State.ENDED : State.GRACE;
  }

  /** Days left in the term (0 on the last day; negative once it has ended). */
  static long daysLeft(Term t, LocalDate today) {
    return ChronoUnit.DAYS.between(today, t.endsOn());
  }

  /**
   * The plan a school should be on today, or empty to leave it alone (no terms, or only terms that
   * have not started yet). A school whose terms have all run out, grace included, goes to Web Free.
   */
  static Optional<String> desiredPlan(Collection<Term> terms, LocalDate today) {
    Optional<Term> covering =
        terms.stream()
            .filter(t -> !t.cancelled())
            .filter(t -> !today.isBefore(t.startsOn()))
            .filter(t -> !today.isAfter(t.endsOn().plusDays(GRACE_DAYS)))
            .max(Comparator.comparing(Term::startsOn));
    if (covering.isPresent()) {
      return Optional.of(covering.get().planCode());
    }
    boolean anyEnded =
        terms.stream()
            .filter(t -> !t.cancelled())
            .anyMatch(t -> today.isAfter(t.endsOn().plusDays(GRACE_DAYS)));
    return anyEnded ? Optional.of(LAPSED_PLAN) : Optional.empty();
  }

  /** Default end date: one year or one month from the start, less a day. */
  static LocalDate defaultEnd(LocalDate start, String cycle) {
    return ("MONTHLY".equals(cycle) ? start.plusMonths(1) : start.plusYears(1)).minusDays(1);
  }

  /** Whether two date ranges (inclusive) share at least one day. */
  static boolean overlaps(LocalDate aFrom, LocalDate aTo, LocalDate bFrom, LocalDate bTo) {
    return !aFrom.isAfter(bTo) && !bFrom.isAfter(aTo);
  }

  /**
   * The next period of a term to bill: from the day after the last billed day (or the start) to one
   * cycle later, never past the end of the term. Empty when the whole term is billed.
   */
  static Optional<LocalDate[]> nextPeriod(
      LocalDate startsOn, LocalDate endsOn, String cycle, LocalDate lastBilledTo) {
    LocalDate from = lastBilledTo == null ? startsOn : lastBilledTo.plusDays(1);
    if (from.isAfter(endsOn)) {
      return Optional.empty();
    }
    LocalDate to = defaultEnd(from, cycle);
    return Optional.of(new LocalDate[] {from, to.isAfter(endsOn) ? endsOn : to});
  }
}
