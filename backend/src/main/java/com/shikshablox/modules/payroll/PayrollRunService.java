package com.shikshablox.modules.payroll;

import static com.shikshablox.modules.payroll.PayrollSupport.money;
import static com.shikshablox.modules.payroll.PayrollSupport.opt;
import static com.shikshablox.modules.payroll.PayrollSupport.req;

import com.fasterxml.jackson.core.type.TypeReference;
import com.shikshablox.modules.staffhr.StaffAttendanceService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Monthly pay runs: calculation, one-off changes, approval, payment record and payslips. */
@Service
public class PayrollRunService {

  public record RunRow(
      UUID id,
      String month,
      String status,
      int people,
      long earnings,
      long net,
      LocalDate paidOn) {}

  public record SlipRow(
      UUID id,
      UUID staffId,
      String employeeCode,
      String name,
      BigDecimal basisDays,
      BigDecimal unpaidDays,
      long earnings,
      long deductions,
      long net,
      List<String> warnings) {}

  public record Adjustment(
      UUID id,
      UUID staffId,
      String staffName,
      String kind,
      String label,
      long amount,
      BigDecimal days,
      boolean taxable) {}

  public record Sums(
      int people,
      long earnings,
      long deductions,
      long net,
      long pfEmployee,
      long pfPension,
      long pfEmployer,
      long esiEmployee,
      long esiEmployer,
      long professionalTax,
      long tds) {}

  public record Run(
      UUID id,
      String month,
      String status,
      String lopBasis,
      List<String> notices,
      String calculatedBy,
      Instant calculatedAt,
      String approvedBy,
      Instant approvedAt,
      LocalDate paidOn,
      String paymentRef,
      boolean ratesConfirmed,
      Sums totals,
      List<SlipRow> slips,
      List<Adjustment> adjustments) {}

  public record AdjustmentInput(
      UUID staffId, String kind, String label, Long amount, BigDecimal days, Boolean taxable) {}

  public record Payslip(
      UUID id,
      String school,
      String month,
      String status,
      LocalDate paidOn,
      String employeeCode,
      String name,
      String designation,
      String pan,
      String uan,
      String esiNumber,
      String bankName,
      String accountEnding,
      BigDecimal basisDays,
      BigDecimal unpaidDays,
      List<PayrollMath.Line> lines,
      long earnings,
      long deductions,
      long net,
      String netInWords,
      long employerPf,
      long employerEsi) {}

  public record MyPayslip(UUID id, String month, String status, long net, LocalDate paidOn) {}

  /** One person's freshly calculated month. */
  private record Computed(
      UUID staffId,
      String code,
      String name,
      String designation,
      BigDecimal basis,
      BigDecimal unpaid,
      int unmarked,
      PayrollMath.Slip slip,
      List<String> warnings) {}

  private record Result(String lopBasis, List<Computed> slips, List<String> notices) {}

  private record Head(UUID id, YearMonth month, String status) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final PayrollSupport support;
  private final StaffAttendanceService attendance;

