package com.shikshablox.seed;

import com.shikshablox.modules.programmes.AssessmentService;
import com.shikshablox.modules.programmes.ProgrammeService;
import com.shikshablox.modules.programmes.WorkService;
import com.shikshablox.platform.entitlement.EntitlementService;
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
 * Sample international courses for two students of the fictional Greenfield Demo School, which
 * takes M38 as an add-on. Runs once. Demo data only.
 */
@Component
@Order(73)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoProgrammeSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoProgrammeSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final ProgrammeService programmes;
  private final AssessmentService assessment;
  private final WorkService work;
  private final JdbcClient jdbc;

  DemoProgrammeSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      ProgrammeService programmes,
      AssessmentService assessment,
      WorkService work,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.programmes = programmes;
    this.assessment = assessment;
    this.work = work;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "INTL_PROGRAMMES");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from intl_course").query(Long.class).single() > 0) {
              return null;
            }
            DemoActing.asManager("intl:manage", this::seed);
            log.info("Seeded sample international programmes for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo programme seed skipped: {}", e.getMessage());
    }
  }

  private UUID user(String email) {
    return jdbc.sql("select id from app_user where email = ?")
        .param(email)
        .query(UUID.class)
        .optional()
        .orElse(null);
  }

  private UUID course(
      String programme, String name, String grading, String criteria, UUID teacher) {
    return programmes.saveCourse(
        null,
        new ProgrammeService.CourseInput(
            programme, name, grading, criteria, null, BigDecimal.ONE, false, teacher, true));
  }

  private void seed() {
    List<UUID> students =
        jdbc.sql(
                "select s.id from student s join student_enrolment e on e.student_id = s.id join class_section c on c.id = e.class_section_id"
                    + " join sis_settings y on y.organization_id = s.organization_id and y.current_year = e.academic_year"
                    + " where s.status = 'ENROLLED' order by c.grade_order desc, c.section, s.name limit 2")
            .query(UUID.class)
            .list();
    if (students.size() < 2) {
      return;
    }
    UUID teacher = user("teacher@greenfield.test");
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    UUID diploma = students.get(0);
    programmes.enrol(diploma, "DP", "May session, two years on");
    programmes.addCourse(
        diploma, course("DP", "Mathematics (sample)", "SEVEN", null, teacher), "HL");
    programmes.addCourse(
        diploma, course("DP", "English literature (sample)", "SEVEN", null, teacher), "SL");
    work.addProject(
        new WorkService.ProjectInput(
            diploma,
            "EXTENDED_ESSAY",
            "How does shade change the temperature of our playground?",
            teacher,
            today.plusMonths(6)));
    work.saveActivity(
        null,
        new WorkService.ActivityInput(
            diploma,
            "Weekend reading club for younger pupils",
            List.of("SERVICE", "CREATIVITY"),
            today.minusMonths(1),
            null,
            List.of(5, 6),
            teacher,
            null));

    UUID middle = students.get(1);
    programmes.enrol(middle, "MYP", "This school year");
    UUID science =
        course(
            "MYP",
            "Sciences (sample)",
            "CRITERIA",
            "Knowledge\nInquiry\nEvaluation\nReflection",
            teacher);
    programmes.addCourse(middle, science, null);
    UUID enrolment = assessment.course(science).get(0).enrolmentId();
    int[][] levels = {{4, 5, 4, 3}, {5, 5, 4, 4}, {6, 5, 5, 4}};
    for (int i = 0; i < levels.length; i++) {
      int[] l = levels[i];
      assessment.judge(
          enrolment,
          new AssessmentService.JudgementInput(
              "Sample task " + (i + 1),
              today.minusWeeks(6L - i * 2L),
              l[0],
              l[1],
              l[2],
              l[3],
              null));
    }
  }
}
