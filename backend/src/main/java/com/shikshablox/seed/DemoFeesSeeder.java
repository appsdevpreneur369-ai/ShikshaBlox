package com.shikshablox.seed;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.modules.fees.PaymentService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sample fees for the fictional Greenfield Demo School: three tuition terms and an activity fee per
 * class, optional transport, receipts for most families, a few overdue terms and one concession
 * waiting for approval. The UPI ID is deliberately not a real one, so nobody can pay it. Runs once,
 * in one transaction. Demo data only.
 */
@Component
@Order(46)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoFeesSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoFeesSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final FeeService fees;
  private final PaymentService payments;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  DemoFeesSeeder(
      OrganizationService organizations,
      FeeService fees,
      PaymentService payments,
      JdbcClient jdbc,
      TransactionTemplate tx) {
    this.organizations = organizations;
    this.fees = fees;
    this.payments = payments;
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
            if (jdbc.sql("select count(*) from fee_head").query(Long.class).single() > 0
                || jdbc.sql("select count(*) from student").query(Long.class).single() == 0) {
              return null;
            }
            tx.executeWithoutResult(s -> seed());
            log.info("Seeded sample fees for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo fees seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate today = LocalDate.now(IST);
    FeeService.Overview o =
        fees.saveSettings(
            new FeeService.SettingsView(
                "GDS-R",
                "greenfield.demo@notarealbank",
                "Greenfield Demo School",
                "Sample receipt from a fictional school.",
                10,
                "FLAT",
                10_000,
                0));
    for (String head : List.of("Tuition fee", "Admission fee", "Activity fee", "Transport")) {
      o = fees.saveHead(null, head, true);
    }
    UUID tuition = head(o, "Tuition fee");
    UUID activity = head(o, "Activity fee");
    UUID transport = head(o, "Transport");
    int start = Integer.parseInt(o.year().substring(0, 4));
    o = fees.createPlan(o.grades(), "Annual fees");
    for (FeeService.Plan p : o.plans()) {
      long term =
          p.grade().matches("Class [3-9].*")
              ? 1_600_000
              : p.grade().startsWith("Class") ? 1_400_000 : 1_200_000;
      item(p.id(), tuition, "Term 1 tuition", LocalDate.of(start, 4, 10), term, false);
      item(p.id(), activity, "Activity fee", LocalDate.of(start, 6, 10), 250_000, false);
      item(p.id(), tuition, "Term 2 tuition", LocalDate.of(start, 8, 10), term, false);
      item(p.id(), tuition, "Term 3 tuition", LocalDate.of(start, 12, 10), term, false);
      item(p.id(), transport, "Transport (full year)", LocalDate.of(start, 4, 10), 900_000, true);
      fees.assign(p.id());
    }

    record Pupil(UUID id, String name) {}
    List<Pupil> pupils =
        jdbc.sql("select id, name from student where status = 'ENROLLED' order by admission_no")
            .query((rs, i) -> new Pupil(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    int n = 0;
    for (Pupil p : pupils) {
      n++;
      // Aarav (the demo parent's son) still owes term 2; Tara is paid up to term 2.
      List<String> paid = new ArrayList<>();
      if (!p.name().equals("Kabir Khan")) {
        paid.add("Term 1 tuition");
        paid.add("Activity fee");
      }
      if (p.name().equals("Tara Sharma") || (n % 3 != 0 && !p.name().equals("Aarav Sharma"))) {
        paid.add("Term 2 tuition");
      }
      if (paid.isEmpty()) {
        continue;
      }
      FeeService.Ledger ledger = fees.ledger(p.id());
      List<FeeService.Charge> due =
          ledger.charges().stream().filter(c -> paid.contains(c.label())).toList();
      if (due.isEmpty()) {
        continue;
      }
      String mode = List.of("CASH", "UPI", "CHEQUE", "BANK").get(n % 4);
      payments.collect(
          new PaymentService.CollectInput(
              p.id(),
              due.stream().map(FeeService.Charge::id).toList(),
              due.stream().mapToLong(FeeService.Charge::balancePaise).sum(),
              mode,
              mode.equals("CASH") ? null : "SAMPLE-" + (4100 + n),
              today.minusDays(n % 5 == 0 ? 0 : (n * 3L) % 50),
              null,
              true,
              UUID.randomUUID()),
          true);
    }
    for (Pupil p : pupils) {
      if (p.name().equals("Tara Sharma")) {
        fees.requestConcession(
            new FeeService.ConcessionInput(
                p.id(), tuition, "SIBLING", 10, null, "Second child in the school (sample)"));
      }
    }
  }

  private void item(UUID plan, UUID head, String label, LocalDate due, long paise, boolean opt) {
    fees.addItem(plan, new FeeService.ItemInput(head, label, due, paise, opt));
  }

  private static UUID head(FeeService.Overview o, String name) {
    return o.heads().stream().filter(h -> h.name().equals(name)).findFirst().orElseThrow().id();
  }
}
