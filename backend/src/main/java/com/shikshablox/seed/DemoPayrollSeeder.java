package com.shikshablox.seed;

import com.shikshablox.modules.payroll.PayrollRunService;
import com.shikshablox.modules.payroll.PayrollSetupService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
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
 * Sample payroll for the fictional Greenfield Demo School: example statutory settings, a salary and
 * made-up bank details for every staff member, and last month approved and paid. Runs once. Demo
 * data only; the rates are examples, not advice.
 */
@Component
@Order(48)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoPayrollSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoPayrollSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final PayrollSetupService setup;
  private final PayrollRunService runs;
  private final JdbcClient jdbc;

  DemoPayrollSeeder(
      OrganizationService organizations,
      PayrollSetupService setup,
      PayrollRunService runs,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.setup = setup;
    this.runs = runs;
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
            if (jdbc.sql("select count(*) from payroll_run").query(Long.class).single() > 0
                || jdbc.sql("select count(*) from staff").query(Long.class).single() == 0) {
              return null;
            }
            seed();
            log.info("Seeded sample payroll for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo payroll seed skipped: {}", e.getMessage());
    }
  }

  private record Person(UUID id, String designation) {}

  private static long rs(long rupees) {
    return rupees * 100;
  }

  private void seed() {
    PayrollSetupService.Overview o = setup.overview();
    var current = o.settings().values();
    setup.saveSettings(
        new PayrollSetupService.SettingsInput(
            "CALENDAR",
            true,
            current.pfEmployeePct(),
            current.pfEmployerPct(),
            current.pfPensionPct(),
            current.pfWageCeiling(),
            true,
            true,
            current.esiEmployeePct(),
            current.esiEmployerPct(),
            current.esiWageLimit(),
            true,
            List.of(
                new PayrollSetupService.PtSlabView(rs(15_000), 0L, null),
                new PayrollSetupService.PtSlabView(rs(20_000), rs(150), null),
                new PayrollSetupService.PtSlabView(null, rs(200), null)),
            current.standardDeduction(),
            current.rebateLimit(),
            current.rebateMax(),
            new BigDecimal("4.00"),
            current.taxSlabs(),
            null,
            null,
            null,
            null));
    setup.confirmSettings();

    UUID basic = component(o, "BASIC");
    UUID hra = component(o, "HRA");
    UUID special = component(o, "SPL");
    YearMonth last = YearMonth.from(LocalDate.now(IST)).minusMonths(1);
    String from = last.minusMonths(7).toString();
    List<Person> people =
        jdbc.sql("select id, designation from staff where status = 'ACTIVE' order by employee_code")
            .query((r, i) -> new Person(r.getObject(1, UUID.class), r.getString(2)))
            .list();
    int n = 0;
    for (Person p : people) {
      n++;
      long pay =
          switch (p.designation() == null ? "" : p.designation()) {
            case "Principal" -> 95_000;
            case "Exam coordinator" -> 52_000;
            case "Accountant", "HR officer" -> 38_000;
            case "Teacher" -> 34_000;
            case "Bus driver" -> 19_000;
            case "Attendant" -> 14_000;
            default -> 26_000;
          };
      long b = pay / 2;
      long h = pay / 5;
      boolean esi = pay <= 21_000;
      long tds = pay >= 90_000 ? 2_500 : 0;
      List<PayrollSetupService.AmountInput> lines = new ArrayList<>();
      lines.add(new PayrollSetupService.AmountInput(basic, rs(b)));
      lines.add(new PayrollSetupService.AmountInput(hra, rs(h)));
      lines.add(new PayrollSetupService.AmountInput(special, rs(pay - b - h)));
      setup.saveSalary(
          p.id(),
          new PayrollSetupService.SalaryInput(from, lines, rs(tds), true, esi, true, "Sample"));
      setup.saveProfile(
          p.id(),
          new PayrollSetupService.ProfileInput(
              "AAAAA" + String.format("%04d", n) + "A",
              "1000000" + String.format("%05d", n),
              esi ? "10000000" + String.format("%02d", n) : null,
              "Sample Bank (demo)",
              "DEMO0000001",
              "00001234" + String.format("%04d", n)));
    }
    PayrollRunService.Run run = runs.create(last.toString());
    runs.approve(run.id());
    runs.markPaid(run.id(), LocalDate.now(IST), "Sample transfer");
  }

  private static UUID component(PayrollSetupService.Overview o, String code) {
    return o.components().stream()
        .filter(c -> c.code().equals(code))
        .findFirst()
        .orElseThrow()
        .id();
  }
}
