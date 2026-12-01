package com.shikshablox.seed;

import com.shikshablox.modules.activities.ClubService;
import com.shikshablox.modules.activities.HouseService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sample houses, points, a club, a team with fixtures and achievements for the fictional Greenfield
 * Demo School. Runs once. Demo data only.
 */
@Component
@Order(56)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoActivitiesSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoActivitiesSeeder.class);

  private final OrganizationService organizations;
  private final HouseService houses;
  private final ClubService clubs;
  private final JdbcClient jdbc;

  DemoActivitiesSeeder(
      OrganizationService organizations, HouseService houses, ClubService clubs, JdbcClient jdbc) {
    this.organizations = organizations;
    this.houses = houses;
    this.clubs = clubs;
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
            if (jdbc.sql("select count(*) from activity_house").query(Long.class).single() > 0) {
              return null;
            }
            DemoActing.asManager("activities:manage", this::seed);
            log.info("Seeded sample activities for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo activities seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    houses.saveHouse(null, new HouseService.HouseInput("Banyan", "#15803d", "Strong roots"));
    houses.saveHouse(null, new HouseService.HouseInput("Lotus", "#be185d", "Rise above"));
    houses.saveHouse(null, new HouseService.HouseInput("Peacock", "#1d4ed8", "Show your colours"));
    // Houses already written on student records are replaced by the sample ones.
    jdbc.sql("update student set house = null").update();
    jdbc.sql(
            "select c.id from class_section c join sis_settings y on y.current_year = c.academic_year order by c.grade_order, c.section")
        .query(UUID.class)
        .list()
        .forEach(houses::shareOut);

    List<UUID> students =
        jdbc.sql("select id from student where status = 'ENROLLED' order by name limit 12")
            .query(UUID.class)
            .list();
    String[] reasons = {
      "Helped a classmate", "Won the quiz round", "Kept the classroom clean", "Excellent project"
    };
    for (int i = 0; i < students.size(); i++) {
      houses.award(new HouseService.PointInput(null, students.get(i), 2 + i % 5, reasons[i % 4]));
    }

    Map<String, UUID> leaders =
        clubs.leaders().stream()
            .collect(
                Collectors.toMap(ClubService.Leader::name, ClubService.Leader::id, (a, b) -> a));
    UUID teacher =
        jdbc.sql("select id from app_user where email = 'teacher@greenfield.test'")
            .query(UUID.class)
            .optional()
            .filter(leaders::containsValue)
            .orElse(null);
    UUID science =
        clubs
            .save(
                null,
                new ClubService.ClubInput(
                    "Science club",
                    "CLUB",
                    "Experiments and model making.",
                    teacher,
                    "Friday, 3.00 to 4.00 pm",
                    "Science lab",
                    20,
                    true,
                    true))
            .club()
            .id();
    UUID football =
        clubs
            .save(
                null,
                new ClubService.ClubInput(
                    "Junior football",
                    "TEAM",
                    "Practice and inter-school matches.",
                    teacher,
                    "Tuesday and Thursday, 3.00 pm",
                    "School ground",
                    16,
                    true,
                    true))
            .club()
            .id();
    for (int i = 0; i < Math.min(8, students.size()); i++) {
      clubs.addMember(i % 2 == 0 ? science : football, students.get(i));
    }
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    clubs.saveFixture(
        football,
        null,
        new ClubService.FixtureInput(
            "Friendly match",
            "Sample Public School",
            "School ground",
            today.minusDays(10).atTime(LocalTime.of(15, 30)),
            "PLAYED",
            "WON",
            "2 - 1",
            null));
    clubs.saveFixture(
        football,
        null,
        new ClubService.FixtureInput(
            "Zonal league, first round",
            "Model High School",
            "City stadium",
            today.plusDays(12).atTime(LocalTime.of(9, 0)),
            "SCHEDULED",
            null,
            null,
            "Bring boots and water."));
    if (!students.isEmpty()) {
      houses.addAchievement(
          new HouseService.AchievementInput(
              students.get(0),
              science,
              "District science exhibition",
              "DISTRICT",
              "Second place",
              today.minusDays(20)));
    }
  }
}
