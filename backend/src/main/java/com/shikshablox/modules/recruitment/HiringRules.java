package com.shikshablox.modules.recruitment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pipeline, scoring and letter rules with no database. */
final class HiringRules {

  static final List<String> STAGES =
      List.of(
          "NEW",
          "SHORTLISTED",
          "INTERVIEW",
          "SELECTED",
          "OFFERED",
          "ACCEPTED",
          "JOINED",
          "REJECTED",
          "WITHDRAWN");

  /** The stages a person may move an application between by hand. */
  private static final Set<String> BY_HAND =
      Set.of("NEW", "SHORTLISTED", "INTERVIEW", "SELECTED", "REJECTED", "WITHDRAWN");

  private static final Pattern FIELD = Pattern.compile("\\{\\{\\s*([a-zA-Z]+)\\s*}}");

  static final Set<String> LETTER_FIELDS =
      Set.of("name", "designation", "school", "joiningDate", "monthlyPay", "respondBy", "today");

  private HiringRules() {}

  /**
   * Offered, accepted and joined are reached only through an offer and hiring; leaving them goes
   * through the offer too.
   */
  static boolean canMove(String from, String to) {
    return !from.equals(to) && BY_HAND.contains(from) && BY_HAND.contains(to);
  }

  /** The average of each criterion over the scorecards that rated it, to one decimal. */
  static Map<String, Double> averages(List<Map<String, Integer>> cards) {
    Map<String, int[]> sums = new LinkedHashMap<>();
    for (Map<String, Integer> card : cards) {
      card.forEach((criterion, score) -> {
        int[] s = sums.computeIfAbsent(criterion, k -> new int[2]);
        s[0] += score;
        s[1]++;
      });
    }
    Map<String, Double> out = new LinkedHashMap<>();
    sums.forEach((k, s) -> out.put(k, Math.round(10.0 * s[0] / s[1]) / 10.0));
    return out;
  }

  /** Merge fields in a letter that the system does not know. */
  static List<String> unknownFields(String template) {
    List<String> out = new ArrayList<>();
    Matcher m = FIELD.matcher(template);
    while (m.find()) {
      if (!LETTER_FIELDS.contains(m.group(1))) {
        out.add(m.group(1));
      }
    }
    return out;
  }

  /** Fills the merge fields; a line whose only values are empty is dropped. */
  static String letter(String template, Map<String, String> values) {
    StringBuilder out = new StringBuilder();
    for (String line : template.split("\n", -1)) {
      Matcher m = FIELD.matcher(line);
      StringBuilder filled = new StringBuilder();
      boolean fields = false;
      boolean any = false;
      while (m.find()) {
        fields = true;
        String v = values.getOrDefault(m.group(1), "");
        any |= v != null && !v.isEmpty();
        m.appendReplacement(filled, Matcher.quoteReplacement(v == null ? "" : v));
      }
      m.appendTail(filled);
      if (!fields || any) {
        out.append(filled).append('\n');
      }
    }
    return out.toString().stripTrailing();
  }
}
