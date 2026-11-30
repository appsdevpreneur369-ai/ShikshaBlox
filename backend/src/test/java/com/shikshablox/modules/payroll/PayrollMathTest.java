package com.shikshablox.modules.payroll;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Month;
import java.util.List;
import org.junit.jupiter.api.Test;

class PayrollMathTest {

  /** Rupees as paise. */
  private static long rs(long rupees) {
    return rupees * 100;
  }

  private static BigDecimal d(String v) {
    return new BigDecimal(v);
  }

  private static final PayrollMath.Rules RULES =
      new PayrollMath.Rules(
          true,
          d("12"),
          d("12"),
          d("8.33"),
          rs(15_000),
          true,
          true,
          d("0.75"),
          d("3.25"),
          rs(21_000),
          true,
          List.of(
              new PayrollMath.PtSlab(rs(15_000), 0, null),
              new PayrollMath.PtSlab(rs(20_000), rs(150), null),
              new PayrollMath.PtSlab(null, rs(200), rs(300))));

  private static final PayrollMath.Person ALL =
      new PayrollMath.Person(true, true, true, 0, null, false);

  private static PayrollMath.Component earning(String code, long rupees, boolean pf) {
    return new PayrollMath.Component(code, code, true, pf, true, true, rs(rupees));
  }

  private static PayrollMath.Slip full(
      List<PayrollMath.Component> structure, PayrollMath.Person who, Month month) {
    return PayrollMath.slip(structure, List.of(), d("30"), BigDecimal.ZERO, month, RULES, who);
  }

  @Test
  void monthIsDividedAsTheSchoolChooses() {
    assertThat(PayrollMath.basisDays("CALENDAR", 31, 26)).isEqualByComparingTo("31");
    assertThat(PayrollMath.basisDays("WORKING", 31, 26)).isEqualByComparingTo("26");
    assertThat(PayrollMath.basisDays("FIXED_30", 31, 26)).isEqualByComparingTo("30");
    // Joined on the 11th of a 31 day month, one day of loss of pay.
    assertThat(PayrollMath.unpaidDays("CALENDAR", 31, 21, 26, 18, d("1")))
        .isEqualByComparingTo("11");
    assertThat(PayrollMath.unpaidDays("WORKING", 31, 21, 26, 18, d("1"))).isEqualByComparingTo("9");
    // Joining on 2 February still costs exactly one day on a 30 day basis.
    assertThat(PayrollMath.unpaidDays("FIXED_30", 28, 27, 24, 23, BigDecimal.ZERO))
        .isEqualByComparingTo("1");
    assertThat(PayrollMath.unpaidDays("FIXED_30", 31, 0, 26, 0, BigDecimal.ZERO))
        .isEqualByComparingTo("30");
    assertThat(PayrollMath.unpaidDays("WORKING", 30, 30, 26, 26, d("40")))
        .isEqualByComparingTo("26");
  }

  @Test
  void providentFundIsCappedAndSplitWithThePension() {
    PayrollMath.Slip s =
        full(
            List.of(earning("BASIC", 30_000, true), earning("HRA", 12_000, false)),
            ALL,
            Month.NOVEMBER);
    assertThat(s.earnings()).isEqualTo(rs(42_000));
    assertThat(s.pfWage()).isEqualTo(rs(15_000));
    assertThat(s.pfEmployee()).isEqualTo(rs(1_800));
    assertThat(s.pfPension()).isEqualTo(rs(1_250));
    assertThat(s.pfEmployer()).isEqualTo(rs(550));
    // Above the ESI limit.
    assertThat(s.esiWage()).isZero();
    assertThat(s.professionalTax()).isEqualTo(rs(200));
    assertThat(s.net()).isEqualTo(rs(42_000 - 1_800 - 200));
  }

  @Test
  void esiRoundsUpAndStaysUntilThePeriodEnds() {
    PayrollMath.Slip s = full(List.of(earning("BASIC", 14_010, true)), ALL, Month.NOVEMBER);
    assertThat(s.esiEmployee()).isEqualTo(rs(106)); // 105.075 rounded up
    assertThat(s.esiEmployer()).isEqualTo(rs(456)); // 455.325 rounded up
    assertThat(s.professionalTax()).isZero();
    var above = List.of(earning("BASIC", 25_000, true));
    assertThat(full(above, ALL, Month.NOVEMBER).esiWage()).isZero();
    var covered = new PayrollMath.Person(true, true, true, 0, null, true);
    assertThat(full(above, covered, Month.NOVEMBER).esiWage()).isEqualTo(rs(25_000));
  }

