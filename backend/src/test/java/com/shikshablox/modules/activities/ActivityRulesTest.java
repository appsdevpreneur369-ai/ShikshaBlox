package com.shikshablox.modules.activities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ActivityRulesTest {

  @Test
  void teachersGiveSmallPositiveAwardsOnly() {
    ActivityRules.checkPoints(1, false);
    ActivityRules.checkPoints(10, false);
    assertThatThrownBy(() -> ActivityRules.checkPoints(11, false)).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> ActivityRules.checkPoints(-1, false)).isInstanceOf(ApiException.class);
    ActivityRules.checkPoints(-5, true);
    ActivityRules.checkPoints(100, true);
    assertThatThrownBy(() -> ActivityRules.checkPoints(0, true)).isInstanceOf(ApiException.class);
  }

  @Test
  void aFullGroupHasAWaitingList() {
    assertThat(ActivityRules.placeFor(null, 500)).isEqualTo("ENROLLED");
    assertThat(ActivityRules.placeFor(2, 1)).isEqualTo("ENROLLED");
    assertThat(ActivityRules.placeFor(2, 2)).isEqualTo("WAITING");
  }

  @Test
  void newMembersFillTheSmallestHouseFirst() {
    assertThat(ActivityRules.share(Map.of("a", 2L, "b", 0L), List.of("a", "b"), 4))
        .containsExactly("b", "b", "a", "b");
    assertThatThrownBy(() -> ActivityRules.share(Map.of(), List.<String>of(), 1))
        .isInstanceOf(ApiException.class);
    assertThat(ActivityRules.share(Map.of(), List.<String>of(), 0)).isEmpty();
  }
}
