package com.shikshablox.modules.transport;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Boarding, compliance and fee rules with no database. */
final class TransportRules {

  static final int WARNING_DAYS = 30;

  private TransportRules() {}

  /**
   * What a mark does to a rider, or null when it makes no sense. Repeating a mark changes nothing,
   * so that a phone can send the same marks again after losing signal.
   */
  static String next(String state, String action) {
    return switch (action) {
      case "BOARD" -> state.equals("ALIGHTED") ? null : "BOARDED";
      case "ALIGHT" -> state.equals("BOARDED") || state.equals("ALIGHTED") ? "ALIGHTED" : null;
      case "ABSENT" -> state.equals("EXPECTED") || state.equals("ABSENT") ? "ABSENT" : null;
      case "UNDO" ->
          switch (state) {
            case "ALIGHTED" -> "BOARDED";
            default -> "EXPECTED";
          };
      default -> null;
    };
  }

  /**
   * The time a mark happened. A phone without signal sends marks later with its own time, accepted
   * only when it falls within the trip; otherwise the time received is used.
   */
  static Instant markTime(Instant claimed, Instant tripStarted, Instant now) {
    if (claimed == null
        || claimed.isAfter(now.plus(Duration.ofMinutes(2)))
        || claimed.isBefore(tripStarted.minus(Duration.ofMinutes(5)))) {
      return now;
    }
    return claimed.isAfter(now) ? now : claimed;
  }

  /** A document or check with an end date. */
  record Dated(String what, LocalDate until) {}

  record Problem(String what, LocalDate until, boolean expired) {}

  /** Entries that have lapsed or lapse within the warning period; missing dates are not listed. */
  static List<Problem> problems(List<Dated> dated, LocalDate today) {
    List<Problem> out = new ArrayList<>();
    for (Dated d : dated) {
      if (d.until() != null && !d.until().isAfter(today.plusDays(WARNING_DAYS))) {
        out.add(new Problem(d.what(), d.until(), d.until().isBefore(today)));
      }
    }
    return out;
  }

  /** The fee for a seat: the stop's fee, or the one-way share of it, to the whole rupee. */
  static long fee(long stopFeePaise, String direction, int oneWayPercent) {
    if (direction.equals("BOTH")) {
      return stopFeePaise;
    }
    return Math.round(stopFeePaise * oneWayPercent / 100.0 / 100.0) * 100;
  }

  /**
   * Seats taken on each leg. A one-way rider takes a seat on that leg only, so the two legs are
   * counted separately.
   */
  static Map<String, Integer> seatsTaken(List<String> directions) {
    Map<String, Integer> out = new LinkedHashMap<>();
    int pickup = 0;
    int drop = 0;
    for (String d : directions) {
      if (!d.equals("DROP")) {
        pickup++;
      }
      if (!d.equals("PICKUP")) {
        drop++;
      }
    }
    out.put("PICKUP", pickup);
    out.put("DROP", drop);
    return out;
  }
}
