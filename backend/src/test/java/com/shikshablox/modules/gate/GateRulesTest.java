package com.shikshablox.modules.gate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GateRulesTest {

  @Test
  void passCodesAreReadableAndForgiving() {
    for (int i = 0; i < 200; i++) {
      assertThat(GateRules.code()).matches("[A-HJKMNP-Z2-9]{6}");
    }
    assertThat(GateRules.clean(" abc-d23 ")).isEqualTo("ABCD23");
    assertThat(GateRules.clean("ABC")).isNull();
    assertThat(GateRules.clean("ABCD10")).isNull();
    assertThat(GateRules.clean(null)).isNull();
  }

  @Test
  void watchListMatchesPhoneOrWholeName() {
    assertThat(GateRules.matches("Someone Else", "+91 98765 43210", "A Person", "9876543210"))
        .isTrue();
    assertThat(GateRules.matches("Mr. Ravi  Kumar", null, "ravi kumar", null)).isTrue();
    assertThat(GateRules.matches("Ravi Kumar Rao", null, "Ravi Kumar", null)).isFalse();
    assertThat(GateRules.matches("Anil", "12345678", "Sunil", "87654321")).isFalse();
    assertThat(GateRules.matches("Anil", null, "", null)).isFalse();
    // A short number is not enough to match on.
    assertThat(GateRules.matches("Anil", "1234", "Sunil", "1234")).isFalse();
  }

  @Test
  void releaseNeedsProofOrAuthority() {
    assertThat(GateRules.refusal(true, false, false, false, false)).isNull();
    assertThat(GateRules.refusal(false, true, false, false, false)).isNull();
    assertThat(GateRules.refusal(false, false, false, false, true)).contains("not authorised");
    assertThat(GateRules.refusal(false, false, false, true, false)).contains("Say why");
    assertThat(GateRules.refusal(false, false, false, true, true)).isNull();
    // A custody restriction overrides a pass code and the list.
    assertThat(GateRules.refusal(true, true, true, false, true)).contains("custody");
    assertThat(GateRules.refusal(true, true, true, true, false)).contains("custody");
    assertThat(GateRules.refusal(false, true, true, true, true)).isNull();
  }
}
