package com.shikshablox.modules.meals;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The menu, wallet balance and the family's diet and spending choices. */
@Component
class MealFamily implements FamilyFeature {

  private final MealService meals;

  MealFamily(MealService meals) {
    this.meals = meals;
  }

  @Override
  public String key() {
    return "meals";
  }

  @Override
  public Object view(Family family) {
    return meals.available() && !family.children().isEmpty()
        ? meals.forFamily(family.children())
        : null;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!meals.available() || !action.equals("profile")) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    List<String> allergens = new ArrayList<>();
    JsonNode list = body.get("allergens");
    if (list != null && list.isArray()) {
      list.forEach(a -> allergens.add(a.asText()));
    }
    JsonNode limit = body.get("dailyLimitPaise");
    meals.saveProfile(
        student,
        new MealService.Profile(
            Inputs.text(body, "diet"),
            allergens,
            Inputs.text(body, "note"),
            limit == null || limit.isNull() ? null : limit.asLong()));
  }
}
