package com.shikshablox.modules.activities;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** The few rules of house points and club places, free of the database. */
final class ActivityRules {

  private ActivityRules() {}

  /**
   * Teachers award from 1 to 10 points at a time, so that praise stays the rule. Taking points away
   * and larger awards (for example after a sports day) are for whoever manages activities.
   */
  static void checkPoints(int points, boolean manager) {
    if (points == 0) {
      throw ApiException.badRequest("invalid_value", "Give at least one point.");
    }
    int low = manager ? -50 : 1;
    int high = manager ? 100 : 10;
    if (points < low || points > high) {
      throw ApiException.badRequest(
          "invalid_value", "Points for one entry must be from " + low + " to " + high + ".");
    }
  }

  /** A new member takes a place while there is one, and waits otherwise. */
  static String placeFor(Integer capacity, long enrolled) {
    return capacity == null || enrolled < capacity ? "ENROLLED" : "WAITING";
  }

  /**
   * Which house each new member goes to so that houses stay level: every person joins the house
   * with the fewest members at that moment, the earlier house winning a tie.
   */
  static <H> List<H> share(Map<H, Long> sizes, List<H> order, int people) {
    var counts = new java.util.HashMap<>(sizes);
    List<H> picks = new ArrayList<>(people);
    for (int i = 0; i < people; i++) {
      H smallest =
          order.stream()
              .min(Comparator.comparingLong(h -> counts.getOrDefault(h, 0L)))
              .orElseThrow(
                  () -> ApiException.conflict("no_houses", "Add at least one house first."));
      counts.merge(smallest, 1L, Long::sum);
      picks.add(smallest);
    }
    return picks;
  }
}
