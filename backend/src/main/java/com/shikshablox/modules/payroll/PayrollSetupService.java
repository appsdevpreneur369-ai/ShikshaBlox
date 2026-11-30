package com.shikshablox.modules.payroll;

import static com.shikshablox.modules.payroll.PayrollSupport.money;
import static com.shikshablox.modules.payroll.PayrollSupport.opt;
import static com.shikshablox.modules.payroll.PayrollSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Statutory settings, pay components, salary structures and bank and tax identifiers. */
@Service
public class PayrollSetupService {

  private static final Set<String> BASES = Set.of("CALENDAR", "WORKING", "FIXED_30");
  private static final Pattern PAN = Pattern.compile("[A-Z]{5}[0-9]{4}[A-Z]");
  private static final Pattern TAN = Pattern.compile("[A-Z]{4}[0-9]{5}[A-Z]");
  private static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");
  private static final Pattern UAN = Pattern.compile("[0-9]{12}");
  private static final Pattern ESI_NO = Pattern.compile("[0-9]{10,17}");
  private static final Pattern ACCOUNT = Pattern.compile("[0-9]{6,24}");
  private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,12}");

  /** Percentages are plain numbers (12 means 12%); money is paise. */
  public record SettingsInput(
      String lopBasis,
      boolean pfEnabled,
      BigDecimal pfEmployeePct,
      BigDecimal pfEmployerPct,
      BigDecimal pfPensionPct,
      Long pfWageCeiling,
      boolean pfLimitToCeiling,
      boolean esiEnabled,
      BigDecimal esiEmployeePct,
      BigDecimal esiEmployerPct,
      Long esiWageLimit,
      boolean ptEnabled,
      List<PtSlabView> ptSlabs,
      Long standardDeduction,
      Long rebateLimit,
      Long rebateMax,
      BigDecimal cessPct,
      List<TaxSlabView> taxSlabs,
      String employerPan,
      String employerTan,
      String pfCode,
      String esiCode) {}

  public record PtSlabView(Long upto, Long amount, Long februaryAmount) {}

  public record TaxSlabView(Long upto, BigDecimal pct) {}

  public record SettingsView(SettingsInput values, String confirmedBy, Instant confirmedAt) {}

  public record Component(
      UUID id,
      String code,
      String name,
      String kind,
      boolean pfWage,
      boolean esiWage,
      boolean taxable,
      boolean active) {}

  public record ComponentInput(
      String code,
      String name,
      String kind,
      Boolean pfWage,
      Boolean esiWage,
      Boolean taxable,
      Boolean active) {}

  public record Overview(
      SettingsView settings, List<Component> components, List<String> features) {}

  public record SalaryRow(
      UUID staffId,
      String employeeCode,
      String name,
      String designation,
      String department,
      LocalDate effectiveFrom,
      long gross,
      long fixedDeductions,
      long monthlyTds,
      boolean bankComplete) {}

  public record Amount(UUID componentId, String name, String kind, long amount) {}

  public record Structure(
      UUID id,
      String effectiveFrom,
      long monthlyTds,
      boolean pf,
      boolean esi,
      boolean pt,
      String note,
      List<Amount> lines) {}

  /** The account number is shown only in part. */
  public record Profile(
      String pan,
      String uan,
      String esiNumber,
      String bankName,
      String ifsc,
      String accountEnding) {}

  public record StaffPay(
      UUID staffId,
      String employeeCode,
      String name,
      String designation,
      Profile profile,
      List<Structure> structures) {}

  public record AmountInput(UUID componentId, Long amount) {}

  public record SalaryInput(
      String effectiveFrom,
      List<AmountInput> lines,
      Long monthlyTds,
      Boolean pf,
      Boolean esi,
      Boolean pt,
      String note) {}

  /** A null account number keeps the saved one; an empty one removes it. */
  public record ProfileInput(
      String pan,
      String uan,
      String esiNumber,
      String bankName,
      String ifsc,
      String accountNumber) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final PayrollSupport support;

  PayrollSetupService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, PayrollSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  public Overview overview() {
    support.requireModule();
    tx.executeWithoutResult(t -> support.ensureSetup());
    PayrollSupport.Settings s = support.settings();
    List<String> features =
        java.util.stream.Stream.of(
                "salary_structures",
                "payroll_runs",
                "payslips",
                "statutory_deductions",
                "tax_statement",
                "bank_advice",
                "payroll_journal")
            .filter(support::has)
            .toList();
    return new Overview(view(s), components(), features);
  }

  private static SettingsView view(PayrollSupport.Settings s) {
    PayrollMath.Rules r = s.rules();
    PayrollMath.TaxRules t = s.tax();
    return new SettingsView(
        new SettingsInput(
            s.lopBasis(),
            r.pf(),
            r.pfEmployeePct(),
            r.pfEmployerPct(),
            r.pfPensionPct(),
            r.pfCeiling(),
            r.limitToCeiling(),
            r.esi(),
            r.esiEmployeePct(),
            r.esiEmployerPct(),
            r.esiLimit(),
            r.pt(),
            r.ptSlabs().stream()
                .map(p -> new PtSlabView(p.upto(), p.amount(), p.februaryAmount()))
                .toList(),
            t.standardDeduction(),
            t.rebateLimit(),
            t.rebateMax(),
            t.cessPct(),
            t.slabs().stream().map(x -> new TaxSlabView(x.upto(), x.pct())).toList(),
            s.employerPan(),
            s.employerTan(),
            s.pfCode(),
            s.esiCode()),
        s.confirmedBy(),
        s.confirmedAt());
  }

  private static BigDecimal pct(BigDecimal v, int max, String label) {
    if (v == null || v.signum() < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0) {
      throw ApiException.badRequest(
          "invalid_value", label + " must be between 0 and " + max + " per cent.");
    }
    return v.setScale(2, java.math.RoundingMode.HALF_UP);
  }

  /** Bands must rise and the last one must have no upper limit. */
  private static void ordered(List<Long> limits, String label) {
    long previous = -1;
    for (int i = 0; i < limits.size(); i++) {
      Long upto = limits.get(i);
      boolean last = i == limits.size() - 1;
      if (last ? upto != null : upto == null || upto <= previous) {
        throw ApiException.badRequest(
            "invalid_slabs",
            label + ": each limit must be higher than the one before, and the last band has none.");
      }
      if (upto != null) {
        previous = upto;
      }
    }
  }

  private static String matching(String v, Pattern pattern, String label) {
    if (v == null || v.isBlank()) {
      return null;
    }
    String t = v.replace(" ", "").toUpperCase(Locale.ROOT);
    if (!pattern.matcher(t).matches()) {
      throw ApiException.badRequest("invalid_value", "Check the " + label + ".");
    }
    return t;
  }

  /** Saves the rates. Any save needs the school to confirm them again. */
  public Overview saveSettings(SettingsInput in) {
    support.require("statutory_deductions");
    String basis = req(in.lopBasis(), 10, "Salary basis").toUpperCase(Locale.ROOT);
    if (!BASES.contains(basis)) {
      throw ApiException.badRequest("invalid_value", "Choose how a month is divided.");
    }
    List<PtSlabView> pt = in.ptSlabs() == null ? List.of() : in.ptSlabs();
    if (pt.size() > 12 || (in.ptEnabled() && pt.isEmpty())) {
      throw ApiException.badRequest(
          "invalid_slabs", "Add the professional tax bands for your state (up to 12).");
    }
    ordered(pt.stream().map(PtSlabView::upto).toList(), "Professional tax");
    List<PayrollMath.PtSlab> ptSlabs =
        pt.stream()
            .map(p ->
                new PayrollMath.PtSlab(
                    p.upto(),
                    money(p.amount(), "professional tax"),
                    p.februaryAmount() == null
                        ? null
                        : money(p.februaryAmount(), "February professional tax")))
            .toList();
    List<TaxSlabView> bands = in.taxSlabs() == null ? List.of() : in.taxSlabs();
    if (bands.isEmpty() || bands.size() > 12) {
      throw ApiException.badRequest("invalid_slabs", "Add the income tax bands (up to 12).");
    }
    ordered(bands.stream().map(TaxSlabView::upto).toList(), "Income tax");
    List<PayrollMath.TaxSlab> taxSlabs =
        bands.stream()
            .map(b -> new PayrollMath.TaxSlab(b.upto(), pct(b.pct(), 60, "An income tax rate")))
            .toList();
    BigDecimal pfEmployer = pct(in.pfEmployerPct(), 30, "Employer provident fund");
    BigDecimal pension = pct(in.pfPensionPct(), 30, "Pension share");
    if (pension.compareTo(pfEmployer) > 0) {
      throw ApiException.badRequest(
          "invalid_value", "The pension share cannot be more than the employer contribution.");
    }
    Long ceiling = money(in.pfWageCeiling(), "the provident fund wage ceiling");
    Long esiLimit = money(in.esiWageLimit(), "the ESI wage limit");
    if (ceiling == 0 || esiLimit == 0) {
      throw ApiException.badRequest("invalid_amount", "Wage limits must be above zero.");
    }
    String pan = matching(in.employerPan(), PAN, "school's PAN");
    String tan = matching(in.employerTan(), TAN, "school's TAN");
    tx.executeWithoutResult(t -> {
      support.ensureSetup();
      jdbc.sql(
              "update payroll_settings set lop_basis = ?, pf_enabled = ?, pf_employee_pct = ?, pf_employer_pct = ?, pf_pension_pct = ?,"
                  + " pf_wage_ceiling = ?, pf_limit_to_ceiling = ?, esi_enabled = ?, esi_employee_pct = ?, esi_employer_pct = ?, esi_wage_limit = ?,"
                  + " pt_enabled = ?, pt_slabs = ?::jsonb, tax_standard_deduction = ?, tax_rebate_limit = ?, tax_rebate_max = ?, tax_cess_pct = ?,"
                  + " tax_slabs = ?::jsonb, employer_pan = ?, employer_tan = ?, pf_code = ?, esi_code = ?,"
                  + " confirmed_by = null, confirmed_at = null, updated_at = now()")
          .params(
              basis,
              in.pfEnabled(),
              pct(in.pfEmployeePct(), 30, "Employee provident fund"),
              pfEmployer,
              pension,
              ceiling,
              in.pfLimitToCeiling(),
              in.esiEnabled(),
              pct(in.esiEmployeePct(), 10, "Employee ESI"),
              pct(in.esiEmployerPct(), 10, "Employer ESI"),
              esiLimit,
              in.ptEnabled(),
              support.write(ptSlabs),
              money(in.standardDeduction(), "the standard deduction"),
              money(in.rebateLimit(), "the rebate income limit"),
              money(in.rebateMax(), "the largest rebate"),
              pct(in.cessPct(), 20, "Cess"),
              support.write(taxSlabs),
              pan,
              tan,
              opt(in.pfCode(), 30, "Provident fund code"),
              opt(in.esiCode(), 30, "ESI code"))
          .update();
      audit.record("payroll.settings_saved", "payroll_settings", "settings", null, null);
    });
    return overview();
  }

  /** The person who may approve payroll states that the rates have been checked. */
  public Overview confirmSettings() {
    support.require("statutory_deductions");
    tx.executeWithoutResult(t -> {
      support.ensureSetup();
      jdbc.sql("update payroll_settings set confirmed_by = ?, confirmed_at = now()")
          .param(TenantContext.userId().orElse(null))
          .update();
      audit.record("payroll.settings_confirmed", "payroll_settings", "settings", null, null);
    });
    return overview();
  }

  List<Component> components() {
    return jdbc.sql("select * from pay_component order by sort_order, name")
        .query((rs, i) ->
            new Component(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("kind"),
                rs.getBoolean("pf_wage"),
                rs.getBoolean("esi_wage"),
                rs.getBoolean("taxable"),
                rs.getBoolean("active")))
        .list();
  }

  /** Adds or changes a pay component. Its code and whether it adds or deducts never change. */
  public Overview saveComponent(UUID id, ComponentInput in) {
    support.require("salary_structures");
    String name = req(in.name(), 60, "Name");
    boolean pf = Boolean.TRUE.equals(in.pfWage());
    boolean esi = Boolean.TRUE.equals(in.esiWage());
    boolean taxable = !Boolean.FALSE.equals(in.taxable());
    boolean active = !Boolean.FALSE.equals(in.active());
    tx.executeWithoutResult(t -> {
      support.ensureSetup();
      if (id == null) {
        String code = req(in.code(), 12, "Code").toUpperCase(Locale.ROOT);
        String kind = req(in.kind(), 10, "Kind").toUpperCase(Locale.ROOT);
        if (!CODE.matcher(code).matches()
            || Set.of("PF", "ESI", "PT", "TDS").contains(code)
            || !Set.of("EARNING", "DEDUCTION").contains(kind)) {
          throw ApiException.badRequest(
              "invalid_value", "Use a short code of letters and digits (not PF, ESI, PT or TDS).");
        }
        boolean earning = kind.equals("EARNING");
        try {
          jdbc.sql(
                  "insert into pay_component (organization_id, code, name, kind, pf_wage, esi_wage, taxable, active, sort_order)"
                      + " values (?, ?, ?, ?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 10 from pay_component))")
              .params(
                  TenantContext.requireOrganizationId(),
                  code,
                  name,
                  kind,
                  earning && pf,
                  earning && esi,
                  taxable,
                  active)
              .update();
        } catch (DuplicateKeyException e) {
          throw ApiException.conflict("duplicate", "That code is already used.");
        }
      } else {
        int n =
            jdbc.sql(
                    "update pay_component set name = ?, pf_wage = ? and kind = 'EARNING', esi_wage = ? and kind = 'EARNING', taxable = ?, active = ? where id = ?")
                .params(name, pf, esi, taxable, active, id)
                .update();
        if (n == 0) {
          throw ApiException.notFound("Pay component");
        }
      }
      audit.record("payroll.component_saved", "pay_component", name, null, null);
    });
    return overview();
  }

  // ------------------------------------------------------------------ salaries

  /** Current staff with the structure that applies this month, or the next one to start. */
  public List<SalaryRow> salaries() {
    support.require("salary_structures");
    LocalDate month = PayrollSupport.today().withDayOfMonth(1);
    return jdbc.sql(
            "select s.id, s.employee_code, s.name, s.designation, s.department, x.effective_from,"
                + " coalesce((select sum(l.amount) from staff_salary_line l join pay_component c on c.id = l.component_id where l.salary_id = x.id and c.kind = 'EARNING'), 0),"
                + " coalesce((select sum(l.amount) from staff_salary_line l join pay_component c on c.id = l.component_id where l.salary_id = x.id and c.kind = 'DEDUCTION'), 0),"
                + " coalesce(x.monthly_tds, 0), p.account_number is not null and p.ifsc is not null"
                + " from staff s left join lateral (select * from staff_salary y where y.staff_id = s.id"
                + " order by (y.effective_from <= ?) desc, case when y.effective_from <= ? then y.effective_from end desc, y.effective_from limit 1) x on true"
                + " left join staff_pay_profile p on p.staff_id = s.id where s.status = 'ACTIVE' order by s.name")
        .params(month, month)
        .query((rs, i) ->
            new SalaryRow(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getObject(6, LocalDate.class),
                rs.getLong(7),
                rs.getLong(8),
                rs.getLong(9),
                rs.getBoolean(10)))
        .list();
  }

  public StaffPay staffPay(UUID staffId) {
    support.require("salary_structures");
    record Who(String code, String name, String designation) {}
    Who who =
        jdbc.sql("select employee_code, name, designation from staff where id = ?")
            .param(staffId)
            .query((rs, i) -> new Who(rs.getString(1), rs.getString(2), rs.getString(3)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Staff member"));
    Profile profile =
        jdbc.sql("select * from staff_pay_profile where staff_id = ?")
            .param(staffId)
            .query((rs, i) ->
                new Profile(
                    rs.getString("pan"),
                    rs.getString("uan"),
                    rs.getString("esi_number"),
                    rs.getString("bank_name"),
                    rs.getString("ifsc"),
                    ending(rs.getString("account_number"))))
            .optional()
            .orElse(new Profile(null, null, null, null, null, null));
    Map<UUID, List<Amount>> lines = new LinkedHashMap<>();
    jdbc.sql(
            "select l.salary_id, c.id, c.name, c.kind, l.amount from staff_salary_line l join pay_component c on c.id = l.component_id"
                + " join staff_salary x on x.id = l.salary_id where x.staff_id = ? order by c.sort_order, c.name")
        .param(staffId)
        .query((rs, i) -> {
          lines
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
              .add(
                  new Amount(
                      rs.getObject(2, UUID.class),
                      rs.getString(3),
                      rs.getString(4),
                      rs.getLong(5)));
          return null;
        })
        .list();
    List<Structure> structures =
        jdbc.sql("select * from staff_salary where staff_id = ? order by effective_from desc")
            .param(staffId)
            .query((rs, i) -> {
              UUID id = rs.getObject("id", UUID.class);
              return new Structure(
                  id,
                  YearMonth.from(rs.getObject("effective_from", LocalDate.class)).toString(),
                  rs.getLong("monthly_tds"),
                  rs.getBoolean("pf"),
                  rs.getBoolean("esi"),
                  rs.getBoolean("pt"),
                  rs.getString("note"),
                  lines.getOrDefault(id, List.of()));
            })
            .list();
    return new StaffPay(staffId, who.code(), who.name(), who.designation(), profile, structures);
  }

  static String ending(String account) {
    return account == null ? null : account.substring(Math.max(0, account.length() - 4));
  }

  /** Saves the structure that starts in a month, replacing one already saved for that month. */
  public StaffPay saveSalary(UUID staffId, SalaryInput in) {
    support.require("salary_structures");
    LocalDate from = PayrollSupport.month(in.effectiveFrom()).atDay(1);
    if (from.isBefore(LocalDate.of(2000, 1, 1))
        || from.isAfter(PayrollSupport.today().plusYears(1))) {
      throw ApiException.badRequest("invalid_month", "Choose a month within a year from now.");
    }
    List<AmountInput> lines =
        in.lines() == null
            ? List.of()
            : in.lines().stream().filter(l -> l.amount() != null && l.amount() != 0).toList();
    long tds = in.monthlyTds() == null ? 0 : money(in.monthlyTds(), "monthly TDS");
    String note = opt(in.note(), 200, "Note");
    tx.executeWithoutResult(t -> {
      staffPay(staffId);
      Map<UUID, Component> known = new LinkedHashMap<>();
      components().forEach(c -> known.put(c.id(), c));
      Set<UUID> seen = new HashSet<>();
      boolean earns = false;
      for (AmountInput l : lines) {
        Component c = known.get(l.componentId());
        if (c == null || !seen.add(l.componentId())) {
          throw ApiException.badRequest("invalid_value", "Check the pay components.");
        }
        money(l.amount(), c.name());
        earns |= c.kind().equals("EARNING");
      }
      if (!earns) {
        throw ApiException.badRequest(
            "missing_field", "Enter at least one earning, such as basic pay.");
      }
      UUID id =
          jdbc.sql(
                  "insert into staff_salary (organization_id, staff_id, effective_from, monthly_tds, pf, esi, pt, note, created_by)"
                      + " values (?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (staff_id, effective_from) do update set monthly_tds = excluded.monthly_tds,"
                      + " pf = excluded.pf, esi = excluded.esi, pt = excluded.pt, note = excluded.note, created_by = excluded.created_by, created_at = now() returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  staffId,
                  from,
                  tds,
                  Boolean.TRUE.equals(in.pf()),
                  Boolean.TRUE.equals(in.esi()),
                  Boolean.TRUE.equals(in.pt()),
                  note,
                  TenantContext.userId().orElse(null))
              .query(UUID.class)
              .single();
      jdbc.sql("delete from staff_salary_line where salary_id = ?").param(id).update();
      for (AmountInput l : lines) {
        jdbc.sql(
                "insert into staff_salary_line (organization_id, salary_id, component_id, amount) values (?, ?, ?, ?)")
            .params(TenantContext.requireOrganizationId(), id, l.componentId(), l.amount())
            .update();
      }
      audit.record(
          "payroll.salary_saved",
          "staff",
          staffId.toString(),
          null,
          Map.of("from", from.toString()));
    });
    return staffPay(staffId);
  }

  public StaffPay deleteSalary(UUID salaryId) {
    support.require("salary_structures");
    UUID staff =
        jdbc.sql("delete from staff_salary where id = ? returning staff_id")
            .param(salaryId)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Salary structure"));
    audit.record("payroll.salary_deleted", "staff", staff.toString(), null, null);
    return staffPay(staff);
  }

  public StaffPay saveProfile(UUID staffId, ProfileInput in) {
    support.require("salary_structures");
    String pan = matching(in.pan(), PAN, "PAN (like ABCDE1234F)");
    String uan = matching(in.uan(), UAN, "UAN (12 digits)");
    String esi = matching(in.esiNumber(), ESI_NO, "ESI number");
    String ifsc = matching(in.ifsc(), IFSC, "IFSC (like ABCD0123456)");
    String bank = opt(in.bankName(), 80, "Bank name");
    boolean keep = in.accountNumber() == null;
    String account = matching(in.accountNumber(), ACCOUNT, "account number (digits only)");
    tx.executeWithoutResult(t -> {
      staffPay(staffId);
      jdbc.sql(
              "insert into staff_pay_profile (organization_id, staff_id, pan, uan, esi_number, bank_name, ifsc, account_number, bank_changed_at)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, now()) on conflict (staff_id) do update set pan = excluded.pan, uan = excluded.uan,"
                  + " esi_number = excluded.esi_number, bank_name = excluded.bank_name, ifsc = excluded.ifsc,"
                  + " account_number = case when ? then staff_pay_profile.account_number else excluded.account_number end, "
                  + " bank_changed_at = case when staff_pay_profile.ifsc is distinct from excluded.ifsc"
                  + " or (not ? and staff_pay_profile.account_number is distinct from excluded.account_number) then now() else staff_pay_profile.bank_changed_at end,"
                  + " updated_at = now()")
          .params(
              TenantContext.requireOrganizationId(),
              staffId,
              pan,
              uan,
              esi,
              bank,
              ifsc,
              account,
              keep,
              keep)
          .update();
      // The audit trail notes that bank details changed, never what they are.
      audit.record(
          "payroll.profile_saved",
          "staff",
          staffId.toString(),
          null,
          Map.of("accountChanged", !keep));
    });
    return staffPay(staffId);
  }

  /** A TDS estimate for a monthly salary that stays the same all year. */
  public PayrollMath.TaxEstimate estimate(Long monthlyTaxable) {
    support.require("statutory_deductions");
    long monthly = money(monthlyTaxable, "monthly taxable pay");
    return PayrollMath.tax(monthly * 12, support.settings().tax());
  }
}
