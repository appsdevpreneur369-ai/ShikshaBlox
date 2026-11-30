package com.shikshablox.seed;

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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A sample external exam entry for the fictional Greenfield Demo School (which stops at Class 5, so
 * there are no board exams): a Science Olympiad entry for Classes 1, 3 and 5 with candidates built
 * and two subjects. Runs once. Demo data only.
 */
@Component
@Order(45)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoExternalExamsSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoExternalExamsSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  DemoExternalExamsSeeder(
      OrganizationService organizations, JdbcClient jdbc, TransactionTemplate tx) {
    this.organizations = organizations;
    this.jdbc = jdbc;
    this.tx = tx;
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
            if (jdbc.sql("select count(*) from ext_session").query(Long.class).single() > 0) {
              return null;
            }
            tx.executeWithoutResult(s -> seed(org.id()));
            log.info("Seeded a sample external exam entry for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo external exams seed skipped: {}", e.getMessage());
    }
  }

  private void seed(UUID org) {
    String year =
        jdbc.sql("select current_year from sis_settings")
            .query(String.class)
            .optional()
            .orElse(null);
    if (year == null) {
      return;
    }
    UUID session =
        jdbc.sql(
                "insert into ext_session (organization_id, academic_year, board, kind, title, grades, fee_paise, deadline, min_subjects, max_subjects)"
                    + " values (?, ?, 'OTHER', 'OTHER', 'National Science Olympiad (sample)', ARRAY['Class 1', 'Class 3', 'Class 5'], 12500, ?, 1, 2) returning id")
            .params(org, year, LocalDate.now(IST).plusDays(20))
            .query(UUID.class)
            .single();
    UUID sci =
        jdbc.sql(
                "insert into ext_subject (organization_id, session_id, code, name, compulsory, sort_order) values (?, ?, 'NSO', 'Science', true, 1) returning id")
            .params(org, session)
            .query(UUID.class)
            .single();
    jdbc.sql(
            "insert into ext_subject (organization_id, session_id, code, name, compulsory, sort_order) values (?, ?, 'IMO', 'Mathematics', false, 2)")
        .params(org, session)
        .update();
    jdbc.sql(
            "insert into ext_candidate (organization_id, session_id, student_id, subject_ids, fee_paid, receipt_no)"
                + " select ?, ?, st.id, ?, st.name < 'M', case when st.name < 'M' then 'R-' || left(st.admission_no, 12) end"
                + " from student_enrolment e join student st on st.id = e.student_id join class_section c on c.id = e.class_section_id"
                + " where e.academic_year = ? and st.status = 'ENROLLED' and c.grade in ('Class 1', 'Class 3', 'Class 5')")
        .params(org, session, new UUID[] {sci}, year)
        .update();
  }
}
