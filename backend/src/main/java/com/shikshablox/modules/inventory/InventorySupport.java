package com.shikshablox.modules.inventory;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Plan, permission and numbering helpers of the stores. */
@Component
class InventorySupport {

  static final String MODULE = "INVENTORY";

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  InventorySupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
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
          "This feature is available on the Global plan.");
    }
  }

  static boolean holds(String authority) {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(authority));
  }

  static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  /** The next running number of a table, safe against two people saving at once. */
  int next(String table) {
    if (!table.matches("inv_[a-z_]+")) {
      throw new IllegalArgumentException(table);
    }
    jdbc.sql("select pg_advisory_xact_lock(hashtext(? || ?))")
        .params(table, TenantContext.requireOrganizationId().toString())
        .query((rs, i) -> 0)
        .single();
    return jdbc.sql("select coalesce(max(number), 0) + 1 from " + table)
        .query(Integer.class)
        .single();
  }
}
