package com.shikshablox.modules.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Purchase order arithmetic, in whole paise. */
final class PurchaseRules {

  record Line(int quantity, long unitPricePaise, BigDecimal taxPercent) {}

  record Total(long beforeTaxPaise, long taxPaise) {
    long paise() {
      return beforeTaxPaise + taxPaise;
    }
  }

  private PurchaseRules() {}

  static long tax(long amountPaise, BigDecimal percent) {
    return BigDecimal.valueOf(amountPaise)
        .multiply(percent)
        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
        .longValueExact();
  }

  /** Tax is rounded line by line, as on the vendor's invoice. */
  static Total total(List<Line> lines) {
    long before = 0;
    long tax = 0;
    for (Line l : lines) {
      long amount = Math.multiplyExact(l.unitPricePaise(), l.quantity());
      before += amount;
      tax += tax(amount, l.taxPercent());
    }
    return new Total(before, tax);
  }
}
