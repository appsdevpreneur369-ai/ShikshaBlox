package com.shikshablox.modules.gate;

import java.security.SecureRandom;
import java.util.Locale;

/** Pass codes, watch list matching and release rules with no database. */
final class GateRules {

  /** No letters or digits that are easily confused when read aloud (0 O, 1 I L). */
  private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

  private static final SecureRandom RANDOM = new SecureRandom();

  private GateRules() {}

  static String code() {
    StringBuilder out = new StringBuilder(6);
    for (int i = 0; i < 6; i++) {
      out.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return out.toString();
  }

  /** A typed code without spaces or dashes, in capitals; null when it cannot be a code. */
  static String clean(String typed) {
    if (typed == null) {
      return null;
    }
    String t = typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    return t.length() == 6 && t.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0) ? t : null;
  }

  /** The last ten digits of a phone number, or null when there are fewer than eight. */
  static String phoneKey(String phone) {
    if (phone == null) {
      return null;
    }
    String digits = phone.replaceAll("\\D", "");
    if (digits.length() < 8) {
      return null;
    }
    return digits.substring(Math.max(0, digits.length() - 10));
  }

  /** Names compared without case, titles, dots or extra spaces. */
  static String nameKey(String name) {
    return name == null
        ? ""
        : name.toLowerCase(Locale.ROOT)
            .replaceAll("\\b(mr|mrs|ms|dr|shri|smt)\\b\\.?", " ")
            .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ")
            .trim();
  }

  /** Whether a visitor matches a watch list entry: the same phone, or exactly the same name. */
  static boolean matches(String visitorName, String visitorPhone, String name, String phone) {
    String a = phoneKey(visitorPhone);
    if (a != null && a.equals(phoneKey(phone))) {
      return true;
    }
    String n = nameKey(name);
    return !n.isEmpty() && n.equals(nameKey(visitorName));
  }

  /**
   * Why a release may not go ahead, or null when it may. A custody restriction or someone not on
   * the authorised list needs a person with authority and a reason.
   */
  static String refusal(
      boolean passCode,
      boolean authorised,
      boolean custodyRestriction,
      boolean manager,
      boolean reason) {
    if (custodyRestriction && !manager) {
      return "There is a custody restriction for this child. The office must handle this.";
    }
    if (custodyRestriction && !reason) {
      return "Record how the custody restriction was checked.";
    }
    if (passCode || authorised) {
      return null;
    }
    if (!manager) {
      return "This person is not authorised to collect the child. Call the office.";
    }
    return reason ? null : "Say why you are releasing the child to someone not on the list.";
  }
}
