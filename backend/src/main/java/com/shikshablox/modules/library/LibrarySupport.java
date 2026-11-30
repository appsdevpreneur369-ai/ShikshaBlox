package com.shikshablox.modules.library;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings, borrowers and input checks shared by the library services. */
@Component
class LibrarySupport {

  static final String MODULE = "LIBRARY";
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  record Settings(
      int studentLimit,
      int staffLimit,
      int studentDays,
      int staffDays,
      int renewals,
      long finePerDayPaise,
      long fineCapPaise,
      int holdDays) {}

  /** A student or a member of staff. */
  record Borrower(String type, UUID id, String name, String group, boolean active) {
    boolean student() {
      return "STUDENT".equals(type);
    }

    String column() {
      return student() ? "student_id" : "staff_id";
    }
  }

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  LibrarySupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
  }

  void requireModule() {
    entitlements.requireModule(MODULE);
  }

  boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  boolean hasModule(String module) {
    return entitlements.hasModule(module);
  }

  void require(String feature) {
    requireModule();
    if (!has(feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  static LocalDate today() {
    return LocalDate.now(IST);
  }

  UUID me() {
    return TenantContext.userId().orElse(null);
  }

  Settings settings() {
    return jdbc.sql("select * from library_settings")
        .query((rs, i) ->
            new Settings(
                rs.getInt("student_limit"),
                rs.getInt("staff_limit"),
                rs.getInt("student_days"),
                rs.getInt("staff_days"),
                rs.getInt("renewals"),
                rs.getLong("fine_per_day_paise"),
                rs.getLong("fine_cap_paise"),
                rs.getInt("hold_days")))
        .optional()
        .orElse(new Settings(2, 5, 14, 30, 1, 0, 10000, 3));
  }

  /** Locks the school's library row, so numbering and holds are decided one at a time. */
  void lock() {
    jdbc.sql("insert into library_settings (organization_id) values (?) on conflict do nothing")
        .param(TenantContext.requireOrganizationId())
        .update();
    jdbc.sql("select organization_id from library_settings for update").query(UUID.class).list();
  }

  Borrower borrower(String type, UUID id) {
    boolean student = "STUDENT".equals(oneOf(type, Set.of("STUDENT", "STAFF"), "borrower"));
    String sql =
        student
            ? "select st.name, c.grade || ' ' || c.section, st.status = 'ENROLLED' from student st"
                + " left join sis_settings y on y.organization_id = st.organization_id"
                + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
                + " left join class_section c on c.id = e.class_section_id where st.id = ?"
            : "select s.name, coalesce(s.designation, 'Staff'), s.status = 'ACTIVE' from staff s where s.id = ?";
    return jdbc.sql(sql)
        .param(id)
        .query((rs, i) ->
            new Borrower(
                student ? "STUDENT" : "STAFF",
                id,
                rs.getString(1),
                rs.getString(2),
                rs.getBoolean(3)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Borrower"));
  }

  static String like(String term) {
    return "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }

  static String req(String v, int max, String label) {
    String t = v == null ? "" : v.trim();
    if (t.isEmpty()) {
      throw ApiException.badRequest("missing_field", label + " is required.");
    }
    if (t.length() > max) {
      throw ApiException.badRequest("too_long", label + " is too long (max " + max + ").");
    }
    return t;
  }

  static String opt(String v, int max, String label) {
    return v == null || v.isBlank() ? null : req(v, max, label);
  }

  static String oneOf(String v, Set<String> allowed, String label) {
    String t = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    if (!allowed.contains(t)) {
      throw ApiException.badRequest("invalid_value", "Choose a valid " + label + ".");
    }
    return t;
  }

  static int range(Integer v, int min, int max, String label) {
    if (v == null || v < min || v > max) {
      throw ApiException.badRequest(
          "invalid_value", label + " runs from " + min + " to " + max + ".");
    }
    return v;
  }

  static long money(Long paise, long max, String label) {
    if (paise == null || paise < 0 || paise > max) {
      throw ApiException.badRequest("invalid_value", "Enter a valid " + label + ".");
    }
    return paise;
  }
}
