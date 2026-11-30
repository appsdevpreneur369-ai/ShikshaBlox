package com.shikshablox.seed;

import com.shikshablox.modules.recruitment.ApplicantService;
import com.shikshablox.modules.recruitment.InterviewService;
import com.shikshablox.modules.recruitment.OfferService;
import com.shikshablox.modules.recruitment.VacancyService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
 * Sample hiring for the fictional Greenfield Demo School, which has recruitment as an add-on: two
 * open positions and one awaiting approval, applicants at different stages, an interview and an
 * approved offer. Runs once. Demo data only.
 */
@Component
@Order(49)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoRecruitmentSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoRecruitmentSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final VacancyService vacancies;
  private final ApplicantService applicants;
  private final InterviewService interviews;
  private final OfferService offers;
  private final JdbcClient jdbc;

  DemoRecruitmentSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      VacancyService vacancies,
      ApplicantService applicants,
      InterviewService interviews,
      OfferService offers,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.vacancies = vacancies;
    this.applicants = applicants;
    this.interviews = interviews;
    this.offers = offers;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "RECRUITMENT");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from vacancy").query(Long.class).single() > 0) {
              return null;
            }
            seed(org.id());
            log.info("Seeded sample recruitment for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo recruitment seed skipped: {}", e.getMessage());
    }
  }

  private void seed(UUID org) {
    LocalDate today = LocalDate.now(IST);
    var maths =
        publish(
            "Mathematics teacher (classes 6 to 10)",
            "Academics",
            true,
            2,
            "Teach mathematics to the middle and secondary classes, plan lessons and support weaker learners.",
            "B.Ed. with a degree in mathematics; two years of school teaching preferred.",
            today.plusDays(40));
    var attendant =
        publish(
            "School bus attendant",
            "Transport",
            false,
            1,
            "Travel with children on the bus morning and afternoon and see them safely on and off.",
            "Comfortable with young children; police verification is required before joining.",
            today.plusDays(25));
    var librarian =
        vacancies.save(
            null,
            new VacancyService.Input(
                "Librarian",
                "Academics",
                "Greenfield campus",
                "PERMANENT",
                false,
                1,
                "Run the school library and reading programme.",
                "B.Lib. or equivalent.",
                today.plusDays(60),
                true),
            true);
    vacancies.act(librarian.id(), "submit", null);

    UUID priya = apply(maths.id(), "Priya Raman", "+91 90000 81001", "M.Sc. Mathematics, B.Ed.", 6);
    UUID arjun = apply(maths.id(), "Arjun Mehta", "+91 90000 81002", "B.Sc., B.Ed.", 3);
    apply(maths.id(), "Sana Sheikh", "+91 90000 81003", "M.Sc. Mathematics", 1);
    UUID kiran = apply(attendant.id(), "Kiran Kumari", "+91 90000 81004", "Class 12", 4);

    List<UUID> panel =
        jdbc.sql(
                "select u.id from role_assignment r join app_user u on u.id = r.user_id where r.organization_id = ?"
                    + " and u.email::text in ('exams@greenfield.test', 'teacher@greenfield.test')")
            .param(org)
            .query(UUID.class)
            .list();
    if (!panel.isEmpty()) {
      applicants.move(priya, "SHORTLISTED", "Strong subject background (sample)");
      Instant when =
          today.plusDays(3).atTime(11, 0).atZone(IST).toInstant().truncatedTo(ChronoUnit.MINUTES);
      interviews.schedule(
          priya, new InterviewService.Input(when, "DEMO_CLASS", "Room 12, secondary block", panel));
      interviews.schedule(
          arjun,
          new InterviewService.Input(
              Instant.now().plus(Duration.ofDays(5)), "IN_PERSON", "Principal's office", panel));
    }
    applicants.move(kiran, "SELECTED", "Met in person (sample)");
    OfferService.Joining offer =
        offers.create(
            kiran,
            new OfferService.Input(
                "Bus attendant", today.plusDays(14), 14_500_00L, today.plusDays(7), null));
    offers.approve(offer.offers().get(0).id());
  }

  private VacancyService.Vacancy publish(
      String title,
      String department,
      boolean teaching,
      int openings,
      String description,
      String requirements,
      LocalDate closes) {
    var v =
        vacancies.save(
            null,
            new VacancyService.Input(
                title,
                department,
                "Greenfield campus",
                "PERMANENT",
                teaching,
                openings,
                description,
                requirements,
                closes,
                true),
            true);
    vacancies.act(v.id(), "submit", null);
    return vacancies.act(v.id(), "approve", null);
  }

  private UUID apply(UUID vacancy, String name, String phone, String qualification, int years) {
    var a =
        applicants.add(
            vacancy,
            new ApplicantService.Details(
                name,
                phone,
                name.toLowerCase().replace(' ', '.') + "@example.com",
                qualification,
                BigDecimal.valueOf(years),
                "Sample Public School",
                "Sample application for the demo school.",
                "REFERRAL",
                true));
    applicants.addFile(a.id(), "Résumé", "resume-sample.pdf", pdf(name));
    return a.id();
  }

  /** A one-page sample PDF. */
  private static byte[] pdf(String name) {
    String stream = "BT /F1 18 Tf 72 760 Td (Sample resume: " + name + ") Tj ET";
    String[] objects = {
      "<< /Type /Catalog /Pages 2 0 R >>",
      "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
      "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
      "<< /Length " + stream.length() + " >>\nstream\n" + stream + "\nendstream",
      "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
    };
    StringBuilder out = new StringBuilder("%PDF-1.4\n");
    int[] at = new int[objects.length];
    for (int i = 0; i < objects.length; i++) {
      at[i] = out.length();
      out.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
    }
    int xref = out.length();
    out.append("xref\n0 ").append(objects.length + 1).append("\n0000000000 65535 f \n");
    for (int offset : at) {
      out.append(String.format("%010d 00000 n \n", offset));
    }
    out.append("trailer\n<< /Size ")
        .append(objects.length + 1)
        .append(" /Root 1 0 R >>\nstartxref\n")
        .append(xref)
        .append("\n%%EOF\n");
    return out.toString().getBytes(StandardCharsets.US_ASCII);
  }
}
