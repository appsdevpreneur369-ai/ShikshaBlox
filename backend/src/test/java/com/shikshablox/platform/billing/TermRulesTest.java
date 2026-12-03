package com.shikshablox.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;

import com.shikshablox.platform.billing.TermRules.State;
import com.shikshablox.platform.billing.TermRules.Term;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TermRulesTest {

  private static final LocalDate START = LocalDate.of(2026, 12, 4);
  private static final LocalDate END = LocalDate.of(2027, 12, 3);

  private static Term term(String plan, LocalDate from, LocalDate to, boolean cancelled) {
    return new Term(UUID.randomUUID(), plan, from, to, cancelled);
  }

  @Test
  void statesThroughATerm() {
    Term t = term("WEB_PRO", START, END, false);
    assertThat(TermRules.state(t, START.minusDays(1))).isEqualTo(State.UPCOMING);
    assertThat(TermRules.state(t, START)).isEqualTo(State.ACTIVE);
    assertThat(TermRules.state(t, END.minusDays(30))).isEqualTo(State.ACTIVE);
    assertThat(TermRules.state(t, END.minusDays(29))).isEqualTo(State.ENDING_SOON);
    assertThat(TermRules.state(t, END)).isEqualTo(State.ENDING_SOON);
    assertThat(TermRules.state(t, END.plusDays(15))).isEqualTo(State.GRACE);
    assertThat(TermRules.state(t, END.plusDays(16))).isEqualTo(State.ENDED);
    assertThat(TermRules.state(term("WEB_PRO", START, END, true), START))
        .isEqualTo(State.CANCELLED);
    assertThat(TermRules.daysLeft(t, END)).isZero();
  }

  @Test
  void planFollowsTheRunningTerm() {
    Term pro = term("WEB_PRO", START, END, false);
    Term lite = term("LITE", END.plusDays(1), END.plusYears(1), false);
    assertThat(TermRules.desiredPlan(List.of(), START)).isEmpty();
    assertThat(TermRules.desiredPlan(List.of(pro), START.minusDays(1))).isEmpty();
    assertThat(TermRules.desiredPlan(List.of(pro), START)).contains("WEB_PRO");
    assertThat(TermRules.desiredPlan(List.of(pro), END.plusDays(15))).contains("WEB_PRO");
    assertThat(TermRules.desiredPlan(List.of(pro), END.plusDays(16))).contains("WEB_FREE");
    // A renewal on another plan takes over the day it starts, even inside the old term's grace.
    assertThat(TermRules.desiredPlan(List.of(pro, lite), END.plusDays(1))).contains("LITE");
    // A cancelled term counts for nothing.
    assertThat(TermRules.desiredPlan(List.of(term("LITE", START, END, true)), START)).isEmpty();
  }

  @Test
  void defaultEndAndNextPeriod() {
    assertThat(TermRules.defaultEnd(START, "YEARLY")).isEqualTo(END);
    assertThat(TermRules.defaultEnd(START, "MONTHLY")).isEqualTo(LocalDate.of(2027, 1, 3));
    assertThat(TermRules.nextPeriod(START, END, "YEARLY", null))
        .hasValueSatisfying(p -> assertThat(p).containsExactly(START, END));
    assertThat(TermRules.nextPeriod(START, END, "YEARLY", END)).isEmpty();
    assertThat(TermRules.nextPeriod(START, END, "MONTHLY", LocalDate.of(2027, 1, 3)))
        .hasValueSatisfying(
            p -> assertThat(p).containsExactly(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 2, 3)));
    assertThat(TermRules.nextPeriod(START, END, "MONTHLY", LocalDate.of(2027, 11, 3)))
        .hasValueSatisfying(p -> assertThat(p).containsExactly(LocalDate.of(2027, 11, 4), END));
  }

  @Test
  void overlap() {
    assertThat(TermRules.overlaps(START, END, END, END.plusDays(3))).isTrue();
    assertThat(TermRules.overlaps(START, END, END.plusDays(1), END.plusDays(3))).isFalse();
  }
}
