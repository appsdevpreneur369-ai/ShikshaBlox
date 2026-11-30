package com.shikshablox.modules.idcards;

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

/** People who can hold a card, and input checks shared by the ID card services. */
@Component
class CardSupport {

  static final String MODULE = "ID_CARDS";
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  /** A student or a member of staff. */
  record Holder(String type, UUID id, String name, boolean active) {
    boolean student() {
      return "STUDENT".equals(type);
    }

    String column() {
      return student() ? "student_id" : "staff_id";
    }
  }

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  CardSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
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

  static String type(String v) {
    return oneOf(v, Set.of("STUDENT", "STAFF"), "kind of holder");
  }

  Holder holder(String type, UUID id) {
    String t = type(type);
    String sql =
        "STUDENT".equals(t)
            ? "select name, status = 'ENROLLED' from student where id = ?"
            : "select name, status = 'ACTIVE' from staff where id = ?";
    return jdbc.sql(sql)
        .param(id)
        .query((rs, i) -> new Holder(t, id, rs.getString(1), rs.getBoolean(2)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("STUDENT".equals(t) ? "Student" : "Staff member"));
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
}
