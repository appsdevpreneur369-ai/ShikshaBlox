package com.shikshablox.platform.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class GstRulesTest {

  @Test
  void sameStateSplitsIntoCentralAndStateTax() {
    // Web Pro founding price ₹5,999 at 18%: ₹539.91 + ₹539.91.
    GstRules.Tax t = GstRules.tax(599_900, 1800, true);
    assertThat(t.cgst()).isEqualTo(53_991);
    assertThat(t.sgst()).isEqualTo(53_991);
    assertThat(t.igst()).isZero();
    assertThat(599_900 + t.total()).isEqualTo(707_882);
  }

  @Test
  void otherStatePaysIntegratedTax() {
    GstRules.Tax t = GstRules.tax(799_900, 1800, false);
    assertThat(t.igst()).isEqualTo(143_982);
    assertThat(t.cgst() + t.sgst()).isZero();
  }

  @Test
  void halvesRoundHalfUpToThePaisa() {
    // 9% of 1 paisa is 0.09 -> 0; 9% of 50 paise is 4.5 -> 5.
    assertThat(GstRules.tax(1, 1800, true).cgst()).isZero();
    assertThat(GstRules.tax(50, 1800, true).cgst()).isEqualTo(5);
    assertThat(GstRules.tax(50, 1800, false).igst()).isEqualTo(9);
  }

  @Test
  void financialYearRunsAprilToMarch() {
    assertThat(GstRules.financialYear(LocalDate.of(2026, 12, 4))).isEqualTo("2026-27");
    assertThat(GstRules.financialYear(LocalDate.of(2027, 3, 31))).isEqualTo("2026-27");
    assertThat(GstRules.financialYear(LocalDate.of(2027, 4, 1))).isEqualTo("2027-28");
    assertThat(GstRules.financialYear(LocalDate.of(2099, 5, 1))).isEqualTo("2099-00");
  }

  @Test
  void invoiceNumbersFitSixteenCharacters() {
    assertThat(GstRules.invoiceNo("SB", "2026-27", 1)).isEqualTo("SB/26-27/0001");
    assertThat(GstRules.invoiceNo("ABCDE", "2026-27", 12)).hasSize(16);
    assertThatThrownBy(() -> GstRules.invoiceNo("ABCDE", "2026-27", 10_000))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void gstinCheckCharacter() {
    assertThat(GstRules.validGstin("27AAPFU0939F1ZV")).isTrue();
    assertThat(GstRules.validGstin("27AAPFU0939F1ZX")).isFalse();
    assertThat(GstRules.validGstin("99AAPFU0939F1ZV")).isFalse();
    assertThat(GstRules.validGstin("27AAPFU0939F1Z")).isFalse();
    String body = "29ABCDE1234F1Z";
    assertThat(GstRules.validGstin(body + GstRules.gstinCheckChar(body))).isTrue();
    assertThat(GstRules.normaliseGstin(" 27aapfu0939f1zv ")).isEqualTo("27AAPFU0939F1ZV");
    assertThat(GstRules.normaliseGstin("  ")).isNull();
    assertThat(GstRules.stateName(null)).isNull();
    assertThat(GstRules.stateName("27")).isEqualTo("Maharashtra");
  }

  @Test
  void amountInIndianWords() {
    assertThat(GstRules.inWords(707_882))
        .isEqualTo("Rupees Seven Thousand Seventy-Eight and Eighty-Two Paise Only");
    assertThat(GstRules.inWords(12_345_678_900L))
        .isEqualTo(
            "Rupees Twelve Crore Thirty-Four Lakh Fifty-Six Thousand Seven Hundred Eighty-Nine Only");
    assertThat(GstRules.inWords(0)).isEqualTo("Rupees Zero Only");
    assertThat(GstRules.inWords(5)).isEqualTo("Rupees Zero and Five Paise Only");
  }
}
