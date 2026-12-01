package com.shikshablox.modules.hostel;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A boarder's room, outings and messages with the house parent. */
@Component
class HostelFamily implements FamilyFeature {

  private final HostelService hostel;

  HostelFamily(HostelService hostel) {
    this.hostel = hostel;
  }

  @Override
  public String key() {
    return "hostel";
  }

  @Override
  public Object view(Family family) {
    if (!hostel.available()) {
      return null;
    }
    List<HostelService.FamilyBoarder> boarders =
        family.children().stream()
            .map(c -> hostel.forFamily(c.id()))
            .filter(Objects::nonNull)
            .toList();
    return boarders.isEmpty() ? null : boarders;
  }

  private static LocalDateTime at(JsonNode body, String field) {
    String v = Inputs.text(body, field);
    try {
      return v == null || v.isBlank() ? null : LocalDateTime.parse(v);
    } catch (DateTimeParseException e) {
      throw ApiException.badRequest("invalid_value", "Check the date and time.");
    }
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!hostel.available()) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    switch (action) {
      case "outing" ->
          hostel.request(
              new HostelService.OutingInput(
                  student,
                  at(body, "leavesAt"),
                  at(body, "returnsAt"),
                  Inputs.text(body, "reason"),
                  Inputs.text(body, "goingWith")),
              family.guardianId());
      case "cancel" -> hostel.familyCancel(student, Inputs.uuid(body, "outingId"));
      case "message" ->
          hostel.familyMessage(student, family.guardianId(), Inputs.text(body, "body"));
      default -> throw ApiException.notFound("Action");
    }
  }
}
