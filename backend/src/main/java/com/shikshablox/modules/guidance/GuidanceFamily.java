package com.shikshablox.modules.guidance;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A child's university plans on the family's phone, the interest survey and consent. */
@Component
class GuidanceFamily implements FamilyFeature {

  record Step(String summary, String nextStep, LocalDate due, boolean done, LocalDate metOn) {}

  record Place(
      String university,
      String course,
      String country,
      String status,
      LocalDate deadline,
      String conditions) {}

  record Paper(String kind, String university, String status, LocalDate dueOn) {}

  record ChildPlans(
      UUID studentId,
      String name,
      LocalDate consentOn,
      LocalDate surveyOn,
      List<GuidanceRules.Area> interests,
      List<Place> places,
      List<Paper> documents,
      List<GuidanceService.Test> tests,
      List<Step> meetings) {}

  record View(List<String> statements, List<ChildPlans> children) {}

  private final JdbcClient jdbc;
  private final GuidanceService guidance;

  GuidanceFamily(JdbcClient jdbc, GuidanceService guidance) {
    this.jdbc = jdbc;
    this.guidance = guidance;
  }

  @Override
  public String key() {
    return "guidance";
  }

  private boolean counselled(UUID student) {
    return jdbc.sql("select count(*) from guid_student where student_id = ?")
            .param(student)
            .query(Long.class)
            .single()
        > 0;
  }

  @Override
  public Object view(Family family) {
    if (!guidance.available()) {
      return null;
    }
    List<ChildPlans> children =
        family.children().stream()
            .filter(c -> counselled(c.id()))
            .map(c -> {
              var profile = guidance.profile(c.id());
              // Private notes are never copied into what the family sees.
              return new ChildPlans(
                  c.id(),
                  c.name(),
                  profile.consentOn(),
                  profile.surveyOn(),
                  profile.interests().stream().limit(3).toList(),
                  guidance.choices(c.id()).stream()
                      .map(x ->
                          new Place(
                              x.university(),
                              x.course(),
                              x.country(),
                              x.status(),
                              x.deadline(),
                              x.conditions()))
                      .toList(),
                  guidance.documents(c.id()).stream()
                      .filter(d -> !d.status().equals("CANCELLED"))
                      .map(d -> new Paper(d.kind(), d.university(), d.status(), d.dueOn()))
                      .toList(),
                  guidance.tests(c.id()),
                  guidance.meetings(c.id()).stream()
                      .map(m ->
                          new Step(m.summary(), m.nextStep(), m.nextStepDue(), m.done(), m.metOn()))
                      .toList());
            })
            .toList();
    return children.isEmpty() ? null : new View(GuidanceRules.STATEMENTS, children);
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!guidance.available()) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    if (!counselled(student)) {
      throw ApiException.notFound("Student");
    }
    switch (action) {
      case "survey" -> {
        List<Integer> answers = new ArrayList<>();
        body.path("answers").forEach(a -> answers.add(a.asInt(0)));
        guidance.survey(student, answers);
      }
      case "consent" ->
          guidance.consent(student, body.path("given").asBoolean(false), "PORTAL", null);
      default -> throw ApiException.notFound("Action");
    }
  }
}
