package com.shikshablox.platform.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InputsTest {

  @Test
  void amountsAreGroupedTheIndianWay() {
    assertThat(Inputs.rupees(0)).isEqualTo("₹0");
    assertThat(Inputs.rupees(99_900)).isEqualTo("₹999");
    assertThat(Inputs.rupees(100_000)).isEqualTo("₹1,000");
    assertThat(Inputs.rupees(10_450_000)).isEqualTo("₹1,04,500");
    assertThat(Inputs.rupees(1_234_567_890)).isEqualTo("₹1,23,45,678.90");
    assertThat(Inputs.rupees(-1_250)).isEqualTo("-₹12.50");
  }

  @Test
  void searchTermsCannotUseWildcards() {
    assertThat(Inputs.like(" 50% ")).isEqualTo("%50\\%%");
    assertThat(Inputs.like("a_b")).isEqualTo("%a\\_b%");
  }
}
