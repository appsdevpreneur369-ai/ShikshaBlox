package com.shikshablox.modules.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class LibraryRulesTest {

  private static final LocalDate DUE = LocalDate.of(2026, 11, 20);

  @Test
  void finesCountDaysAndStopAtTheCap() {
    assertThat(LibraryRules.fine(DUE, DUE, 200, 5000)).isZero();
    assertThat(LibraryRules.fine(DUE, DUE.minusDays(3), 200, 5000)).isZero();
    assertThat(LibraryRules.fine(DUE, DUE.plusDays(4), 200, 5000)).isEqualTo(800);
    assertThat(LibraryRules.fine(DUE, DUE.plusDays(100), 200, 5000)).isEqualTo(5000);
    assertThat(LibraryRules.fine(DUE, DUE.plusDays(100), 200, 0)).isEqualTo(20000);
    assertThat(LibraryRules.fine(DUE, DUE.plusDays(4), 0, 5000)).isZero();
  }

  @Test
  void whoMayBorrow() {
    assertThat(LibraryRules.borrowerRefusal(true, 1, 2, 0)).isNull();
    assertThat(LibraryRules.borrowerRefusal(true, 2, 2, 0)).contains("limit of 2");
    assertThat(LibraryRules.borrowerRefusal(true, 1, 5, 1)).contains("overdue");
    assertThat(LibraryRules.borrowerRefusal(false, 0, 2, 0)).contains("rolls");
  }

  @Test
  void whenALoanMayBeRenewed() {
    assertThat(LibraryRules.renewalRefusal(DUE, DUE, 0, 1, 0)).isNull();
    assertThat(LibraryRules.renewalRefusal(DUE, DUE.plusDays(1), 0, 1, 0)).contains("overdue");
    assertThat(LibraryRules.renewalRefusal(DUE, DUE, 1, 1, 0)).contains("No more renewals");
    assertThat(LibraryRules.renewalRefusal(DUE, DUE, 0, 1, 2)).contains("waiting");
  }
}
