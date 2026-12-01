package com.shikshablox.modules.safeguarding;

import java.util.UUID;

/** Who may open a case. Nothing else in the application may decide this. */
final class AccessRules {

  private AccessRules() {}

  /**
   * @param me the signed-in person
   * @param teamMember appointed to the safeguarding team
   * @param granted holds a grant for this case that has not ended
   * @param namedInConcern the staff member the concern is about, if any
   */
  static boolean mayOpen(UUID me, boolean teamMember, boolean granted, UUID namedInConcern) {
    if (me == null || me.equals(namedInConcern)) {
      // Whoever the concern is about never sees it, whatever their duty.
      return false;
    }
    return teamMember || granted;
  }
}
