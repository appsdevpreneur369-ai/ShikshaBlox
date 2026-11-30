package com.shikshablox.modules.payroll;

import static com.shikshablox.modules.payroll.PayrollSupport.cell;
import static com.shikshablox.modules.payroll.PayrollSupport.rupees;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Spreadsheets for the bank, the statutory returns and the accounts, and each person's salary and
 * tax for a financial year.
 */
@Service
public class PayrollReportService {

  public record File(String name, String content) {}

  public record JournalLine(String account, long debit, long credit) {}

  public record YearMonthRow(
      String month,
      long earnings,
      long taxable,
      long pf,
      long professionalTax,
      long tds,
      long net) {}

  public record YearRow(
      UUID staffId,
      String employeeCode,
      String name,
      String pan,
      int months,
      long earnings,
      long taxable,
      long pf,
      long professionalTax,
      long tds,
      long net) {}

  public record Statement(
      String school,
      String employerPan,
      String employerTan,
      String financialYear,
      String employeeCode,
      String name,
      String pan,
      List<YearMonthRow> months,
      YearRow total,
      PayrollMath.TaxEstimate estimate) {}

  private record Row(
      String code,
      String name,
      String pan,
      String uan,
      String esiNumber,
      String bank,
      String ifsc,
      String account,
      BigDecimal basisDays,
      BigDecimal unpaidDays,
      long earnings,
      long deductions,
      long net,
      long pfWage,
      long pensionWage,
      long pfEmployee,
      long pfPension,
      long pfEmployer,
      long esiWage,
      long esiEmployee,
      long esiEmployer,
      long professionalTax,
      long tds) {}

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final PayrollSupport support;
  private final PayrollRunService runs;

