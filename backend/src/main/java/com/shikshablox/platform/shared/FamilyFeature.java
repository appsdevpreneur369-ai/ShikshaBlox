package com.shikshablox.platform.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;

/**
 * A module's part of the parent portal. A bean implementing this is shown to signed-in parents at
 * {@code /portal/x/<key>} without the portal knowing about the module. Both methods run in the
 * school's tenant context, after the parent's session has been checked.
 */
public interface FamilyFeature {

  /** A child of the signed-in parent who is currently enrolled. */
  record Child(UUID id, String name) {}

  record Family(UUID guardianId, List<Child> children) {
    /** The named child, refusing anyone who is not this parent's. */
    public Child child(UUID studentId) {
      return children.stream()
          .filter(c -> c.id().equals(studentId))
          .findFirst()
          .orElseThrow(() -> ApiException.notFound("Student"));
    }
  }

  /** Lower-case path segment, unique across modules. */
  String key();

  /** What the parent sees, or null when the school's plan has no such thing. */
  Object view(Family family);

  /** Something the parent does. Implementations check that every id belongs to the family. */
  default void act(Family family, String action, JsonNode body) {
    throw ApiException.notFound("Action");
  }
}
