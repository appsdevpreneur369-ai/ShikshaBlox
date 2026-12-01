package com.shikshablox.seed;

import com.shikshablox.modules.facilities.FacilityService;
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
 * Sample spaces, a repair request and inspections for the fictional Greenfield Demo School, which
 * takes M41 as an add-on. Runs once. Demo data only.
 */
@Component
@Order(66)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoFacilitySeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoFacilitySeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final FacilityService facilities;
  private final JdbcClient jdbc;

  DemoFacilitySeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      FacilityService facilities,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.facilities = facilities;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "FACILITIES");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from fac_space").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample facilities for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo facilities seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    facilities.saveSpace(
        null, new FacilityService.SpaceInput("Assembly hall", "HALL", 300, true, true));
    facilities.saveSpace(
        null, new FacilityService.SpaceInput("Science lab", "LAB", 40, false, true));
    facilities.saveSpace(
        null, new FacilityService.SpaceInput("School ground", "GROUND", null, true, true));
    facilities.report(
        new FacilityService.TicketInput(
            "Fan not working", "Back row, left side.", "Class 3 A", "ELECTRICAL", "NORMAL"));
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    facilities.saveCheck(
        null,
        new FacilityService.CheckInput(
            "Fire extinguishers", "FIRE", true, 365, today.plusDays(20), "Office", true));
    facilities.saveCheck(
        null,
        new FacilityService.CheckInput(
            "Drinking water test", "WATER", true, 90, today.minusDays(2), "Office", true));
  }
}
