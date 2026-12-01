package com.shikshablox.modules.lms;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A child's courses, lessons and quizzes, used on the family's phone. */
@Component
class LearningFamily implements FamilyFeature {

  record ChildLearning(UUID studentId, String name, List<LearningService.LearnerCourse> courses) {}

  private final LearningService learning;

  LearningFamily(LearningService learning) {
    this.learning = learning;
  }

  @Override
  public String key() {
    return "learning";
  }

  @Override
  public Object view(Family family) {
    if (!learning.available()) {
      return null;
    }
    List<ChildLearning> children =
        family.children().stream()
            .map(c -> new ChildLearning(c.id(), c.name(), learning.forStudent(c.id())))
            .filter(c -> !c.courses().isEmpty())
            .toList();
    return children.isEmpty() ? null : children;
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!learning.available()) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    switch (action) {
      case "done" ->
          learning.done(student, Inputs.uuid(body, "lessonId"), body.path("done").asBoolean(true));
      case "submit" -> {
        List<Integer> answers = new ArrayList<>();
        body.path("answers").forEach(a -> answers.add(a.asInt(0)));
        learning.submit(student, Inputs.uuid(body, "quizId"), answers);
      }
      default -> throw ApiException.notFound("Action");
    }
  }
}
