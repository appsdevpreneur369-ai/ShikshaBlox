package com.shikshablox.modules.activities;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Plan, permission and year lookups shared by the activities services. */
@Component
class ActivitySupport {

  static final String MODULE = "ACTIVITIES";

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  ActivitySupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  void require(String feature) {
    entitlements.requireModule(MODULE);
    if (!has(feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  /** Whether the signed-in person looks after all activities (not just their own clubs). */
  boolean manager() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("activities:manage"));
  }

  UUID me() {
    return TenantContext.userId().orElse(null);
  }

  String year() {
    return jdbc.sql("select current_year from sis_settings")
        .query(String.class)
        .optional()
        .orElseThrow(
            () -> ApiException.conflict("no_classes", "Set up this year's classes first."));
  }

  String studentName(UUID id) {
    return jdbc.sql("select name from student where id = ?")
        .param(id)
        .query(String.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Student"));
  }
}
