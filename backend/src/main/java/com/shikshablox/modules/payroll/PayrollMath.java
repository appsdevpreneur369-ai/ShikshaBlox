package com.shikshablox.modules.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;

/** Salary, statutory deduction and tax arithmetic with no database. All money is paise. */
final class PayrollMath {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private PayrollMath() {}

  /** One line of a salary structure: the amount for a full month. */
  record Component(
      String code,
      String name,
      boolean earning,
      boolean pfWage,
      boolean esiWage,
      boolean taxable,
      long amount) {}

  /** A bonus, arrear or recovery for one month only. */
  record OneOff(String label, boolean earning, long amount, boolean taxable) {}

  record PtSlab(Long upto, long amount, Long februaryAmount) {}

  record Rules(
      boolean pf,
      BigDecimal pfEmployeePct,
      BigDecimal pfEmployerPct,
      BigDecimal pfPensionPct,
      long pfCeiling,
      boolean limitToCeiling,
      boolean esi,
      BigDecimal esiEmployeePct,
      BigDecimal esiEmployerPct,
      long esiLimit,
      boolean pt,
      List<PtSlab> ptSlabs) {}

  /** What applies to one person this month. */
  record Person(
      boolean pf,
      boolean esi,
      boolean pt,
      long monthlyTds,
      Long tdsThisMonth,
      boolean esiCoveredEarlier) {}

  record Line(String code, String label, boolean earning, long amount, boolean oneOff) {}

