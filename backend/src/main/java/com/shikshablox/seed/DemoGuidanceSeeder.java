package com.shikshablox.seed;

import com.shikshablox.modules.guidance.GuidanceService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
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

/**
 * A sample counselling record for one student of the fictional Greenfield Demo School, which takes
 * M37 as an add-on. The universities are invented. Runs once. Demo data only.
 */
@Component
@Order(74)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoGuidanceSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoGuidanceSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final GuidanceService guidance;
  private final JdbcClient jdbc;

  DemoGuidanceSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      GuidanceService guidance,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.guidance = guidance;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "GUIDANCE");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from guid_student").query(Long.class).single() == 0) {
              seed();
            }
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo guidance seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    UUID student =
        jdbc.sql(
                "select s.id from student s join student_enrolment e on e.student_id = s.id join class_section c on c.id = e.class_section_id"
                    + " join sis_settings y on y.organization_id = s.organization_id and y.current_year = e.academic_year"
                    + " where s.status = 'ENROLLED' order by c.grade_order desc, c.section, s.name limit 1")
            .query(UUID.class)
            .optional()
            .orElse(null);
    if (student == null) {
      return;
    }
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    guidance.start(student);
    guidance.saveProfile(
        student,
        new GuidanceService.ProfileInput("Environmental engineering", "India, Netherlands", null));
    guidance.addMeeting(
        student,
        new GuidanceService.MeetingInput(
            today.minusDays(10),
            "ONE_TO_ONE",
            "Talked about courses that combine science and design.",
            null,
            "Read about three courses and note what each one asks for.",
            today.plusDays(12)));
    guidance.saveChoice(
        student,
        null,
        new GuidanceService.ChoiceInput(
            "Sample Institute of Technology",
            "Environmental Engineering",
            "India",
            "MATCH",
            today.plusDays(40),
            "University website"));
    guidance.saveChoice(
        student,
        null,
        new GuidanceService.ChoiceInput(
            "Example University Delta",
            "Civil and Environmental Engineering",
            "Netherlands",
            "REACH",
            today.plusDays(75),
            "National portal"));
    log.info("Seeded sample counselling record for greenfield");
  }
}
