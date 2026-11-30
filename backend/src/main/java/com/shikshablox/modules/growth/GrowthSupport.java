package com.shikshablox.modules.growth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings, lookups and input checks shared by the growth services. */
@Component
class GrowthSupport {

  static final String MODULE = "STAFF_GROWTH";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  record Settings(BigDecimal targetHours, int yearStart) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;
  private final ObjectMapper json;

  GrowthSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements, ObjectMapper json) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
    this.json = json;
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
          "This feature is part of staff growth, which your plan does not include.");
    }
  }

  static LocalDate today() {
    return LocalDate.now(IST);
  }

  Settings settings() {
    return jdbc.sql("select cpd_target_hours, year_start from growth_settings")
        .query((rs, i) -> new Settings(rs.getBigDecimal(1), rs.getInt(2)))
        .optional()
        .orElse(new Settings(BigDecimal.valueOf(50), 4));
  }

  UUID me() {
    return TenantContext.userId().orElseThrow(ApiException::forbidden);
  }

  /** The signed-in person's staff record, or null when their sign-in has none. */
  UUID myStaffId() {
    return jdbc.sql("select id from staff where user_id = ? and status = 'ACTIVE'")
        .param(me())
        .query(UUID.class)
        .optional()
        .orElse(null);
  }

  String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T read(String value, TypeReference<T> type) {
    try {
      return json.readValue(value, type);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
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

  static BigDecimal hours(BigDecimal v) {
    if (v == null || v.signum() < 0 || v.compareTo(BigDecimal.valueOf(500)) > 0) {
      throw ApiException.badRequest("invalid_value", "Enter hours from 0 to 500.");
    }
    return v.setScale(1, java.math.RoundingMode.HALF_UP);
  }
}
