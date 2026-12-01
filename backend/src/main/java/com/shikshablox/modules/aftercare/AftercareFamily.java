package com.shikshablox.modules.aftercare;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Booking after-school places on the parent portal, and today's collection. */
@Component
class AftercareFamily implements FamilyFeature {

  record ChildCare(UUID studentId, String name, List<AftercareService.FamilyProgram> programs) {}

  private final AftercareService care;

  AftercareFamily(AftercareService care) {
    this.care = care;
  }

  @Override
  public String key() {
    return "aftercare";
  }

  @Override
  public Object view(Family family) {
    if (!care.available()) {
      return null;
    }
    List<ChildCare> children =
        family.children().stream()
            .map(c -> new ChildCare(c.id(), c.name(), care.forFamily(c.id())))
            .filter(c -> !c.programs().isEmpty())
            .toList();
    return children.isEmpty() ? null : children;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!care.available()) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    UUID program = Inputs.uuid(body, "programId");
    switch (action) {
      case "book" -> care.book(program, student, true);
      case "cancel" -> {
        // After booking has closed a place is given up through the office.
        if (care.forFamily(student).stream().noneMatch(p -> p.id().equals(program) && p.open())) {
          throw ApiException.conflict("closed", "Please contact the school to give up this place.");
        }
        care.cancel(program, student);
      }
      default -> throw ApiException.notFound("Action");
    }
  }
}
