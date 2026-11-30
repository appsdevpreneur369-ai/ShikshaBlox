package com.shikshablox.seed;

import com.shikshablox.modules.gate.ReleaseService;
import com.shikshablox.modules.gate.SafetyService;
import com.shikshablox.modules.gate.VisitorService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
 * Sample gate records for the fictional Greenfield Demo School: visitors expected and inside, a
 * watch list entry, an extra authorised adult and one incident. Runs once. Demo data only.
 */
@Component
@Order(52)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoGateSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoGateSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final VisitorService visitors;
  private final ReleaseService releases;
  private final SafetyService safety;
  private final JdbcClient jdbc;

  DemoGateSeeder(
      OrganizationService organizations,
      VisitorService visitors,
      ReleaseService releases,
      SafetyService safety,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.visitors = visitors;
    this.releases = releases;
    this.safety = safety;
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
            if (jdbc.sql(
                        "select (select count(*) from gate_visit) + (select count(*) from gate_watch)")
                    .query(Long.class)
                    .single()
                > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample gate records for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo gate seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate today = LocalDate.now(IST);
    visitors.register(
        new VisitorService.VisitInput(
            "Vikram Rao",
            "+91 90000 80001",
            "Sample Book Suppliers",
            "Library book delivery",
            null,
            "Librarian",
            today,
            1,
            "TS09 DEMO 2001"));
    VisitorService.Visit inside =
        visitors.register(
            new VisitorService.VisitInput(
                "Anjali Menon",
                "+91 90000 80002",
                null,
                "Meeting about admission",
                null,
                "Front office",
                today,
                2,
                null));
    visitors.checkIn(
        inside.id(), new VisitorService.Arrival("DRIVING_LICENCE", "V-01", null, null), false);
    visitors.register(
        new VisitorService.VisitInput(
            "Joseph Mathew",
            "+91 90000 80003",
            "Sample Lab Services",
            "Science lab maintenance",
            null,
            "Science department",
            today.plusDays(1),
            2,
            null));
    visitors.saveWatch(
        null,
        new VisitorService.WatchInput(
            "Sample Blocked Person",
            "+91 90000 89999",
            "Sample entry to show how the watch list works.",
            true));
    jdbc.sql("select id from student where name = 'Aarav Sharma' and status = 'ENROLLED'")
        .query(UUID.class)
        .optional()
        .ifPresent(aarav ->
            releases.addCollector(
                aarav,
                new ReleaseService.CollectorInput(
                    "Kamala Sharma", "Grandmother", "+91 90000 80010", null),
                true));
    safety.report(
        new SafetyService.IncidentInput(
            "VEHICLE",
            Instant.now().minus(2, ChronoUnit.DAYS),
            "A delivery van stopped across the entrance during dispersal; asked to move. (sample)",
            null));
  }
}
