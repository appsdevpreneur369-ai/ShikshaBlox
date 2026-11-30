package com.shikshablox.modules.library;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Lending and fine rules with no database. */
final class LibraryRules {

  private LibraryRules() {}

  static int daysLate(LocalDate due, LocalDate on) {
    return (int) Math.max(0, ChronoUnit.DAYS.between(due, on));
  }

  /** Fine in paise for returning on {@code on}; a cap of zero means no limit. */
  static long fine(LocalDate due, LocalDate on, long perDay, long cap) {
    long amount = daysLate(due, on) * perDay;
    return cap > 0 ? Math.min(amount, cap) : amount;
  }

  /** Why a borrower may not take another book, or null when they may. */
  static String borrowerRefusal(boolean active, int out, int limit, int overdue) {
    if (!active) {
      return "This person is no longer on the rolls.";
    }
    if (overdue > 0) {
      return "Return the overdue book(s) first.";
    }
    if (out >= limit) {
      return "The limit of " + limit + " book(s) is reached.";
    }
    return null;
  }

  /** Why a loan may not be renewed, or null when it may. */
  static String renewalRefusal(
      LocalDate due, LocalDate today, int renewed, int allowed, int waiting) {
    if (today.isAfter(due)) {
      return "This book is overdue; take the return first.";
    }
    if (renewed >= allowed) {
      return "No more renewals are allowed.";
    }
    if (waiting > 0) {
      return "Someone else is waiting for this book.";
    }
    return null;
  }
}
