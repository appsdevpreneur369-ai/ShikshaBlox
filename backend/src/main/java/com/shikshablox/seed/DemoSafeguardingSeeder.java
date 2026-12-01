package com.shikshablox.seed;

import com.shikshablox.modules.safeguarding.SafeguardingService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Appoints the demo safeguarding lead of the fictional Greenfield Demo School. No sample concerns:
 * even invented ones would sit in a register that cannot be cleared. Demo data only.
 */
@Component
@Order(58)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoSafeguardingSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoSafeguardingSeeder.class);

  private final OrganizationService organizations;
  private final SafeguardingService safeguarding;
  private final JdbcClient jdbc;

  DemoSafeguardingSeeder(
      OrganizationService organizations, SafeguardingService safeguarding, JdbcClient jdbc) {
    this.organizations = organizations;
    this.safeguarding = safeguarding;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from safeguarding_member").query(Long.class).single()
                > 0) {
              return null;
            }
            jdbc.sql("select id from app_user where email = 'safeguarding@greenfield.test'")
                .query(UUID.class)
                .optional()
                .ifPresent(id -> {
                  safeguarding.appointUnchecked(id, "LEAD");
                  log.info("Seeded safeguarding lead for greenfield");
                });
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo safeguarding seed skipped: {}", e.getMessage());
    }
  }
}
