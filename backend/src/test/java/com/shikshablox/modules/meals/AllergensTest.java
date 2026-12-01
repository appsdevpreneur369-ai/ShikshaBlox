package com.shikshablox.modules.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

class AllergensTest {

  @Test
  void codesAreCheckedSortedAndSplitAgain() {
    assertThat(Allergens.join(List.of("soy", "MILK", "SOY"))).isEqualTo("MILK,SOY");
    assertThat(Allergens.split("MILK,SOY")).containsExactly("MILK", "SOY");
    assertThat(Allergens.split("")).isEmpty();
    assertThatThrownBy(() -> Allergens.join(List.of("SUGAR"))).isInstanceOf(ApiException.class);
  }

  @Test
  void clashesAndDietsAreFlagged() {
    assertThat(Allergens.clash(List.of("MILK", "SOY"), List.of("SOY"))).containsExactly("SOY");
    assertThat(Allergens.suits("VEGETARIAN", true, List.of("MILK"))).isTrue();
    assertThat(Allergens.suits("VEGETARIAN", false, List.of())).isFalse();
    assertThat(Allergens.suits("VEGETARIAN", true, List.of("EGG"))).isFalse();
    assertThat(Allergens.suits("EGGETARIAN", false, List.of("EGG"))).isTrue();
    assertThat(Allergens.suits("EGGETARIAN", false, List.of("FISH"))).isFalse();
    assertThat(Allergens.suits("ANY", false, List.of("FISH"))).isTrue();
  }
}
