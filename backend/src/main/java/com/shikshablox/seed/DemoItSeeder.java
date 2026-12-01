package com.shikshablox.seed;

import com.shikshablox.modules.itassets.ItService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sample devices and device rules for the fictional Greenfield Demo School, which takes M42 as an
 * add-on. Runs once. Demo data only.
 */
@Component
@Order(67)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoItSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoItSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final ItService it;
  private final JdbcClient jdbc;

  DemoItSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      ItService it,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.it = it;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "IT_ASSETS");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from it_device").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample IT devices for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo IT seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    it.publish(
        """
        Sample rules for school and personal devices (replace with your school's own).
        1. Use devices for school work.
        2. Do not share passwords.
        3. Report loss or damage the same day.
        """);
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    String[][] devices = {
      {"TAB-001", "TABLET", "Sample tablet 10 inch"},
      {"TAB-002", "TABLET", "Sample tablet 10 inch"},
      {"LAP-001", "LAPTOP", "Sample laptop 14 inch"}
    };
    for (String[] d : devices) {
      it.saveDevice(
          null,
          new ItService.DeviceInput(
              d[0],
              d[1],
              d[2],
              "SN-" + d[0],
              today.minusMonths(6),
              today.plusMonths(6),
              "WORKING",
              null));
    }
  }
}
