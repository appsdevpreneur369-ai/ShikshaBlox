package com.shikshablox.seed;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Gives the fictional Greenfield Demo School the integrations add-on. No keys or webhooks are
 * created: a key is a secret that only the person creating it should see. Demo data only.
 */
@Component
@Order(69)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoIntegrationSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoIntegrationSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;

  DemoIntegrationSeeder(OrganizationService organizations, EntitlementService entitlements) {
    this.organizations = organizations;
    this.entitlements = entitlements;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      if (entitlements.grantAddOn(org.id(), "INTEGRATIONS")) {
        log.info("Seeded sample integrations add-on for greenfield");
      }
    } catch (RuntimeException e) {
      log.warn("Demo integrations seed skipped: {}", e.getMessage());
    }
  }
}
