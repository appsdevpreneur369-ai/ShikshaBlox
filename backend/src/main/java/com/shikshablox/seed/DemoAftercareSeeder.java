package com.shikshablox.seed;

import com.shikshablox.modules.aftercare.AftercareService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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
 * Sample after-school programmes for the fictional Greenfield Demo School, which takes M36 as an
 * add-on. Runs once. Demo data only.
 */
@Component
@Order(61)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoAftercareSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoAftercareSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final AftercareService care;
  private final JdbcClient jdbc;

  DemoAftercareSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      AftercareService care,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.care = care;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "AFTERCARE");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from care_program").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample after-school care for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo after-school seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    UUID daycare =
        care.save(
                null,
                new AftercareService.ProgramInput(
                    "After-school day-care",
                    "DAYCARE",
                    "Supervised homework time, snack and play.",
                    null,
                    "2026-27",
                    "Monday to Friday, 3.00 to 6.00 pm",
                    "Activity room",
                    15,
                    null,
                    today.minusDays(10),
                    today.plusDays(60),
                    "FIRST_COME",
                    6_000L,
                    "HOUR",
                    true))
            .program()
            .id();
    care.save(
        null,
        new AftercareService.ProgramInput(
            "Robotics workshop",
            "ACTIVITY",
            "Build and program a simple robot.",
            "Sample Learning Partner",
            "Term 2",
            "Saturday, 10.00 am to 12.00 noon",
            "Computer lab",
            12,
            "Class 3, Class 4, Class 5",
            today.minusDays(3),
            today.plusDays(14),
            "LOTTERY",
            150_000L,
            "TERM",
            true));
    List<UUID> students =
        jdbc.sql("select id from student where status = 'ENROLLED' order by name limit 3")
            .query(UUID.class)
            .list();
    students.forEach(s -> care.add(daycare, s));
  }
}
