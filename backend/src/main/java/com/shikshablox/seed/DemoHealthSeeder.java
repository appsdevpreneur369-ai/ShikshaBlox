package com.shikshablox.seed;

import com.shikshablox.modules.health.RecordService;
import com.shikshablox.modules.health.VisitService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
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
 * Sample health room records for the fictional Greenfield Demo School: one child with an allergy
 * and a medicine waiting for the demo parent's consent, a past visit, immunisations and health
 * checks. Runs once. Demo data only; nothing here describes a real child.
 */
@Component
@Order(53)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoHealthSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoHealthSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final RecordService records;
  private final VisitService visits;
  private final JdbcClient jdbc;

  DemoHealthSeeder(
      OrganizationService organizations,
      RecordService records,
      VisitService visits,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.records = records;
    this.visits = visits;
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
                        "select (select count(*) from health_profile) + (select count(*) from health_visit)")
                    .query(Long.class)
                    .single()
                > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample health records for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo health seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate today = LocalDate.now(IST);
    List<UUID> pupils =
        jdbc.sql(
                "select id from student where status = 'ENROLLED' order by (name = 'Aarav Sharma') desc, admission_no limit 6")
            .query(UUID.class)
            .list();
    if (pupils.isEmpty()) {
      return;
    }
    UUID first = pupils.get(0);
    records.saveProfile(
        first,
        new RecordService.Profile(
            "Peanuts (sample)",
            "Mild asthma (sample)",
            null,
            "If breathing is difficult: sit upright, use the inhaler as agreed, call the parent and a doctor. (sample)",
            "Family doctor (sample)"));
    records.requestMedicine(
        first,
        new RecordService.MedicationInput(
            "Reliever inhaler (sample)",
            "As written on the prescription",
            "Only if wheezing, as the doctor advised",
            today,
            today.plusDays(120),
            2));
    records.addImmunisation(first, "Tetanus booster (sample)", today.minusMonths(14), null);
    int n = 0;
    for (UUID id : pupils) {
      n++;
      records.saveCheck(
          id,
          new RecordService.CheckInput(
              today.minusDays(60),
              BigDecimal.valueOf(110 + n * 4L),
              BigDecimal.valueOf(18 + n * 2L),
              "6/6",
              n == 3 ? "6/12" : "6/6",
              n == 4 ? "Cavity noted; see a dentist" : "Healthy",
              null));
    }
    if (pupils.size() > 1) {
      VisitService.Visit v =
          visits.arrive(
              new VisitService.VisitInput(
                  pupils.get(1),
                  "Headache (sample)",
                  "No fever",
                  new BigDecimal("36.8"),
                  "Water and rest"));
      visits.leave(v.id(), new VisitService.Closing(null, null, "BACK_TO_CLASS"));
    }
  }
}
