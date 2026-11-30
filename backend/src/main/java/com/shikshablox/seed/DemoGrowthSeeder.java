package com.shikshablox.seed;

import com.shikshablox.modules.growth.AppraisalService;
import com.shikshablox.modules.growth.MyGrowthService;
import com.shikshablox.modules.growth.TrainingService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Sample training and appraisal for the fictional Greenfield Demo School, which has staff growth as
 * an add-on: a catalogue with required courses, records (some about to lapse), a person's entry
 * waiting to be checked and an open appraisal cycle. Runs once. Demo data only.
 */
@Component
@Order(50)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoGrowthSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoGrowthSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final TrainingService training;
  private final AppraisalService appraisals;
  private final MyGrowthService mine;
  private final JdbcClient jdbc;

  DemoGrowthSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      TrainingService training,
      AppraisalService appraisals,
      MyGrowthService mine,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.training = training;
    this.appraisals = appraisals;
    this.mine = mine;
    this.jdbc = jdbc;
  }

  private record Person(UUID staff, UUID user, String email) {}

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "STAFF_GROWTH");
      List<Person> people =
          TenantContext.callInTenant(
              org.id(),
              () ->
                  jdbc.sql(
                          "select s.id, s.user_id, u.email::text from staff s left join app_user u on u.id = s.user_id"
                              + " where s.status = 'ACTIVE' order by s.employee_code")
                      .query((r, i) ->
                          new Person(
                              r.getObject(1, UUID.class),
                              r.getObject(2, UUID.class),
                              r.getString(3)))
                      .list());
      Person admin = find(people, "admin@greenfield.test");
      if (admin == null) {
        return;
      }
      try (var ignored = TenantContext.forTenant(org.id(), admin.user())) {
        if (jdbc.sql("select count(*) from training_course").query(Long.class).single() > 0) {
          return;
        }
        seed(org.id(), people);
        log.info("Seeded sample staff growth for greenfield");
      }
    } catch (RuntimeException e) {
      log.warn("Demo staff growth seed skipped: {}", e.getMessage());
    }
  }

  private static Person find(List<Person> people, String email) {
    return people.stream().filter(p -> email.equals(p.email())).findFirst().orElse(null);
  }

  private UUID course(String title, String category, int hours, Integer months, String mandatory) {
    return training
        .saveCourse(
            null,
            new TrainingService.CourseInput(
                title,
                "Sample training provider",
                category,
                BigDecimal.valueOf(hours),
                months,
                mandatory,
                true))
        .stream()
        .filter(c -> c.title().equals(title))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private void record(List<UUID> staff, UUID course, LocalDate on) {
    if (!staff.isEmpty()) {
      training.record(
          staff,
          new TrainingService.RecordInput(course, null, null, null, on, null, null, "Sample"));
    }
  }

  private void seed(UUID org, List<Person> people) {
    LocalDate today = LocalDate.now(IST);
    UUID safeguarding =
        course("Child safeguarding and POCSO awareness", "SAFEGUARDING", 6, 12, "ALL");
    UUID fire = course("Fire safety and evacuation", "SAFETY", 3, 12, "ALL");
    UUID aid = course("Basic first aid", "FIRST_AID", 8, 36, "TEACHING");
    UUID inclusive = course("Inclusive classrooms", "TEACHING", 12, null, "NONE");
    course("Subject enrichment workshop", "SUBJECT", 10, null, "NONE");

    List<UUID> current = new ArrayList<>();
    List<UUID> lapsing = new ArrayList<>();
    int i = 0;
    for (Person p : people) {
      if (i % 5 == 3) {
        // Left without the required course, so the "due" list has something in it.
      } else if (i % 4 == 1) {
        lapsing.add(p.staff());
      } else {
        current.add(p.staff());
      }
      i++;
    }
    record(current, safeguarding, today.minusMonths(3));
    record(lapsing, safeguarding, today.minusMonths(11));
    record(current, fire, today.minusMonths(5));
    List<UUID> teachers =
        jdbc.sql("select id from staff where teaching and status = 'ACTIVE'")
            .query(UUID.class)
            .list();
    record(teachers, aid, today.minusMonths(14));
    record(teachers, inclusive, today.minusDays(40));

    Person teacher = find(people, "teacher@greenfield.test");
    Person exams = find(people, "exams@greenfield.test");
    Person counsellor = find(people, "counsellor@greenfield.test");
    if (teacher == null || exams == null) {
      return;
    }
    UUID admin = find(people, "admin@greenfield.test").user();
    List<AppraisalService.Criterion> criteria =
        List.of(
            new AppraisalService.Criterion("Teaching and learning", 40),
            new AppraisalService.Criterion("Pupil care and safety", 30),
            new AppraisalService.Criterion("Teamwork", 15),
            new AppraisalService.Criterion("Professional development", 15));
    int year = today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1;
    var cycle =
        appraisals.saveCycle(
            null,
            new AppraisalService.CycleInput(
                "Annual appraisal " + year + "-" + String.format("%02d", (year + 1) % 100),
                LocalDate.of(year, 4, 1),
                LocalDate.of(year + 1, 3, 31),
                today.plusDays(21),
                today.plusDays(42),
                criteria,
                true));
    List<AppraisalService.Row> rows =
        appraisals.add(cycle.id(), List.of(teacher.staff(), exams.staff()), admin);
    appraisals.setStatus(cycle.id(), "OPEN");
    UUID teachers1 = of(rows, teacher.staff());
    UUID exams1 = of(rows, exams.staff());
    List<UUID> peers = new ArrayList<>();
    peers.add(teacher.user());
    if (counsellor != null) {
      peers.add(counsellor.user());
    }
    appraisals.setPeers(exams1, peers);
    try (var ignored = TenantContext.forTenant(org, teacher.user())) {
      mine.addGoal(
          teachers1,
          new AppraisalService.GoalInput(
              "Raise reading fluency in class 3", "Termly reading check (sample)"));
      mine.addTraining(
          new TrainingService.RecordInput(
              null,
              "Phonics weekend course",
              "TEACHING",
              "Sample institute",
              today.minusDays(12),
              BigDecimal.valueOf(9),
              null,
              "Sample entry waiting to be checked"));
    }
    try (var ignored = TenantContext.forTenant(org, exams.user())) {
      mine.addGoal(
          exams1,
          new AppraisalService.GoalInput(
              "Publish results within ten days of each exam", "Publishing dates (sample)"));
      Map<String, Integer> scores = new LinkedHashMap<>();
      criteria.forEach(c -> scores.put(c.name(), 4));
      mine.saveSelf(
          exams1,
          new AppraisalService.SelfInput(
              scores, "A steady year; moderation is now on schedule. (sample)", true));
    }
  }

  private static UUID of(List<AppraisalService.Row> rows, UUID staff) {
    return rows.stream().filter(r -> r.staffId().equals(staff)).findFirst().orElseThrow().id();
  }
}
