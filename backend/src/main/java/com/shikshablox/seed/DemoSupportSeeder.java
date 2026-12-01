package com.shikshablox.seed;

import com.shikshablox.modules.support.SupportService;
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
 * An invented support plan and referral for the fictional Greenfield Demo School, which takes M24
 * as an add-on. Runs once. Demo data only.
 */
@Component
@Order(59)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoSupportSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoSupportSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final SupportService support;
  private final JdbcClient jdbc;

  DemoSupportSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      SupportService support,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.support = support;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "STUDENT_SUPPORT");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from support_plan").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample student support for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo student support seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    List<UUID> students =
        jdbc.sql("select id from student where status = 'ENROLLED' order by name limit 2 offset 3")
            .query(UUID.class)
            .list();
    if (students.size() < 2) {
      return;
    }
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    UUID plan =
        support
            .save(
                null,
                new SupportService.PlanInput(
                    students.get(0),
                    "LEARNING",
                    "Reading support",
                    "Reads below class level; confident when speaking.",
                    "Seat near the front. Give instructions one step at a time and extra time to read.",
                    "Extra reading practice twice a week. Please read together for ten minutes at home.",
                    today.minusDays(20),
                    today.plusDays(10),
                    true))
            .plan()
            .id();
    support.addGoal(plan, "Read a class passage aloud with confidence", "Monthly reading check");
    support.setStatus(plan, "ACTIVE");
    support.refer(students.get(1), "Seems withdrawn in the last two weeks.", false);
  }
}
