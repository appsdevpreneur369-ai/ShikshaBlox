package com.shikshablox.modules.programmes;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** A learner's programme on the family's phone: approved grades, deadlines and reflections. */
@Component
class ProgrammeFamily implements FamilyFeature {

  record Grade(String course, String level, String term, String grade, String comment) {}

  record Predicted(String course, String grade) {}

  record Due(String kind, String title, LocalDate dueOn, String status) {}

  record Service(UUID id, String title, String status, String reflection) {}

  record ChildProgramme(
      UUID studentId,
      String name,
      String programme,
      String session,
      List<String> courses,
      List<Grade> grades,
      List<Predicted> predicted,
      List<Due> projects,
      List<Service> activities) {}

  private final JdbcClient jdbc;
  private final ProgrammeSupport support;
  private final ProgrammeService programmes;
  private final WorkService work;

  ProgrammeFamily(
      JdbcClient jdbc, ProgrammeSupport support, ProgrammeService programmes, WorkService work) {
    this.jdbc = jdbc;
    this.support = support;
    this.programmes = programmes;
    this.work = work;
  }

  @Override
  public String key() {
    return "programme";
  }

  @Override
  public Object view(Family family) {
    if (!support.available()) {
      return null;
    }
    boolean share = programmes.settings().sharePredictions();
    List<ChildProgramme> children =
        family.children().stream()
            .flatMap(c ->
                programmes.learners(c.id()).stream()
                    .map(l ->
                        new ChildProgramme(
                            c.id(),
                            c.name(),
                            l.programme(),
                            l.session(),
                            courses(c.id()),
                            grades(c.id()),
                            share ? predicted(c.id()) : List.of(),
                            projects(c.id()),
                            activities(c.id()))))
            .toList();
    return children.isEmpty() ? null : children;
  }

  private List<String> courses(UUID student) {
    return jdbc.sql(
            "select c.name || coalesce(' ' || e.level, '') from intl_enrolment e join intl_course c on c.id = e.course_id where e.student_id = ? order by c.name")
        .param(student)
        .query(String.class)
        .list();
  }

  private List<Grade> grades(UUID student) {
    return jdbc.sql(
            "select c.name, e.level, r.term, r.grade, r.comment from intl_result r join intl_enrolment e on e.id = r.enrolment_id join intl_course c on c.id = e.course_id"
                + " where e.student_id = ? and r.status = 'APPROVED' order by r.term desc, c.name")
        .param(student)
        .query((rs, i) ->
            new Grade(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5)))
        .list();
  }

  private List<Predicted> predicted(UUID student) {
    return jdbc.sql(
            "select distinct on (c.name, e.id) c.name, p.grade from intl_prediction p join intl_enrolment e on e.id = p.enrolment_id join intl_course c on c.id = e.course_id"
                + " where e.student_id = ? and p.status = 'APPROVED' order by c.name, e.id, p.proposed_at desc")
        .param(student)
        .query((rs, i) -> new Predicted(rs.getString(1), rs.getString(2)))
        .list();
  }

  private List<Due> projects(UUID student) {
    // Supervisors' notes and grades stay with the school.
    return jdbc.sql(
            "select kind, title, due_on, status from intl_project where student_id = ? order by due_on nulls last")
        .param(student)
        .query((rs, i) -> {
          var due = rs.getDate(3);
          return new Due(
              rs.getString(1),
              rs.getString(2),
              due == null ? null : due.toLocalDate(),
              rs.getString(4));
        })
        .list();
  }

  private List<Service> activities(UUID student) {
    return jdbc.sql(
            "select id, title, status, reflection from intl_activity where student_id = ? order by starts_on desc")
        .param(student)
        .query((rs, i) ->
            new Service(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!support.available() || !action.equals("reflect")) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    work.reflect(student, Inputs.uuid(body, "activityId"), Inputs.text(body, "reflection"));
  }
}
