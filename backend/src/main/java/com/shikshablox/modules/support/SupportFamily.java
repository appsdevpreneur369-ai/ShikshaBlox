package com.shikshablox.modules.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Support plans the school has shared, and the family's agreement. */
@Component
class SupportFamily implements FamilyFeature {

  record ChildSupport(UUID studentId, String name, List<SupportService.FamilyPlan> plans) {}

  private final SupportService support;

  SupportFamily(SupportService support) {
    this.support = support;
  }

  @Override
  public String key() {
    return "support";
  }

  @Override
  public Object view(Family family) {
    if (!support.available()) {
      return null;
    }
    List<ChildSupport> children =
        family.children().stream()
            .map(c -> new ChildSupport(c.id(), c.name(), support.forFamily(c.id())))
            .filter(c -> !c.plans().isEmpty())
            .toList();
    return children.isEmpty() ? null : children;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!support.available() || !action.equals("agree")) {
      throw ApiException.notFound("Action");
    }
    support.agree(
        family.child(Inputs.uuid(body, "studentId")).id(),
        Inputs.uuid(body, "planId"),
        family.guardianId());
  }
}
