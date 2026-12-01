package com.shikshablox.modules.itassets;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import org.springframework.stereotype.Component;

/** School devices lent to a child, and the family's own devices registered for school use. */
@Component
class ItFamily implements FamilyFeature {

  private final ItService it;

  ItFamily(ItService it) {
    this.it = it;
  }

  @Override
  public String key() {
    return "devices";
  }

  @Override
  public Object view(Family family) {
    if (!it.available()) {
      return null;
    }
    ItService.Policy policy = it.policy();
    List<ItService.FamilyChild> children =
        family.children().stream().map(c -> it.forFamily(c.id(), c.name())).toList();
    boolean anything =
        policy != null
            || children.stream().anyMatch(c -> !c.loans().isEmpty() || !c.personal().isEmpty());
    return anything ? new ItService.FamilyView(policy, children) : null;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!it.available()) {
      throw ApiException.notFound("Action");
    }
    Child child = family.child(Inputs.uuid(body, "studentId"));
    String guardian = it.guardianName(family.guardianId());
    switch (action) {
      case "accept" -> it.familyAccept(child.id(), Inputs.uuid(body, "loanId"), guardian);
      case "register" ->
          it.familyRegister(
              child.id(),
              child.name(),
              guardian,
              new ItService.PersonalInput(
                  Inputs.text(body, "kind"),
                  Inputs.text(body, "model"),
                  Inputs.text(body, "mac"),
                  body.path("accept").asBoolean(false)));
      case "remove" -> it.familyRemove(child.id(), Inputs.uuid(body, "deviceId"));
      default -> throw ApiException.notFound("Action");
    }
  }
}