  @Test
  void unpaidDaysReduceEarningsButNotFixedDeductions() {
    var structure =
        List.of(
            earning("BASIC", 18_000, true),
            new PayrollMath.Component("WELF", "Welfare", false, false, false, false, rs(200)));
    PayrollMath.Slip s =
        PayrollMath.slip(
            structure,
            List.of(
                new PayrollMath.OneOff("Festival bonus", true, rs(5_000), true),
                new PayrollMath.OneOff("Advance recovery", false, rs(1_000), false)),
            d("30"),
            d("3"),
            Month.FEBRUARY,
            RULES,
            new PayrollMath.Person(true, true, true, rs(500), null, false));
    assertThat(s.earnings()).isEqualTo(rs(16_200 + 5_000));
    assertThat(s.taxable()).isEqualTo(rs(21_200));
    // Provident fund and ESI follow the salary earned, not the bonus.
    assertThat(s.pfEmployee()).isEqualTo(rs(1_800));
    assertThat(s.esiEmployee()).isEqualTo(rs(122)); // 121.50 rounded up
    assertThat(s.professionalTax()).isEqualTo(rs(300)); // the February band
    assertThat(s.tds()).isEqualTo(rs(500));
    assertThat(s.deductions()).isEqualTo(rs(200 + 1_000 + 1_800 + 122 + 300 + 500));
    assertThat(s.net()).isEqualTo(s.earnings() - s.deductions());
    assertThat(
            s.lines().stream().filter(PayrollMath.Line::earning).mapToLong(x -> x.amount()).sum())
        .isEqualTo(s.earnings());
    assertThat(s.lines().stream().filter(x -> !x.earning()).mapToLong(x -> x.amount()).sum())
        .isEqualTo(s.deductions());
  }

  @Test
  void nothingEarnedMeansNothingDeductedAndTdsCanBeOverridden() {
    var structure =
        List.of(
            earning("BASIC", 18_000, true),
            new PayrollMath.Component("WELF", "Welfare", false, false, false, false, rs(200)));
    var who = new PayrollMath.Person(true, true, true, rs(500), null, false);
    PayrollMath.Slip none =
        PayrollMath.slip(structure, List.of(), d("30"), d("30"), Month.MAY, RULES, who);
    assertThat(none.earnings()).isZero();
    assertThat(none.deductions()).isZero();
    var override = new PayrollMath.Person(false, false, false, rs(500), rs(900), false);
    PayrollMath.Slip s = full(structure, override, Month.MAY);
    assertThat(s.tds()).isEqualTo(rs(900));
    assertThat(s.net()).isEqualTo(rs(18_000 - 200 - 900));
  }

  private static final PayrollMath.TaxRules TAX =
      new PayrollMath.TaxRules(
          rs(75_000), rs(1_200_000), rs(60_000), d("4"), PayrollSupport.DEFAULT_TAX_SLABS);

  @Test
  void incomeTaxEstimateWithRebateAndMarginalRelief() {
    assertThat(PayrollMath.tax(rs(1_275_000), TAX).annualTax()).isZero();
    PayrollMath.TaxEstimate justAbove = PayrollMath.tax(rs(1_285_000), TAX);
    assertThat(justAbove.slabTax()).isEqualTo(rs(61_500));
    // Tax is limited to the 10,000 above the rebate limit, plus cess.
    assertThat(justAbove.annualTax()).isEqualTo(rs(10_400));
    PayrollMath.TaxEstimate high = PayrollMath.tax(rs(1_575_000), TAX);
    assertThat(high.taxableIncome()).isEqualTo(rs(1_500_000));
    assertThat(high.rebate()).isZero();
    assertThat(high.annualTax()).isEqualTo(rs(109_200));
    assertThat(high.monthlyTds()).isEqualTo(rs(9_100));
    assertThat(PayrollMath.tax(rs(3_075_000), TAX).slabTax()).isEqualTo(rs(480_000));
    assertThat(PayrollMath.tax(0, TAX).annualTax()).isZero();
  }

  @Test
  void journalBalances() {
    var t =
        new PayrollMath.Totals(
            rs(100_000),
            rs(9_000),
            rs(91_000),
            rs(5_000),
            rs(3_500),
            rs(1_500),
            rs(300),
            rs(1_300),
            rs(400),
            rs(2_300));
    var entries = PayrollMath.journal(t);
    long debit = entries.stream().mapToLong(PayrollMath.Entry::debit).sum();
    long credit = entries.stream().mapToLong(PayrollMath.Entry::credit).sum();
    assertThat(debit).isEqualTo(credit).isEqualTo(rs(100_000 + 5_000 + 1_300));
    assertThat(entries)
        .anySatisfy(e -> {
          assertThat(e.account()).isEqualTo("Other deductions recovered");
          assertThat(e.credit()).isEqualTo(rs(1_000));
        });
  }

  @Test
  void amountsInWords() {
    assertThat(PayrollMath.words(0)).isEqualTo("Rupees zero only");
    assertThat(PayrollMath.words(rs(40_005))).isEqualTo("Rupees forty thousand five only");
    assertThat(PayrollMath.words(rs(12_345_678) + 50))
        .isEqualTo(
            "Rupees one crore twenty-three lakh forty-five thousand six hundred seventy-eight and fifty paise only");
  }

  @Test
  void spreadsheetCellsCannotRunAsFormulas() {
    assertThat(PayrollSupport.cell("=HYPERLINK(\"x\")")).startsWith("\"'=");
    assertThat(PayrollSupport.cell("Rao, K")).isEqualTo("\"Rao, K\"");
    assertThat(PayrollSupport.rupees(-150)).isEqualTo("-1.50");
  }
}
