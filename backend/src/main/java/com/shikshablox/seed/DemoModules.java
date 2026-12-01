package com.shikshablox.seed;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Gives the demo school a module as the Global plan defines it, so that all of it can be tried. */
final class DemoModules {

  private DemoModules() {}

  static void fullModule(
      EntitlementService entitlements, JdbcClient jdbc, UUID organization, String module) {
    if (entitlements.grantAddOn(organization, module)) {
      return;
    }
    // The plan already includes a smaller part of it: widen the features.
    TenantContext.runAsSystem(
        "demo module features",
        () ->
            jdbc.sql(
                    "update entitlement set features = array(select jsonb_array_elements_text(e -> 'features')),"
                        + " depth = e ->> 'depth' from plan p cross join lateral jsonb_array_elements(p.entitlements) e"
                        + " where p.code = 'GLOBAL' and e ->> 'module' = entitlement.module_code"
                        + " and entitlement.organization_id = ? and entitlement.module_code = ?")
                .params(organization, module)
                .update());
  }
}
