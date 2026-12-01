package com.shikshablox.modules.trips;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Consent slips on the parent portal. */
@Component
class ExcursionFamily implements FamilyFeature {

  private final ExcursionService trips;

  ExcursionFamily(ExcursionService trips) {
    this.trips = trips;
  }

  @Override
  public String key() {
    return "trips";
  }

  @Override
  public Object view(Family family) {
    if (!trips.available()) {
      return null;
    }
    List<ExcursionService.FamilyTrip> list =
        family.children().stream()
            .flatMap(c -> trips.forFamily(c.id(), c.name()).stream())
            .toList();
    return list.isEmpty() ? null : list;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!trips.available() || !(action.equals("agree") || action.equals("refuse"))) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    trips.familyAnswer(
        Inputs.uuid(body, "tripId"),
        student,
        family.guardianId(),
        action.equals("agree"),
        Inputs.text(body, "signedName"),
        Inputs.text(body, "medicalNote"),
        Inputs.text(body, "phone"));
  }
}
