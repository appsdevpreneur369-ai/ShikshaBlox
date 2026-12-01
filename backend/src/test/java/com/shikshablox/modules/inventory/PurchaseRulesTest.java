package com.shikshablox.modules.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PurchaseRulesTest {

  @Test
  void taxIsRoundedOnEachLine() {
    var total =
        PurchaseRules.total(
            List.of(
                new PurchaseRules.Line(3, 3_333, new BigDecimal("18")),
                new PurchaseRules.Line(1, 5, new BigDecimal("12.5"))));
    assertThat(total.beforeTaxPaise()).isEqualTo(10_004);
    assertThat(total.taxPaise()).isEqualTo(1_800 + 1);
    assertThat(total.paise()).isEqualTo(11_805);
  }

  @Test
  void noLinesCostNothing() {
    assertThat(PurchaseRules.total(List.of()).paise()).isZero();
  }
}
