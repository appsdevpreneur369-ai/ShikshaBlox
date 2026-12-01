package com.shikshablox.seed;

import com.shikshablox.modules.trips.ExcursionService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A sample approved trip for the fictional Greenfield Demo School. Runs once. Demo data only. */
@Component
@Order(60)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoExcursionSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoExcursionSeeder.class);

  private final OrganizationService organizations;
  private final ExcursionService excursions;
  private final JdbcClient jdbc;

  DemoExcursionSeeder(
      OrganizationService organizations, ExcursionService excursions, JdbcClient jdbc) {
    this.organizations = organizations;
    this.excursions = excursions;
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
            if (jdbc.sql("select count(*) from trip").query(Long.class).single() > 0) {
              return null;
            }
            DemoActing.asManager("trips:approve", this::seed);
            log.info("Seeded sample trip for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo trip seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(20);
    UUID trip =
        excursions
            .save(
                null,
                new ExcursionService.TripInput(
                    "Science centre visit",
                    "Sample Science Centre, Hyderabad",
                    "See the experiments from this term in action.",
                    day.atTime(LocalTime.of(8, 30)),
                    day.atTime(LocalTime.of(15, 30)),
                    "School front gate",
                    "Water bottle, snack and school uniform.",
                    "+91 90000 00112",
                    25_000L,
                    day.minusDays(3)))
            .trip()
            .id();
    excursions.addRisk(
        trip, "Road travel", "MEDIUM", "School bus with attendant; headcount at every stop.");
    excursions.addRisk(trip, "A child gets separated", "MEDIUM", "Groups of eight with one adult.");
    jdbc.sql("select id from app_user where email = 'teacher@greenfield.test'")
        .query(UUID.class)
        .optional()
        .ifPresent(teacher -> excursions.addStaff(trip, teacher, "LEAD"));
    excursions.approve(trip);
    jdbc.sql(
            "select c.id from class_section c join sis_settings y on y.current_year = c.academic_year where c.grade = 'Class 3' order by c.section limit 1")
        .query(UUID.class)
        .optional()
        .ifPresent(section -> excursions.invite(trip, null, section));
  }
}
