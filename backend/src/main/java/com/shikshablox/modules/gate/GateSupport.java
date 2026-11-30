package com.shikshablox.modules.gate;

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

/** Lookups and input checks shared by the gate services. */
@Component
class GateSupport {

  static final String MODULE = "GATE_SAFETY";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  /** A student's class this year, joined as {@code c}. */
  static final String CLASS =
      " left join sis_settings y on y.organization_id = st.organization_id"
          + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
          + " left join class_section c on c.id = e.class_section_id";

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  GateSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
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

  String myName() {
    return jdbc.sql("select display_name from app_user where id = ?")
        .param(me())
        .query(String.class)
        .optional()
        .orElse(null);
  }

  /** The escaped pattern for a name search. */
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

  static String phone(String v, boolean required) {
    String t = required ? req(v, 20, "Mobile number") : opt(v, 20, "Mobile number");
    if (t != null && !t.matches("[+0-9 -]{8,20}")) {
      throw ApiException.badRequest("invalid_phone", "Check the mobile number.");
    }
    return t;
  }

  static String oneOf(String v, Set<String> allowed, String label) {
    String t = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    if (!allowed.contains(t)) {
      throw ApiException.badRequest("invalid_value", "Choose a valid " + label + ".");
    }
    return t;
  }
}
