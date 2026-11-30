package com.shikshablox.modules.transport;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings and input checks shared by the transport services. */
@Component
class TransportSupport {

  static final String MODULE = "TRANSPORT";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  record Settings(boolean boardingAlerts, int oneWayPercent) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  TransportSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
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

  Settings settings() {
    return jdbc.sql("select boarding_alerts, one_way_percent from transport_settings")
        .query((rs, i) -> new Settings(rs.getBoolean(1), rs.getInt(2)))
        .optional()
        .orElse(new Settings(false, 60));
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