  PayrollRunService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      PayrollSupport support,
      StaffAttendanceService attendance) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.attendance = attendance;
  }

  public List<RunRow> list() {
    support.require("payroll_runs");
    return jdbc.sql(
            "select r.id, r.month, r.status, count(p.id), coalesce(sum(p.earnings), 0), coalesce(sum(p.net), 0), r.paid_on"
                + " from payroll_run r left join payslip p on p.run_id = r.id group by r.id order by r.month desc")
        .query((rs, i) ->
            new RunRow(
                rs.getObject(1, UUID.class),
                YearMonth.from(rs.getObject(2, LocalDate.class)).toString(),
                rs.getString(3),
                rs.getInt(4),
                rs.getLong(5),
                rs.getLong(6),
                rs.getObject(7, LocalDate.class)))
        .list();
  }

  /** Starts the pay run for a month and calculates it. */
  public Run create(String month) {
    support.require("payroll_runs");
    YearMonth ym = PayrollSupport.month(month);
    if (ym.isAfter(YearMonth.from(PayrollSupport.today()))) {
      throw ApiException.badRequest("invalid_month", "That month has not started.");
    }
    UUID id =
        tx.execute(t -> {
          support.ensureSetup();
          UUID run;
          try {
            run =
                jdbc.sql(
                        "insert into payroll_run (organization_id, month, lop_basis) values (?, ?, ?) returning id")
                    .params(
                        TenantContext.requireOrganizationId(),
                        ym.atDay(1),
                        support.settings().lopBasis())
                    .query(UUID.class)
                    .single();
          } catch (DuplicateKeyException e) {
            throw ApiException.conflict("duplicate", "There is already a pay run for that month.");
          }
          store(run, ym);
          audit.record(
              "payroll.run_created", "payroll_run", run.toString(), null, Map.of("month", month));
          return run;
        });
    return get(id);
  }

  public Run calculate(UUID runId) {
    support.require("payroll_runs");
    tx.executeWithoutResult(t -> {
      Head h = draft(runId);
      store(h.id(), h.month());
      audit.record("payroll.run_calculated", "payroll_run", runId.toString(), null, null);
    });
    return get(runId);
  }

  private Head lock(UUID runId) {
    return jdbc.sql("select id, month, status from payroll_run where id = ? for update")
        .param(runId)
        .query((rs, i) ->
            new Head(
                rs.getObject(1, UUID.class),
                YearMonth.from(rs.getObject(2, LocalDate.class)),
                rs.getString(3)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Pay run"));
  }

  private Head draft(UUID runId) {
    Head h = lock(runId);
    if (!h.status().equals("DRAFT")) {
      throw ApiException.conflict(
          "not_draft", "This month is already approved. Reopen it to make changes.");
    }
    return h;
  }

  private void store(UUID runId, YearMonth month) {
    Result r = compute(runId, month);
    jdbc.sql("delete from payslip where run_id = ?").param(runId).update();
    for (Computed c : r.slips()) {
      PayrollMath.Slip s = c.slip();
      jdbc.sql(
              "insert into payslip (organization_id, run_id, staff_id, employee_code, staff_name, designation, basis_days, unpaid_days, unmarked_days,"
                  + " earnings, deductions, net, taxable, pf_wage, pension_wage, pf_employee, pf_pension, pf_employer, esi_wage, esi_employee, esi_employer,"
                  + " professional_tax, tds, lines, warnings) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)")
          .params(
              TenantContext.requireOrganizationId(),
              runId,
              c.staffId(),
              c.code(),
              c.name(),
              c.designation(),
              c.basis(),
              c.unpaid(),
              c.unmarked(),
              s.earnings(),
              s.deductions(),
              s.net(),
              s.taxable(),
              s.pfWage(),
              s.pensionWage(),
              s.pfEmployee(),
              s.pfPension(),
              s.pfEmployer(),
              s.esiWage(),
              s.esiEmployee(),
              s.esiEmployer(),
              s.professionalTax(),
              s.tds(),
              support.write(s.lines()),
              support.write(c.warnings()))
          .update();
    }
    jdbc.sql(
            "update payroll_run set lop_basis = ?, notices = ?::jsonb, calculated_by = ?, calculated_at = now() where id = ?")
        .params(
            r.lopBasis(), support.write(r.notices()), TenantContext.userId().orElse(null), runId)
        .update();
  }

  private record Salary(
      long monthlyTds,
      boolean pf,
      boolean esi,
      boolean pt,
      List<PayrollMath.Component> components) {}

  private record Ids(boolean bank, boolean uan, boolean esi) {}

  private Map<UUID, Salary> salaries(LocalDate month) {
    Map<UUID, List<PayrollMath.Component>> lines = new HashMap<>();
    jdbc.sql(
            "select x.staff_id, c.code, c.name, c.kind, c.pf_wage, c.esi_wage, c.taxable, l.amount from"
                + " (select distinct on (staff_id) id, staff_id from staff_salary where effective_from <= ? order by staff_id, effective_from desc) x"
                + " join staff_salary_line l on l.salary_id = x.id join pay_component c on c.id = l.component_id order by c.sort_order, c.name")
        .param(month)
        .query((rs, i) -> {
          lines
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
              .add(
                  new PayrollMath.Component(
                      rs.getString(2),
                      rs.getString(3),
                      rs.getString(4).equals("EARNING"),
                      rs.getBoolean(5),
                      rs.getBoolean(6),
                      rs.getBoolean(7),
                      rs.getLong(8)));
          return null;
        })
        .list();
    Map<UUID, Salary> out = new HashMap<>();
    jdbc.sql(
            "select distinct on (staff_id) staff_id, monthly_tds, pf, esi, pt from staff_salary where effective_from <= ?"
                + " order by staff_id, effective_from desc")
        .param(month)
        .query((rs, i) -> {
          UUID staff = rs.getObject(1, UUID.class);
          out.put(
              staff,
              new Salary(
                  rs.getLong(2),
                  rs.getBoolean(3),
                  rs.getBoolean(4),
                  rs.getBoolean(5),
                  lines.getOrDefault(staff, List.of())));
          return null;
        })
        .list();
    return out;
  }

  private Result compute(UUID runId, YearMonth month) {
    PayrollSupport.Settings settings = support.settings();
    LocalDate first = month.atDay(1);
    Map<UUID, Salary> salaries = salaries(first);
    Map<UUID, List<Adjustment>> changes = new HashMap<>();
    adjustments(runId)
        .forEach(a -> changes.computeIfAbsent(a.staffId(), k -> new ArrayList<>()).add(a));
    // ESI contribution periods run April to September and October to March.
    LocalDate period =
        month.getMonthValue() >= 4 && month.getMonthValue() <= 9
            ? LocalDate.of(month.getYear(), 4, 1)
            : LocalDate.of(
                month.getMonthValue() >= 10 ? month.getYear() : month.getYear() - 1, 10, 1);
    Set<UUID> covered =
        new HashSet<>(
            jdbc.sql(
                    "select p.staff_id from payslip p join payroll_run r on r.id = p.run_id"
                        + " where r.status <> 'DRAFT' and r.month >= ? and r.month < ? and p.esi_wage > 0")
                .params(period, first)
                .query(UUID.class)
                .list());
    Map<UUID, Ids> ids = new HashMap<>();
    jdbc.sql(
            "select staff_id, account_number is not null and ifsc is not null, uan is not null, esi_number is not null from staff_pay_profile")
        .query((rs, i) -> {
          ids.put(
              rs.getObject(1, UUID.class),
              new Ids(rs.getBoolean(2), rs.getBoolean(3), rs.getBoolean(4)));
          return null;
        })
        .list();

    List<Computed> slips = new ArrayList<>();
    List<String> noSalary = new ArrayList<>();
    List<String> leftOut = new ArrayList<>();
    Set<String> switchedOff = new java.util.TreeSet<>();
    for (StaffAttendanceService.PayrollDays d : attendance.payrollDays(month)) {
      List<Adjustment> mine = changes.getOrDefault(d.staffId(), List.of());
      if (mine.stream().anyMatch(a -> a.kind().equals("EXCLUDE"))) {
        leftOut.add(d.name());
        continue;
      }
      Salary salary = salaries.get(d.staffId());
      if (salary == null) {
        noSalary.add(d.name());
        continue;
      }
      BigDecimal lossOfPay =
          mine.stream()
              .filter(a -> a.kind().equals("UNPAID_DAYS"))
              .map(Adjustment::days)
              .findFirst()
              .orElse(d.lossOfPay());
      BigDecimal basis =
          PayrollMath.basisDays(settings.lopBasis(), month.lengthOfMonth(), d.workingDays());
      BigDecimal unpaid =
          PayrollMath.unpaidDays(
              settings.lopBasis(),
              month.lengthOfMonth(),
              d.employedDays(),
              d.workingDays(),
              d.employedWorkingDays(),
              lossOfPay);
      Long tds =
          mine.stream()
              .filter(a -> a.kind().equals("TDS"))
              .map(Adjustment::amount)
              .findFirst()
              .orElse(null);
      PayrollMath.Slip slip =
          PayrollMath.slip(
              salary.components(),
              mine.stream()
                  .filter(a -> a.kind().equals("EARNING") || a.kind().equals("DEDUCTION"))
                  .map(a ->
                      new PayrollMath.OneOff(
                          a.label(), a.kind().equals("EARNING"), a.amount(), a.taxable()))
                  .toList(),
              basis,
              unpaid,
              Month.of(month.getMonthValue()),
              settings.rules(),
              new PayrollMath.Person(
                  salary.pf(),
                  salary.esi(),
                  salary.pt(),
                  salary.monthlyTds(),
                  tds,
                  covered.contains(d.staffId())));
      if (salary.pf() && !settings.rules().pf()) {
        switchedOff.add("provident fund");
      }
      if (salary.esi() && !settings.rules().esi()) {
        switchedOff.add("ESI");
      }
      if (salary.pt() && !settings.rules().pt()) {
        switchedOff.add("professional tax");
      }
      Ids have = ids.getOrDefault(d.staffId(), new Ids(false, false, false));
      List<String> warnings = new ArrayList<>();
      if (slip.net() < 0) {
        warnings.add("Deductions are more than earnings");
      }
      if (slip.earnings() == 0) {
        warnings.add("Nothing was earned this month");
      }
      if (d.unmarked() > 0 && mine.stream().noneMatch(a -> a.kind().equals("UNPAID_DAYS"))) {
        warnings.add(d.unmarked() + " working day(s) have no attendance mark; they are paid");
      }
      if (!have.bank()) {
        warnings.add("Bank details are missing");
      }
      if (slip.pfEmployee() > 0 && !have.uan()) {
        warnings.add("UAN is missing");
      }
      if (slip.esiWage() > 0 && !have.esi()) {
        warnings.add("ESI number is missing");
      }
      slips.add(
          new Computed(
              d.staffId(),
              d.employeeCode(),
              d.name(),
              d.designation(),
              basis,
              unpaid,
              d.unmarked(),
              slip,
              warnings));
    }
    List<String> notices = new ArrayList<>();
    if (!PayrollSupport.today().isAfter(month.atEndOfMonth().minusDays(1))) {
      notices.add("The month is not over: attendance counts up to today.");
    }
    if (!noSalary.isEmpty()) {
      notices.add("No salary structure, so not included: " + String.join(", ", noSalary) + ".");
    }
    if (!leftOut.isEmpty()) {
      notices.add("Left out of this run: " + String.join(", ", leftOut) + ".");
    }
    if (!switchedOff.isEmpty()) {
      notices.add(
          "Switched off in the statutory settings although salaries use it: "
              + String.join(", ", switchedOff)
              + ".");
    }
    return new Result(settings.lopBasis(), slips, notices);
  }

  private List<Adjustment> adjustments(UUID runId) {
    return jdbc.sql(
            "select a.*, s.name staff_name from payroll_adjustment a join staff s on s.id = a.staff_id where a.run_id = ? order by s.name, a.created_at")
        .param(runId)
        .query((rs, i) ->
            new Adjustment(
                rs.getObject("id", UUID.class),
                rs.getObject("staff_id", UUID.class),
                rs.getString("staff_name"),
                rs.getString("kind"),
                rs.getString("label"),
                rs.getLong("amount"),
                rs.getBigDecimal("days"),
                rs.getBoolean("taxable")))
        .list();
  }

  /** Adds a one-off change and recalculates the month. */
  public Run adjust(UUID runId, AdjustmentInput in) {
    support.require("payroll_runs");
    String kind = req(in.kind(), 12, "Type").toUpperCase(Locale.ROOT);
    long amount = 0;
    BigDecimal days = null;
    String label;
    switch (kind) {
      case "EARNING", "DEDUCTION" -> {
        label = req(in.label(), 80, "Description");
        amount = money(in.amount(), "the amount");
        if (amount == 0) {
          throw ApiException.badRequest("invalid_amount", "Enter an amount above zero.");
        }
      }
      case "TDS" -> {
        label = "TDS for this month";
        amount = money(in.amount(), "TDS");
      }
      case "UNPAID_DAYS" -> {
        label = "Loss of pay days";
        days = in.days();
        if (days == null
            || days.signum() < 0
            || days.compareTo(BigDecimal.valueOf(31)) > 0
            || days.remainder(new BigDecimal("0.5")).signum() != 0) {
          throw ApiException.badRequest("invalid_value", "Enter days in halves, from 0 to 31.");
        }
      }
      case "EXCLUDE" ->
          label = Objects.requireNonNullElse(opt(in.label(), 80, "Reason"), "Left out");
      default -> throw ApiException.badRequest("invalid_value", "Choose a valid type of change.");
    }
    long a = amount;
    BigDecimal d = days;
    tx.executeWithoutResult(t -> {
      Head h = draft(runId);
      boolean employed =
          attendance.payrollDays(h.month()).stream()
              .anyMatch(p -> p.staffId().equals(in.staffId()));
      if (!employed) {
        throw ApiException.badRequest("not_employed", "Choose someone employed during that month.");
      }
      if (Set.of("UNPAID_DAYS", "TDS", "EXCLUDE").contains(kind)) {
        jdbc.sql("delete from payroll_adjustment where run_id = ? and staff_id = ? and kind = ?")
            .params(runId, in.staffId(), kind)
            .update();
      }
      jdbc.sql(
              "insert into payroll_adjustment (organization_id, run_id, staff_id, kind, label, amount, days, taxable, created_by)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              runId,
              in.staffId(),
              kind,
              label,
              a,
              d,
              !Boolean.FALSE.equals(in.taxable()),
              TenantContext.userId().orElse(null))
          .update();
      store(runId, h.month());
      Map<String, Object> what = new LinkedHashMap<>();
      what.put("staff", in.staffId());
      what.put("kind", kind);
      what.put("amount", a);
      audit.record("payroll.adjusted", "payroll_run", runId.toString(), null, what);
    });
    return get(runId);
  }

  public Run removeAdjustment(UUID adjustmentId) {
    support.require("payroll_runs");
    UUID runId =
        jdbc.sql("select run_id from payroll_adjustment where id = ?")
            .param(adjustmentId)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Change"));
    tx.executeWithoutResult(t -> {
      Head h = draft(runId);
      jdbc.sql("delete from payroll_adjustment where id = ?").param(adjustmentId).update();
      store(runId, h.month());
      audit.record("payroll.adjustment_removed", "payroll_run", runId.toString(), null, null);
    });
    return get(runId);
  }

  private static String signature(
      long earnings,
      long deductions,
      long pfPension,
      long pfEmployer,
      long esiEmployer,
      BigDecimal unpaid) {
    return earnings
        + "/"
        + deductions
        + "/"
        + pfPension
        + "/"
        + pfEmployer
        + "/"
        + esiEmployer
        + "/"
        + unpaid.stripTrailingZeros().toPlainString();
  }

  /** Approves a draft, provided nothing has changed since it was calculated. */
  public Run approve(UUID runId) {
    support.require("payroll_runs");
    tx.executeWithoutResult(t -> {
      Head h = draft(runId);
      if (support.settings().confirmedAt() == null) {
        throw ApiException.conflict(
            "rates_not_confirmed", "Check and confirm the statutory settings before approving.");
      }
      Map<UUID, String> stored = new HashMap<>();
      long[] negative = {0};
      jdbc.sql("select * from payslip where run_id = ?")
          .param(runId)
          .query((rs, i) -> {
            if (rs.getLong("net") < 0) {
              negative[0]++;
            }
            stored.put(
                rs.getObject("staff_id", UUID.class),
                signature(
                    rs.getLong("earnings"),
                    rs.getLong("deductions"),
                    rs.getLong("pf_pension"),
                    rs.getLong("pf_employer"),
                    rs.getLong("esi_employer"),
                    rs.getBigDecimal("unpaid_days")));
            return null;
          })
          .list();
      if (stored.isEmpty()) {
        throw ApiException.conflict("empty_run", "There is nobody to pay in this run.");
      }
      Map<UUID, String> fresh = new HashMap<>();
      compute(runId, h.month())
          .slips()
          .forEach(c ->
              fresh.put(
                  c.staffId(),
                  signature(
                      c.slip().earnings(),
                      c.slip().deductions(),
                      c.slip().pfPension(),
                      c.slip().pfEmployer(),
                      c.slip().esiEmployer(),
                      c.unpaid())));
      if (!fresh.equals(stored)) {
        throw ApiException.conflict(
            "figures_changed",
            "Salaries, attendance or settings have changed since this was calculated. Recalculate and check it again.");
      }
      if (negative[0] > 0) {
        throw ApiException.conflict(
            "negative_pay", "Someone's deductions are more than their earnings. Fix that first.");
      }
      jdbc.sql(
              "update payroll_run set status = 'APPROVED', approved_by = ?, approved_at = now() where id = ?")
          .params(TenantContext.userId().orElse(null), runId)
          .update();
      audit.record("payroll.run_approved", "payroll_run", runId.toString(), null, null);
    });
    return get(runId);
  }

  public Run reopen(UUID runId, String reason) {
    support.require("payroll_runs");
    String why = req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      if (!lock(runId).status().equals("APPROVED")) {
        throw ApiException.conflict(
            "not_approved", "Only an approved month that is not marked paid can be reopened.");
      }
      jdbc.sql(
              "update payroll_run set status = 'DRAFT', approved_by = null, approved_at = null where id = ?")
          .param(runId)
          .update();
      audit.record(
          "payroll.run_reopened", "payroll_run", runId.toString(), null, Map.of("reason", why));
    });
    return get(runId);
  }

  /** Records that the salaries were transferred. No money moves through ShikshaBlox. */
  public Run markPaid(UUID runId, LocalDate paidOn, String reference) {
    support.require("payroll_runs");
    String ref = opt(reference, 80, "Reference");
    tx.executeWithoutResult(t -> {
      Head h = lock(runId);
      if (!h.status().equals("APPROVED")) {
        throw ApiException.conflict("not_approved", "Approve the month before marking it paid.");
      }
      if (paidOn == null
          || paidOn.isBefore(h.month().atDay(1))
          || paidOn.isAfter(PayrollSupport.today())) {
        throw ApiException.badRequest(
            "invalid_date",
            "Enter the date of payment, not before the month and not in the future.");
      }
      jdbc.sql("update payroll_run set status = 'PAID', paid_on = ?, payment_ref = ? where id = ?")
          .params(paidOn, ref, runId)
          .update();
      audit.record(
          "payroll.run_paid",
          "payroll_run",
          runId.toString(),
          null,
          Map.of("paidOn", paidOn.toString()));
    });
    return get(runId);
  }

  public Run undoPaid(UUID runId, String reason) {
    support.require("payroll_runs");
    String why = req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      if (!lock(runId).status().equals("PAID")) {
        throw ApiException.conflict("not_paid", "This month is not marked paid.");
      }
      jdbc.sql(
              "update payroll_run set status = 'APPROVED', paid_on = null, payment_ref = null where id = ?")
          .param(runId)
          .update();
      audit.record(
          "payroll.run_payment_undone",
          "payroll_run",
          runId.toString(),
          null,
          Map.of("reason", why));
    });
    return get(runId);
  }

  /** Deletes a draft run, with its one-off changes. */
  public void delete(UUID runId) {
    support.require("payroll_runs");
    tx.executeWithoutResult(t -> {
      Head h = draft(runId);
      jdbc.sql("delete from payroll_run where id = ?").param(runId).update();
      audit.record(
          "payroll.run_deleted",
          "payroll_run",
          runId.toString(),
          null,
          Map.of("month", h.month().toString()));
    });
  }

  Sums sums(UUID runId) {
    return jdbc.sql(
            "select count(*), coalesce(sum(earnings), 0), coalesce(sum(deductions), 0), coalesce(sum(net), 0),"
                + " coalesce(sum(pf_employee), 0), coalesce(sum(pf_pension), 0), coalesce(sum(pf_employer), 0),"
                + " coalesce(sum(esi_employee), 0), coalesce(sum(esi_employer), 0), coalesce(sum(professional_tax), 0),"
                + " coalesce(sum(tds), 0) from payslip where run_id = ?")
        .param(runId)
        .query((rs, i) ->
            new Sums(
                rs.getInt(1),
                rs.getLong(2),
                rs.getLong(3),
                rs.getLong(4),
                rs.getLong(5),
                rs.getLong(6),
                rs.getLong(7),
                rs.getLong(8),
                rs.getLong(9),
                rs.getLong(10),
                rs.getLong(11)))
        .single();
  }

  private List<String> strings(ResultSet rs, String column) throws SQLException {
    return support.read(rs.getString(column), new TypeReference<List<String>>() {});
  }

  public Run get(UUID runId) {
    support.require("payroll_runs");
    List<SlipRow> slips =
        jdbc.sql("select * from payslip where run_id = ? order by staff_name")
            .param(runId)
            .query((rs, i) ->
                new SlipRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("staff_id", UUID.class),
                    rs.getString("employee_code"),
                    rs.getString("staff_name"),
                    rs.getBigDecimal("basis_days"),
                    rs.getBigDecimal("unpaid_days"),
                    rs.getLong("earnings"),
                    rs.getLong("deductions"),
                    rs.getLong("net"),
                    strings(rs, "warnings")))
            .list();
    Sums totals = sums(runId);
    List<Adjustment> changes = adjustments(runId);
    boolean confirmed = support.settings().confirmedAt() != null;
    // Bank details changed after the approver saw the month deserve a second look before paying.
    List<String> moved =
        jdbc.sql(
                "select p.staff_name from payslip p join payroll_run r on r.id = p.run_id join staff_pay_profile f on f.staff_id = p.staff_id"
                    + " where r.id = ? and r.status = 'APPROVED' and f.bank_changed_at > r.approved_at order by p.staff_name")
            .param(runId)
            .query(String.class)
            .list();
    return jdbc.sql(
            "select r.*, c.display_name calculator, a.display_name approver from payroll_run r"
                + " left join app_user c on c.id = r.calculated_by left join app_user a on a.id = r.approved_by where r.id = ?")
        .param(runId)
        .query((rs, i) ->
            new Run(
                runId,
                YearMonth.from(rs.getObject("month", LocalDate.class)).toString(),
                rs.getString("status"),
                rs.getString("lop_basis"),
                withBankWarning(strings(rs, "notices"), moved),
                rs.getString("calculator"),
                rs.getTimestamp("calculated_at").toInstant(),
                rs.getString("approver"),
                rs.getTimestamp("approved_at") == null
                    ? null
                    : rs.getTimestamp("approved_at").toInstant(),
                rs.getObject("paid_on", LocalDate.class),
                rs.getString("payment_ref"),
                confirmed,
                totals,
                slips,
                changes))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Pay run"));
  }

  private static List<String> withBankWarning(List<String> notices, List<String> moved) {
    if (moved.isEmpty()) {
      return notices;
    }
    List<String> out = new ArrayList<>(notices);
    out.add(
        0,
        "Bank details changed after approval for "
            + String.join(", ", moved)
            + ". Confirm them before paying.");
    return out;
  }

  // ------------------------------------------------------------------ payslips

  public Payslip payslip(UUID payslipId) {
    support.require("payslips");
    return read(payslipId, null);
  }

  private Payslip read(UUID payslipId, UUID onlyStaff) {
    String school = support.schoolName();
    return jdbc.sql(
            "select p.*, r.month, r.status run_status, r.paid_on, f.pan, f.uan, f.esi_number, f.bank_name, f.account_number from payslip p"
                + " join payroll_run r on r.id = p.run_id left join staff_pay_profile f on f.staff_id = p.staff_id where p.id = ?")
        .param(payslipId)
        .query((rs, i) -> {
          // Someone asking for their own payslip sees it only once the month is approved.
          if (onlyStaff != null
              && (!onlyStaff.equals(rs.getObject("staff_id", UUID.class))
                  || rs.getString("run_status").equals("DRAFT"))) {
            throw ApiException.notFound("Payslip");
          }
          return new Payslip(
              payslipId,
              school,
              YearMonth.from(rs.getObject("month", LocalDate.class)).toString(),
              rs.getString("run_status"),
              rs.getObject("paid_on", LocalDate.class),
              rs.getString("employee_code"),
              rs.getString("staff_name"),
              rs.getString("designation"),
              rs.getString("pan"),
              rs.getString("uan"),
              rs.getString("esi_number"),
              rs.getString("bank_name"),
              PayrollSetupService.ending(rs.getString("account_number")),
              rs.getBigDecimal("basis_days"),
              rs.getBigDecimal("unpaid_days"),
              support.read(rs.getString("lines"), new TypeReference<List<PayrollMath.Line>>() {}),
              rs.getLong("earnings"),
              rs.getLong("deductions"),
              rs.getLong("net"),
              PayrollMath.words(rs.getLong("net")),
              rs.getLong("pf_pension") + rs.getLong("pf_employer"),
              rs.getLong("esi_employer"));
        })
        .optional()
        .orElseThrow(() -> ApiException.notFound("Payslip"));
  }

  /** The signed-in person's staff record, if they have one. */
  UUID myStaffId() {
    UUID user = TenantContext.userId().orElseThrow(ApiException::forbidden);
    return jdbc.sql("select id from staff where user_id = ?")
        .param(user)
        .query(UUID.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Staff record"));
  }

  public List<MyPayslip> myPayslips() {
    support.require("payslips");
    return jdbc.sql(
            "select p.id, r.month, r.status, p.net, r.paid_on from payslip p join payroll_run r on r.id = p.run_id"
                + " where p.staff_id = ? and r.status <> 'DRAFT' order by r.month desc limit 36")
        .param(myStaffId())
        .query((rs, i) ->
            new MyPayslip(
                rs.getObject(1, UUID.class),
                YearMonth.from(rs.getObject(2, LocalDate.class)).toString(),
                rs.getString(3),
                rs.getLong(4),
                rs.getObject(5, LocalDate.class)))
        .list();
  }

  public Payslip myPayslip(UUID payslipId) {
    support.require("payslips");
    return read(payslipId, myStaffId());
  }
}
