package com.shikshablox.modules.idcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CardRulesTest {

  private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

  @Test
  void codesAreReadableAndDifferent() {
    String a = CardRules.code();
    assertThat(a).matches("[A-HJ-NP-Z2-9]{12}");
    assertThat(CardRules.code()).isNotEqualTo(a);
  }

  @Test
  void whateverTheScannerTypesFindsTheCard() {
    assertThat(CardRules.lookupKey("https://school.example/id/abcdefgh2345"))
        .isEqualTo("ABCDEFGH2345");
    assertThat(CardRules.lookupKey("http://localhost:3000/id/ABCDEFGH2345/"))
        .isEqualTo("ABCDEFGH2345");
    assertThat(CardRules.lookupKey(" id-000012 ")).isEqualTo("ID-000012");
    assertThat(CardRules.lookupKey("04:a2 9f")).isEqualTo("04A29F");
    assertThat(CardRules.lookupKey(null)).isEmpty();
    assertThat(CardRules.chip("04:a2-9f")).isEqualTo("04A29F");
  }

  @Test
  void whenACardIsGood() {
    assertThat(CardRules.problem("ACTIVE", null, true, DAY)).isNull();
    assertThat(CardRules.problem("ACTIVE", DAY, true, DAY)).isNull();
    assertThat(CardRules.problem("ACTIVE", DAY.minusDays(1), true, DAY)).contains("expired");
    assertThat(CardRules.problem("ACTIVE", null, false, DAY)).contains("rolls");
    assertThat(CardRules.problem("BLOCKED", null, true, DAY)).contains("blocked");
    assertThat(CardRules.problem("REPLACED", null, true, DAY)).contains("replaced");
  }
}
