package com.shikshablox.modules.meals;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** The allergens the canteen flags, stored as a comma-separated list of codes. */
final class Allergens {

  static final List<String> ALL =
      List.of("MILK", "GLUTEN", "PEANUT", "TREE_NUT", "EGG", "SOY", "SESAME", "FISH");

  private Allergens() {}

  static String join(List<String> codes) {
    if (codes == null || codes.isEmpty()) {
      return "";
    }
    Set<String> out = new TreeSet<>();
    for (String c : codes) {
      String code = c == null ? "" : c.trim().toUpperCase(Locale.ROOT);
      if (!ALL.contains(code)) {
        throw ApiException.badRequest("invalid_value", "Choose allergens from the list.");
      }
      out.add(code);
    }
    return String.join(",", out);
  }

  static List<String> split(String stored) {
    return stored == null || stored.isEmpty() ? List.of() : Arrays.asList(stored.split(","));
  }

  /** The allergens a dish has that the child must avoid. */
  static List<String> clash(List<String> dish, List<String> child) {
    return dish.stream().filter(child::contains).toList();
  }

  /**
   * Whether the dish suits the child's diet; Jain meals must be marked by name, so only flag meat.
   */
  static boolean suits(String diet, boolean vegetarian, List<String> dish) {
    return switch (diet) {
      case "VEGETARIAN", "JAIN" -> vegetarian && !dish.contains("EGG") && !dish.contains("FISH");
      case "EGGETARIAN" -> vegetarian || dish.contains("EGG") && !dish.contains("FISH");
      default -> true;
    };
  }
}
