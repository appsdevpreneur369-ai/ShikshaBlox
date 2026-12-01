package com.shikshablox.modules.behaviour;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Praise, shared concerns and planned meetings on the parent portal. */
@Component
class BehaviourFamily implements FamilyFeature {

  record ChildRecord(UUID studentId, String name, BehaviourService.FamilyRecord record) {}

  private final BehaviourService behaviour;

  BehaviourFamily(BehaviourService behaviour) {
    this.behaviour = behaviour;
  }

  @Override
  public String key() {
    return "behaviour";
  }

  @Override
  public Object view(Family family) {
    if (!behaviour.available()) {
      return null;
    }
    List<ChildRecord> children =
        family.children().stream()
            .map(c -> new ChildRecord(c.id(), c.name(), behaviour.forFamily(c.id())))
            .filter(c -> !c.record().entries().isEmpty() || !c.record().actions().isEmpty())
            .toList();
    return children.isEmpty() ? null : children;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!behaviour.available() || !action.equals("seen")) {
      throw ApiException.notFound("Action");
    }
    behaviour.acknowledge(
        family.child(Inputs.uuid(body, "studentId")).id(), Inputs.uuid(body, "actionId"));
  }
}
