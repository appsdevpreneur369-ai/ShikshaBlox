package com.shikshablox.modules.activities;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Houses, clubs, fixtures and achievements on the parent portal. */
@Component
class ActivityFamily implements FamilyFeature {

  record ChildActivities(
      UUID studentId,
      String name,
      HouseService.Mine house,
      List<ClubService.FamilyClub> clubs,
      List<ClubService.Fixture> fixtures) {}

  record View(List<HouseService.House> houses, List<ChildActivities> children) {}

  private final HouseService houses;
  private final ClubService clubs;
  private final ActivitySupport support;

  ActivityFamily(HouseService houses, ClubService clubs, ActivitySupport support) {
    this.houses = houses;
    this.clubs = clubs;
    this.support = support;
  }

  @Override
  public String key() {
    return "activities";
  }

  @Override
  public Object view(Family family) {
    if (!support.available() || family.children().isEmpty()) {
      return null;
    }
    boolean withClubs = support.has("clubs");
    List<HouseService.House> table = houses.houses();
    List<ChildActivities> children =
        family.children().stream()
            .map(c ->
                new ChildActivities(
                    c.id(),
                    c.name(),
                    houses.forStudent(c.id()),
                    withClubs ? clubs.forStudent(c.id()) : List.of(),
                    withClubs ? clubs.comingFor(c.id()) : List.of()))
            .toList();
    boolean nothing =
        table.isEmpty()
            && children.stream()
                .allMatch(c -> c.clubs().isEmpty() && c.house().achievements().isEmpty());
    return nothing ? null : new View(table, children);
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    support.require("club_signup");
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    UUID club = Inputs.uuid(body, "clubId");
    switch (action) {
      case "join" -> {
        if (!clubs.signupOpen(club)) {
          throw ApiException.conflict("closed", "Sign-up for this group is closed.");
        }
        clubs.join(club, student, true);
      }
      case "leave" -> clubs.leave(club, student);
      default -> throw ApiException.notFound("Action");
    }
  }
}
