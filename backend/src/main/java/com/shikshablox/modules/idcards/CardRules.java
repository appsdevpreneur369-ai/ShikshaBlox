package com.shikshablox.modules.idcards;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Card codes and validity, with no database. */
final class CardRules {

  /** No 0, 1, I or O: the code may have to be read out or typed. */
  private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final Pattern LINK = Pattern.compile("/id/([A-Za-z0-9]{12})/?(?:\\?.*)?$");

  private CardRules() {}

  static String code() {
    StringBuilder out = new StringBuilder(12);
    for (int i = 0; i < 12; i++) {
      out.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return out.toString();
  }

  /**
   * What a scanner or a person typed, as something to look up: the code inside a card's web
   * address, or the text itself in capitals without spaces or punctuation other than the serial's
   * dash.
   */
  static String lookupKey(String typed) {
    if (typed == null) {
      return "";
    }
    String t = typed.trim();
    Matcher m = LINK.matcher(t);
    if (m.find()) {
      return m.group(1).toUpperCase(Locale.ROOT);
    }
    return t.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9-]", "");
  }

  /** The chip number as stored: capitals and digits only. */
  static String chip(String typed) {
    return typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
  }

  /** Why a card does not admit its holder today, or null when it is good. */
  static String problem(
      String status, LocalDate validUntil, boolean holderActive, LocalDate today) {
    if ("BLOCKED".equals(status)) {
      return "This card has been blocked.";
    }
    if ("REPLACED".equals(status)) {
      return "This card has been replaced by a newer one.";
    }
    if (!holderActive) {
      return "The holder is no longer on the rolls.";
    }
    if (validUntil != null && today.isAfter(validUntil)) {
      return "This card has expired.";
    }
    return null;
  }
}