  PayrollReportService(
      JdbcClient jdbc, AuditService audit, PayrollSupport support, PayrollRunService runs) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.support = support;
    this.runs = runs;
  }

  private record Month(YearMonth month, String status) {}

  private Month run(UUID runId) {
    return jdbc.sql("select month, status from payroll_run where id = ?")
        .param(runId)
        .query(
            (rs, i) -> new Month(YearMonth.from(rs.getObject(1, LocalDate.class)), rs.getString(2)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Pay run"));
  }

  private List<Row> rows(UUID runId) {
    return jdbc.sql(
            "select p.*, f.pan, f.uan, f.esi_number, f.bank_name, f.ifsc, f.account_number from payslip p"
                + " left join staff_pay_profile f on f.staff_id = p.staff_id where p.run_id = ? order by p.staff_name")
        .param(runId)
        .query((rs, i) ->
            new Row(
                rs.getString("employee_code"),
                rs.getString("staff_name"),
                rs.getString("pan"),
                rs.getString("uan"),
                rs.getString("esi_number"),
                rs.getString("bank_name"),
                rs.getString("ifsc"),
                rs.getString("account_number"),
                rs.getBigDecimal("basis_days"),
                rs.getBigDecimal("unpaid_days"),
                rs.getLong("earnings"),
                rs.getLong("deductions"),
                rs.getLong("net"),
                rs.getLong("pf_wage"),
                rs.getLong("pension_wage"),
                rs.getLong("pf_employee"),
                rs.getLong("pf_pension"),
                rs.getLong("pf_employer"),
                rs.getLong("esi_wage"),
                rs.getLong("esi_employee"),
                rs.getLong("esi_employer"),
                rs.getLong("professional_tax"),
                rs.getLong("tds")))
        .list();
  }

  private static String line(String... cells) {
    return String.join(",", cells) + "\n";
  }

  private static String days(BigDecimal d) {
    return d.stripTrailingZeros().toPlainString();
  }

  /**
   * One of the month's spreadsheets: register, bank, pf, esi or journal. All but the register need
   * an approved month, so that nothing is paid or filed from a draft.
   */
  public File export(UUID runId, String kind) {
    String feature =
        switch (kind) {
          case "register" -> "payroll_runs";
          case "bank" -> "bank_advice";
          case "pf", "esi" -> "statutory_deductions";
          case "journal" -> "payroll_journal";
          default -> throw ApiException.notFound("Report");
        };
    support.require(feature);
    Month m = run(runId);
    if (!kind.equals("register") && m.status().equals("DRAFT")) {
      throw ApiException.conflict("not_approved", "Approve the month first.");
    }
    List<Row> rows = rows(runId);
    StringBuilder out = new StringBuilder();
    switch (kind) {
      case "register" -> {
        out.append(
            "Employee code,Name,Days in month,Unpaid days,Earnings,Provident fund,ESI,Professional tax,TDS,Other deductions,Net pay,Employer provident fund,Employer ESI\n");
        for (Row r : rows) {
          long other =
              r.deductions() - r.pfEmployee() - r.esiEmployee() - r.professionalTax() - r.tds();
          out.append(
              line(
                  cell(r.code()),
                  cell(r.name()),
                  days(r.basisDays()),
                  days(r.unpaidDays()),
                  rupees(r.earnings()),
                  rupees(r.pfEmployee()),
                  rupees(r.esiEmployee()),
                  rupees(r.professionalTax()),
                  rupees(r.tds()),
                  rupees(other),
                  rupees(r.net()),
                  rupees(r.pfPension() + r.pfEmployer()),
                  rupees(r.esiEmployer())));
        }
      }
      case "bank" -> {
        out.append("Employee code,Name,Bank,IFSC,Account number,Amount\n");
        for (Row r : rows) {
          if (r.net() > 0) {
            out.append(
                line(
                    cell(r.code()),
                    cell(r.name()),
                    cell(r.bank()),
                    cell(r.ifsc()),
                    // Quoted as text so that a spreadsheet keeps every digit.
                    r.account() == null ? "" : "=\"" + r.account() + "\"",
                    rupees(r.net())));
          }
        }
      }
      case "pf" -> {
        out.append(
            "UAN,Name,Gross wages,EPF wages,EPS wages,Employee contribution,Pension contribution,Employer EPF contribution,Non-contribution days\n");
        for (Row r : rows) {
          if (r.pfEmployee() > 0) {
            out.append(
                line(
                    cell(r.uan()),
                    cell(r.name()),
                    rupees(r.earnings()),
                    rupees(r.pfWage()),
                    rupees(r.pensionWage()),
                    rupees(r.pfEmployee()),
                    rupees(r.pfPension()),
                    rupees(r.pfEmployer()),
                    days(r.unpaidDays())));
          }
        }
      }
      case "esi" -> {
        out.append(
            "ESI number,Name,Days paid,ESI wages,Employee contribution,Employer contribution\n");
        for (Row r : rows) {
          if (r.esiWage() > 0) {
            out.append(
                line(
                    cell(r.esiNumber()),
                    cell(r.name()),
                    days(r.basisDays().subtract(r.unpaidDays())),
                    rupees(r.esiWage()),
                    rupees(r.esiEmployee()),
                    rupees(r.esiEmployer())));
          }
        }
      }
      default -> {
        out.append("Month,Account,Debit,Credit\n");
        for (JournalLine j : journal(runId)) {
          out.append(
              line(m.month().toString(), cell(j.account()), rupees(j.debit()), rupees(j.credit())));
        }
      }
    }
    audit.record(
        "payroll.exported", "payroll_run", runId.toString(), null, java.util.Map.of("kind", kind));
    return new File(
        (kind.equals("register") ? "salary-register" : kind) + "-" + m.month() + ".csv",
        out.toString());
  }

  public List<JournalLine> journal(UUID runId) {
    support.require("payroll_journal");
    run(runId);
    PayrollRunService.Sums s = runs.sums(runId);
    return PayrollMath.journal(
            new PayrollMath.Totals(
                s.earnings(),
                s.deductions(),
                s.net(),
                s.pfEmployee(),
                s.pfPension(),
                s.pfEmployer(),
                s.esiEmployee(),
                s.esiEmployer(),
                s.professionalTax(),
                s.tds()))
        .stream()
        .map(e -> new JournalLine(e.account(), e.debit(), e.credit()))
        .toList();
  }

  // ------------------------------------------------------------------ financial year

  /** "2026-27" and its first day. */
  private static LocalDate yearStart(String year) {
    if (year != null && year.matches("20[0-9]{2}-[0-9]{2}")) {
      int start = Integer.parseInt(year.substring(0, 4));
      if (Integer.parseInt(year.substring(5)) == (start + 1) % 100) {
        return LocalDate.of(start, 4, 1);
      }
    }
    throw ApiException.badRequest("invalid_year", "Choose a financial year.");
  }

  private static final String YEAR_SQL =
      "select p.staff_id, max(s.employee_code), max(s.name), max(f.pan), count(*), sum(p.earnings), sum(p.taxable), sum(p.pf_employee),"
          + " sum(p.professional_tax), sum(p.tds), sum(p.net) from payslip p join payroll_run r on r.id = p.run_id"
          + " join staff s on s.id = p.staff_id left join staff_pay_profile f on f.staff_id = p.staff_id"
          + " where r.status <> 'DRAFT' and r.month >= ? and r.month < ?";

  private static YearRow yearRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
    return new YearRow(
        rs.getObject(1, UUID.class),
        rs.getString(2),
        rs.getString(3),
        rs.getString(4),
        rs.getInt(5),
        rs.getLong(6),
        rs.getLong(7),
        rs.getLong(8),
        rs.getLong(9),
        rs.getLong(10),
        rs.getLong(11));
  }

  /** Salary and tax of everyone for a financial year, from approved months only. */
  public List<YearRow> year(String financialYear) {
    support.require("tax_statement");
    LocalDate from = yearStart(financialYear);
    return jdbc.sql(YEAR_SQL + " group by p.staff_id order by 3")
        .params(from, from.plusYears(1))
        .query(PayrollReportService::yearRow)
        .list();
  }

  public File yearCsv(String financialYear) {
    StringBuilder out =
        new StringBuilder(
            "Financial year,Employee code,Name,PAN,Months,Gross salary,Taxable salary,Provident fund,Professional tax,TDS,Net paid\n");
    for (YearRow r : year(financialYear)) {
      out.append(
          line(
              financialYear,
              cell(r.employeeCode()),
              cell(r.name()),
              cell(r.pan()),
              Integer.toString(r.months()),
              rupees(r.earnings()),
              rupees(r.taxable()),
              rupees(r.pf()),
              rupees(r.professionalTax()),
              rupees(r.tds()),
              rupees(r.net())));
    }
    audit.record("payroll.exported", "payroll_year", financialYear, null, null);
    return new File("salary-and-tax-" + financialYear + ".csv", out.toString());
  }

  /** One person's year: the data an annual salary and tax certificate is prepared from. */
  public Statement statement(UUID staffId, String financialYear) {
    support.require("tax_statement");
    LocalDate from = yearStart(financialYear);
    YearRow total =
        jdbc.sql(YEAR_SQL + " and p.staff_id = ? group by p.staff_id")
            .params(from, from.plusYears(1), staffId)
            .query(PayrollReportService::yearRow)
            .optional()
            .orElseThrow(() ->
                new ApiException(
                    org.springframework.http.HttpStatus.NOT_FOUND,
                    "no_salary",
                    "No approved salary for that financial year."));
    List<YearMonthRow> months = new ArrayList<>();
    jdbc.sql(
            "select r.month, p.earnings, p.taxable, p.pf_employee, p.professional_tax, p.tds, p.net from payslip p"
                + " join payroll_run r on r.id = p.run_id where p.staff_id = ? and r.status <> 'DRAFT' and r.month >= ? and r.month < ? order by r.month")
        .params(staffId, from, from.plusYears(1))
        .query((rs, i) -> {
          months.add(
              new YearMonthRow(
                  YearMonth.from(rs.getObject(1, LocalDate.class)).toString(),
                  rs.getLong(2),
                  rs.getLong(3),
                  rs.getLong(4),
                  rs.getLong(5),
                  rs.getLong(6),
                  rs.getLong(7)));
          return null;
        })
        .list();
    PayrollSupport.Settings s = support.settings();
    return new Statement(
        support.schoolName(),
        s.employerPan(),
        s.employerTan(),
        financialYear,
        total.employeeCode(),
        total.name(),
        total.pan(),
        months,
        total,
        // Tax on the taxable salary recorded so far, with the rates in the settings today.
        PayrollMath.tax(total.taxable(), s.tax()));
  }

  public Statement myStatement(String financialYear) {
    return statement(runs.myStaffId(), financialYear);
  }
}