  record Slip(
      List<Line> lines,
      long earnings,
      long deductions,
      long net,
      long taxable,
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

  /** To the nearest rupee, halves upwards. */
  static long roundRupee(BigDecimal paise) {
    return paise.divide(HUNDRED, 0, RoundingMode.HALF_UP).longValueExact() * 100;
  }

  /** Up to the next whole rupee (the ESI rule). */
  static long ceilRupee(BigDecimal paise) {
    return paise.divide(HUNDRED, 0, RoundingMode.CEILING).longValueExact() * 100;
  }

  private static BigDecimal percent(long paise, BigDecimal pct) {
    return BigDecimal.valueOf(paise).multiply(pct).divide(HUNDRED);
  }

  /** The number of days a month's salary is divided into. */
  static BigDecimal basisDays(String basis, int daysInMonth, int workingDays) {
    return BigDecimal.valueOf(
        switch (basis) {
          case "WORKING" -> workingDays;
          case "FIXED_30" -> 30;
          default -> daysInMonth;
        });
  }

  /**
   * Days not paid for: days outside employment plus loss of pay from the register, never more than
   * the month is divided into.
   */
  static BigDecimal unpaidDays(
      String basis,
      int daysInMonth,
      int employedDays,
      int workingDays,
      int employedWorkingDays,
      BigDecimal lossOfPay) {
    BigDecimal whole = basisDays(basis, daysInMonth, workingDays);
    if (employedDays <= 0) {
      return whole;
    }
    int outside =
        "WORKING".equals(basis) ? workingDays - employedWorkingDays : daysInMonth - employedDays;
    return BigDecimal.valueOf(outside).add(lossOfPay).max(BigDecimal.ZERO).min(whole);
  }

  /**
   * One payslip. Earnings are reduced for unpaid days and rounded to the rupee; fixed deductions
   * and TDS apply in full, but only when something was earned.
   */
  static Slip slip(
      List<Component> structure,
      List<OneOff> oneOffs,
      BigDecimal basisDays,
      BigDecimal unpaidDays,
      Month month,
      Rules rules,
      Person person) {
    BigDecimal paidDays = basisDays.subtract(unpaidDays).max(BigDecimal.ZERO);
    List<Line> lines = new ArrayList<>();
    long earnings = 0;
    long taxable = 0;
    long pfEarned = 0;
    long esiEarned = 0;
    long esiFull = 0;
    for (Component c : structure) {
      if (!c.earning()) {
        continue;
      }
      long earned =
          basisDays.signum() == 0 || paidDays.compareTo(basisDays) == 0
              ? c.amount()
              : roundRupee(
                  BigDecimal.valueOf(c.amount())
                      .multiply(paidDays)
                      .divide(basisDays, 4, RoundingMode.HALF_UP));
      if (c.esiWage()) {
        esiFull += c.amount();
        esiEarned += earned;
      }
      if (c.pfWage()) {
        pfEarned += earned;
      }
      if (c.taxable()) {
        taxable += earned;
      }
      earnings += earned;
      if (earned > 0) {
        lines.add(new Line(c.code(), c.name(), true, earned, false));
      }
    }
    for (OneOff o : oneOffs) {
      if (!o.earning()) {
        continue;
      }
      earnings += o.amount();
      if (o.taxable()) {
        taxable += o.amount();
      }
      lines.add(new Line(null, o.label(), true, o.amount(), true));
    }

    long deductions = 0;
    if (earnings > 0) {
      for (Component c : structure) {
        if (!c.earning()) {
          deductions += c.amount();
          lines.add(new Line(c.code(), c.name(), false, c.amount(), false));
        }
      }
    }
    for (OneOff o : oneOffs) {
      if (!o.earning()) {
        deductions += o.amount();
        lines.add(new Line(null, o.label(), false, o.amount(), true));
      }
    }

    long pfWage = 0;
    long pensionWage = 0;
    long pfEmployee = 0;
    long pfPension = 0;
    long pfEmployer = 0;
    if (rules.pf() && person.pf() && pfEarned > 0) {
      pfWage = rules.limitToCeiling() ? Math.min(pfEarned, rules.pfCeiling()) : pfEarned;
      pensionWage = Math.min(pfEarned, rules.pfCeiling());
      pfEmployee = roundRupee(percent(pfWage, rules.pfEmployeePct()));
      long employerTotal = roundRupee(percent(pfWage, rules.pfEmployerPct()));
      pfPension = Math.min(roundRupee(percent(pensionWage, rules.pfPensionPct())), employerTotal);
      pfEmployer = employerTotal - pfPension;
    }

    long esiWage = 0;
    long esiEmployee = 0;
    long esiEmployer = 0;
    // Once covered, a person stays covered until the contribution period ends.
    if (rules.esi()
        && person.esi()
        && esiEarned > 0
        && (esiFull <= rules.esiLimit() || person.esiCoveredEarlier())) {
      esiWage = esiEarned;
      esiEmployee = ceilRupee(percent(esiWage, rules.esiEmployeePct()));
      esiEmployer = ceilRupee(percent(esiWage, rules.esiEmployerPct()));
    }

    long pt = 0;
    if (rules.pt() && person.pt() && earnings > 0) {
      pt = professionalTax(rules.ptSlabs(), earnings, month);
    }

    long tds =
        person.tdsThisMonth() != null
            ? person.tdsThisMonth()
            : earnings > 0 ? person.monthlyTds() : 0;

    if (pfEmployee > 0) {
      lines.add(new Line("PF", "Provident fund", false, pfEmployee, false));
    }
    if (esiEmployee > 0) {
      lines.add(new Line("ESI", "ESI contribution", false, esiEmployee, false));
    }
    if (pt > 0) {
      lines.add(new Line("PT", "Professional tax", false, pt, false));
    }
    if (tds > 0) {
      lines.add(new Line("TDS", "Tax deducted at source (TDS)", false, tds, false));
    }
    deductions += pfEmployee + esiEmployee + pt + tds;

    return new Slip(
        lines,
        earnings,
        deductions,
        earnings - deductions,
        taxable,
        pfWage,
        pensionWage,
        pfEmployee,
        pfPension,
        pfEmployer,
        esiWage,
        esiEmployee,
        esiEmployer,
        pt,
        tds);
  }

  static long professionalTax(List<PtSlab> slabs, long monthlyEarnings, Month month) {
    for (PtSlab s : slabs) {
      if (s.upto() == null || monthlyEarnings <= s.upto()) {
        return month == Month.FEBRUARY && s.februaryAmount() != null
            ? s.februaryAmount()
            : s.amount();
      }
    }
    return 0;
  }

  // ------------------------------------------------------------------ income tax estimate

  record TaxSlab(Long upto, BigDecimal pct) {}

  record TaxRules(
      long standardDeduction,
      long rebateLimit,
      long rebateMax,
      BigDecimal cessPct,
      List<TaxSlab> slabs) {}

  record TaxEstimate(
      long annualIncome,
      long standardDeduction,
      long taxableIncome,
      long slabTax,
      long rebate,
      long cess,
      long annualTax,
      long monthlyTds) {}

  /**
   * A salaried person's tax for a year from slabs: standard deduction, the rebate up to its income
   * limit with marginal relief just above it, then cess. Surcharge, other income and other
   * deductions are not considered.
   */
  static TaxEstimate tax(long annualIncome, TaxRules rules) {
    long standard = Math.min(rules.standardDeduction(), annualIncome);
    long taxable = annualIncome - standard;
    BigDecimal sum = BigDecimal.ZERO;
    long floor = 0;
    for (TaxSlab s : rules.slabs()) {
      long top = s.upto() == null ? taxable : Math.min(s.upto(), taxable);
      if (top > floor) {
        sum = sum.add(percent(top - floor, s.pct()));
      }
      if (s.upto() == null || taxable <= s.upto()) {
        break;
      }
      floor = s.upto();
    }
    long slabTax = roundRupee(sum);
    long rebate =
        taxable <= rules.rebateLimit()
            ? Math.min(slabTax, rules.rebateMax())
            // Just above the limit, tax is never more than the income above it.
            : rules.rebateMax() > 0 ? Math.max(0, slabTax - (taxable - rules.rebateLimit())) : 0;
    long after = slabTax - rebate;
    long cess = roundRupee(percent(after, rules.cessPct()));
    long annual = after + cess;
    long monthly =
        roundRupee(
            BigDecimal.valueOf(annual).divide(BigDecimal.valueOf(12), 4, RoundingMode.HALF_UP));
    return new TaxEstimate(annualIncome, standard, taxable, slabTax, rebate, cess, annual, monthly);
  }

  // ------------------------------------------------------------------ amounts in words

  private static final String[] ONES = {
    "",
    "one",
    "two",
    "three",
    "four",
    "five",
    "six",
    "seven",
    "eight",
    "nine",
    "ten",
    "eleven",
    "twelve",
    "thirteen",
    "fourteen",
    "fifteen",
    "sixteen",
    "seventeen",
    "eighteen",
    "nineteen"
  };
  private static final String[] TENS = {
    "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"
  };

  /** Rupees in words with lakh and crore, as printed on a payslip. */
  static String words(long paise) {
    long value = Math.abs(paise);
    long rupees = value / 100;
    long rest = value % 100;
    StringBuilder out = new StringBuilder(paise < 0 ? "minus " : "");
    out.append("rupees ").append(rupees == 0 ? "zero" : number(rupees));
    if (rest > 0) {
      out.append(" and ").append(number(rest)).append(" paise");
    }
    out.append(" only");
    return Character.toUpperCase(out.charAt(0)) + out.substring(1);
  }

  private static String number(long n) {
    if (n < 20) {
      return ONES[(int) n];
    }
    if (n < 100) {
      return TENS[(int) (n / 10)] + (n % 10 == 0 ? "" : "-" + ONES[(int) (n % 10)]);
    }
    long unit = n >= 10_000_000 ? 10_000_000 : n >= 100_000 ? 100_000 : n >= 1000 ? 1000 : 100;
    String name =
        unit == 10_000_000
            ? "crore"
            : unit == 100_000 ? "lakh" : unit == 1000 ? "thousand" : "hundred";
    return number(n / unit) + " " + name + (n % unit == 0 ? "" : " " + number(n % unit));
  }

  // ------------------------------------------------------------------ accounts

  record Totals(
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

  record Entry(String account, long debit, long credit) {}

  /** The month's salary journal; debits always equal credits. */
  static List<Entry> journal(Totals t) {
    List<Entry> out = new ArrayList<>();
    out.add(new Entry("Salaries and wages", t.earnings(), 0));
    out.add(new Entry("Employer provident fund contribution", t.pfPension() + t.pfEmployer(), 0));
    out.add(new Entry("Employer ESI contribution", t.esiEmployer(), 0));
    out.add(
        new Entry("Provident fund payable", 0, t.pfEmployee() + t.pfPension() + t.pfEmployer()));
    out.add(new Entry("ESI payable", 0, t.esiEmployee() + t.esiEmployer()));
    out.add(new Entry("Professional tax payable", 0, t.professionalTax()));
    out.add(new Entry("TDS payable", 0, t.tds()));
    out.add(
        new Entry(
            "Other deductions recovered",
            0,
            t.deductions() - t.pfEmployee() - t.esiEmployee() - t.professionalTax() - t.tds()));
    out.add(new Entry("Net salary payable", 0, t.net()));
    return out.stream().filter(e -> e.debit() != 0 || e.credit() != 0).toList();
  }
}
