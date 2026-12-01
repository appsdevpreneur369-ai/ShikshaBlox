package com.shikshablox.modules.safeguarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessRulesTest {

  private final UUID me = UUID.randomUUID();

  @Test
  void onlyTheTeamOrANamedPersonMayOpen() {
    assertThat(AccessRules.mayOpen(me, true, false, null)).isTrue();
    assertThat(AccessRules.mayOpen(me, false, true, null)).isTrue();
    assertThat(AccessRules.mayOpen(me, false, false, null)).isFalse();
    assertThat(AccessRules.mayOpen(null, true, true, null)).isFalse();
  }

  @Test
  void thePersonTheConcernIsAboutNeverSeesIt() {
    assertThat(AccessRules.mayOpen(me, true, true, me)).isFalse();
    assertThat(AccessRules.mayOpen(me, true, false, UUID.randomUUID())).isTrue();
  }
}
