package com.shikshablox.seed;

import com.shikshablox.modules.behaviour.BehaviourService;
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

/** Sample behaviour records for the fictional Greenfield Demo School. Runs once. Demo data only. */
@Component
@Order(57)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoBehaviourSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoBehaviourSeeder.class);

  private final OrganizationService organizations;
  private final BehaviourService behaviour;
  private final JdbcClient jdbc;

  DemoBehaviourSeeder(
      OrganizationService organizations, BehaviourService behaviour, JdbcClient jdbc) {
    this.organizations = organizations;
    this.behaviour = behaviour;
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
            if (jdbc.sql("select count(*) from behaviour_category").query(Long.class).single()
                > 0) {
              return null;
            }
            DemoActing.asManager("behaviour:manage", this::seed);
            log.info("Seeded sample behaviour records for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo behaviour seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    Map<String, UUID> categories =
        behaviour.usualCategories().categories().stream()
            .collect(
                Collectors.toMap(BehaviourService.Category::name, BehaviourService.Category::id));
    List<UUID> students =
        jdbc.sql("select id from student where status = 'ENROLLED' order by name desc limit 6")
            .query(UUID.class)
            .list();
    if (students.size() < 3) {
      return;
    }
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    add(
        students.get(0),
        categories.get("Kindness and helping"),
        "Helped a new classmate settle in.",
        2);
    add(students.get(1), categories.get("Excellent work"), "Outstanding science project.", 4);
    add(students.get(2), categories.get("Disturbing the class"), "Talking during the lesson.", 9);
    add(students.get(2), categories.get("Hurtful behaviour"), "Unkind words at lunch.", 3);
    behaviour.plan(
        new BehaviourService.ActionInput(
            students.get(1),
            "MENTORING",
            today.plusDays(3).atTime(LocalTime.of(15, 0)),
            "Room 4",
            "Plan the next project together.",
            false));
  }

  private void add(UUID student, UUID category, String note, int daysAgo) {
    behaviour.add(
        new BehaviourService.EntryInput(
            student,
            category,
            note,
            LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(daysAgo),
            null,
            false));
  }
}
