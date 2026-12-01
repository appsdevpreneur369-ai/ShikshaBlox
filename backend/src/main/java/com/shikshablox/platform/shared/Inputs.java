package com.shikshablox.platform.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.web.ApiException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Input checks and small helpers shared by the module services. */
public final class Inputs {

  public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  /**
   * Joins a student's class in the current year: the query names the student {@code st} and gets
   * the enrolment as {@code e} and the class as {@code c}.
   */
  public static final String CURRENT_CLASS =
      " left join sis_settings y on y.organization_id = st.organization_id"
          + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
          + " left join class_section c on c.id = e.class_section_id";

  /** The class label that goes with {@link #CURRENT_CLASS}; null when not placed. */
  public static final String CLASS_LABEL =
      "case when c.id is null then null else c.grade || ' ' || c.section end";

  private Inputs() {}

  public static LocalDate today() {
    return LocalDate.now(IST);
  }

  /** A required text of at most {@code max} characters, trimmed. */
  public static String req(String v, int max, String label) {
    String t = v == null ? "" : v.trim();
    if (t.isEmpty()) {
      throw ApiException.badRequest("missing_field", label + " is required.");
    }
    if (t.length() > max) {
      throw ApiException.badRequest("too_long", label + " is too long (max " + max + ").");
    }
    return t;
  }

  /** An optional text; blank becomes null. */
  public static String opt(String v, int max, String label) {
    return v == null || v.isBlank() ? null : req(v, max, label);
  }

  /** One of the allowed codes, upper-cased. */
  public static String oneOf(String v, Set<String> allowed, String label) {
    String t = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    if (!allowed.contains(t)) {
      throw ApiException.badRequest("invalid_value", "Choose a valid " + label + ".");
    }
    return t;
  }

  /** A required value such as a date or an id. */
  public static <T> T need(T v, String label) {
    if (v == null) {
      throw ApiException.badRequest("missing_field", label + " is required.");
    }
    return v;
  }

  public static int between(Integer v, int min, int max, String label) {
    if (v == null || v < min || v > max) {
      throw ApiException.badRequest(
          "invalid_value", label + " must be from " + min + " to " + max + ".");
    }
    return v;
  }

  /** An amount in whole paise, up to ten crore rupees. */
  public static long paise(Long v, String label) {
    long a = v == null ? 0 : v;
    if (a < 0 || a > 10_000_000_000L) {
      throw ApiException.badRequest("invalid_amount", "Check the amount for " + label + ".");
    }
    return a;
  }

  /** An amount for messages, grouped the Indian way: ₹1,04,500 or ₹12.50. */
  public static String rupees(long paise) {
    long absolute = Math.abs(paise);
    String whole = String.valueOf(absolute / 100);
    if (whole.length() > 3) {
      int cut = whole.length() - 3;
      whole =
          whole.substring(0, cut).replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",")
              + ","
              + whole.substring(cut);
    }
    String part = absolute % 100 == 0 ? "" : String.format(Locale.ROOT, ".%02d", absolute % 100);
    return (paise < 0 ? "-₹" : "₹") + whole + part;
  }

  /** A "contains" pattern for {@code ilike}, with the wildcards of the term escaped. */
  public static String like(String term) {
    String t = term == null ? "" : term.trim();
    return "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }

  public static String text(JsonNode body, String field) {
    JsonNode n = body == null ? null : body.get(field);
    return n == null || n.isNull() ? null : n.asText();
  }

  public static UUID uuid(JsonNode body, String field) {
    String v = text(body, field);
    try {
      return UUID.fromString(need(v, field));
    } catch (IllegalArgumentException e) {
      throw ApiException.badRequest("invalid_value", "Check the " + field + ".");
    }
  }

  public static LocalDate date(JsonNode body, String field) {
    String v = text(body, field);
    try {
      return v == null || v.isBlank() ? null : LocalDate.parse(v);
    } catch (DateTimeParseException e) {
      throw ApiException.badRequest("invalid_value", "Check the " + field + ".");
    }
  }
}
