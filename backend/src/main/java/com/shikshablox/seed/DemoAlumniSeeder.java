package com.shikshablox.seed;

import com.shikshablox.modules.alumni.AlumniService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * Invented alumni and an event for the fictional Greenfield Demo School, which takes M25 as an
 * add-on. Runs once. Demo data only.
 */
@Component
@Order(72)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoAlumniSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoAlumniSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final AlumniService alumni;
  private final JdbcClient jdbc;

  DemoAlumniSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      AlumniService alumni,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.alumni = alumni;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "ALUMNI");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from alum").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample alumni for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo alumni seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    alumni.add(
        new AlumniService.AlumInput(
            "Sample Alumna",
            2015,
            "+91 90000 00401",
            "alumna@example.com",
            "Hyderabad",
            "Engineer",
            "Engineering careers",
            true));
    alumni.add(
        new AlumniService.AlumInput(
            "Sample Alumnus", 2018, null, "alumnus@example.com", "Pune", "Doctor", null, false));
    LocalDate day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(45);
    alumni.saveEvent(
        null,
        new AlumniService.EventInput(
            "Annual alumni meet",
            day.atTime(LocalTime.of(17, 0)),
            "School assembly hall",
            "Meet your teachers and classmates.",
            150,
            true));
  }
}
