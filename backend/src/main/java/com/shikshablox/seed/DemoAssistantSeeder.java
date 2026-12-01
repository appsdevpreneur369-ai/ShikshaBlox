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

/** Gives the fictional Greenfield Demo School the drafting-help add-on. Demo data only. */
@Component
@Order(71)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoAssistantSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoAssistantSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;

  DemoAssistantSeeder(OrganizationService organizations, EntitlementService entitlements) {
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
      if (entitlements.grantAddOn(org.id(), "AI_COPILOT")) {
        log.info("Seeded sample drafting-help add-on for greenfield");
      }
    } catch (RuntimeException e) {
      log.warn("Demo assistant seed skipped: {}", e.getMessage());
    }
  }
}
