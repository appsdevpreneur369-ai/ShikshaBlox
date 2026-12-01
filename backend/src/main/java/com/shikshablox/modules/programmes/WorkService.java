package com.shikshablox.modules.programmes;

import static com.shikshablox.modules.programmes.ProgrammeSupport.me;
import static com.shikshablox.modules.programmes.ProgrammeSupport.org;

import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Supervised projects (extended essay, personal project and so on) and service activities. */
@Service
public class WorkService {

  public record Note(LocalDate notedOn, String note, String by) {}

  public record Project(
      UUID id,
      UUID studentId,
      String kind,
      String title,
      UUID supervisorId,
      String supervisor,
      LocalDate dueOn,
      String status,
      String grade,
      boolean mine,
      List<Note> notes) {}

  public record ProjectInput(
      UUID studentId, String kind, String title, UUID supervisorId, LocalDate dueOn) {}

  public record Activity(
      UUID id,
      UUID studentId,
      String title,
      List<String> strands,
      LocalDate startsOn,
      LocalDate endsOn,
      List<Integer> outcomes,
      UUID supervisorId,
      String supervisor,
      String reflection,
      String status,
      boolean mine) {}

  public record ActivityInput(
      UUID studentId,
      String title,
      List<String> strands,
      LocalDate startsOn,
      LocalDate endsOn,
      List<Integer> outcomes,
      UUID supervisorId,
      String reflection) {}

  private static final Set<String> KINDS =
      Set.of(
          "EXTENDED_ESSAY",
          "TOK_ESSAY",
          "TOK_EXHIBITION",
          "PERSONAL_PROJECT",
          "COMMUNITY_PROJECT",
          "EXHIBITION",
          "INTERNAL_ASSESSMENT",
          "REFLECTIVE_PROJECT");

  private static final List<String> PROJECT_STEPS =
      List.of("PLANNED", "IN_PROGRESS", "SUBMITTED", "ASSESSED");

  private static final Set<String> STRANDS = Set.of("CREATIVITY", "ACTIVITY", "SERVICE");

  private final JdbcClient jdbc;
  private final ProgrammeSupport support;
  private final ProgrammeService programmes;

  WorkService(JdbcClient jdbc, ProgrammeSupport support, ProgrammeService programmes) {
    this.jdbc = jdbc;
    this.support = support;
    this.programmes = programmes;
  }

  private static LocalDate day(Date d) {
    return d == null ? null : d.toLocalDate();
  }

  /** A learner's projects; a supervisor who is not the coordinator sees only their own. */
  List<Project> projects(UUID student) {
    UUID me = me();
    boolean all = ProgrammeSupport.coordinator() || me == null;
    return jdbc
        .sql(
            "select p.id, p.kind, p.title, p.supervisor_id, u.display_name, p.due_on, p.status, p.grade from intl_project p left join app_user u on u.id = p.supervisor_id where p.student_id = ? order by p.due_on nulls last, p.title")
        .param(student)
        .query((rs, i) -> {
          UUID id = rs.getObject(1, UUID.class);
          UUID by = rs.getObject(4, UUID.class);
          return new Project(
              id,
              student,
              rs.getString(2),
              rs.getString(3),
              by,
              rs.getString(5),
              day(rs.getDate(6)),
              rs.getString(7),
              rs.getString(8),
              by != null && by.equals(me),
              List.of());
        })
        .list()
        .stream()
        .filter(p -> all || p.mine())
        .map(p ->
            new Project(
                p.id(),
                p.studentId(),
                p.kind(),
                p.title(),
                p.supervisorId(),
                p.supervisor(),
                p.dueOn(),
                p.status(),
                p.grade(),
                p.mine(),
                notes(p.id())))
        .toList();
  }

  private List<Note> notes(UUID project) {
    return jdbc.sql(
            "select n.noted_on, n.note, u.display_name from intl_project_note n left join app_user u on u.id = n.author_id where n.project_id = ? order by n.noted_on desc, n.created_at desc")
        .param(project)
        .query((rs, i) -> new Note(day(rs.getDate(1)), rs.getString(2), rs.getString(3)))
        .list();
  }

  private static List<String> split(String s) {
    return s == null || s.isEmpty() ? List.of() : Arrays.asList(s.split(","));
  }

  List<Activity> activities(UUID student) {
    UUID me = me();
    boolean all = ProgrammeSupport.coordinator() || me == null;
    return jdbc
        .sql(
            "select a.id, a.title, array_to_string(a.strands, ','), a.starts_on, a.ends_on, array_to_string(a.outcomes, ','), a.supervisor_id, u.display_name, a.reflection, a.status"
                + " from intl_activity a left join app_user u on u.id = a.supervisor_id where a.student_id = ? order by a.starts_on desc, a.title")
        .param(student)
        .query((rs, i) -> {
          UUID by = rs.getObject(7, UUID.class);
          return new Activity(
              rs.getObject(1, UUID.class),
              student,
              rs.getString(2),
              split(rs.getString(3)),
              day(rs.getDate(4)),
              day(rs.getDate(5)),
              split(rs.getString(6)).stream().map(Integer::valueOf).toList(),
              by,
              rs.getString(8),
              rs.getString(9),
              rs.getString(10),
              by != null && by.equals(me));
        })
        .list()
        .stream()
        .filter(a -> all || a.mine())
        .toList();
  }

  public void addProject(ProjectInput in) {
    support.require("intl_core");
    support.coordinatorOnly();
    UUID student = Inputs.need(in.studentId(), "Student");
    if (programmes.learners(student).isEmpty()) {
      throw ApiException.notFound("Student");
    }
    programmes.checkPerson(in.supervisorId());
    jdbc.sql(
            "insert into intl_project (organization_id, student_id, kind, title, supervisor_id, due_on) values (?, ?, ?, ?, ?, ?)")
        .params(
            org(),
            student,
            Inputs.oneOf(in.kind(), KINDS, "kind"),
            Inputs.req(in.title(), 200, "Title"),
            in.supervisorId(),
            in.dueOn() == null ? null : Date.valueOf(in.dueOn()))
        .update();
    support.log("intl.project_added", "student", student);
  }

  /** The student of a project the signed-in person supervises or coordinates. */
  private UUID supervised(String table, UUID id) {
    record Own(UUID student, UUID supervisor) {}
    return jdbc.sql("select student_id, supervisor_id from " + table + " where id = ?")
        .param(id)
        .query((rs, i) -> new Own(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
        .optional()
        .filter(o ->
            ProgrammeSupport.coordinator()
                || (o.supervisor() != null && o.supervisor().equals(me())))
        .orElseThrow(() -> ApiException.notFound("Record"))
        .student();
  }

  public void projectStatus(UUID id, String status, String grade) {
    support.require("intl_core");
    UUID student = supervised("intl_project", id);
    String s = Inputs.oneOf(status, Set.copyOf(PROJECT_STEPS), "status");
    String g = Inputs.opt(grade, 20, "Grade");
    if (g != null && !s.equals("ASSESSED")) {
      throw ApiException.badRequest("invalid_value", "A grade goes with the status Assessed.");
    }
    jdbc.sql("update intl_project set status = ?, grade = ? where id = ?")
        .params(s, g, id)
        .update();
    support.log("intl.project_status", "student", student);
  }

  public void note(UUID project, String note) {
    support.require("intl_core");
    UUID student = supervised("intl_project", project);
    jdbc.sql(
            "insert into intl_project_note (organization_id, project_id, noted_on, note, author_id) values (?, ?, ?, ?, ?)")
        .params(org(), project, Date.valueOf(Inputs.today()), Inputs.req(note, 2000, "Note"), me())
        .update();
    support.log("intl.project_note", "student", student);
  }

  private static String strands(List<String> in) {
    if (in == null || in.isEmpty()) {
      throw ApiException.badRequest("missing_field", "Choose creativity, activity or service.");
    }
    return in.stream()
        .map(s -> Inputs.oneOf(s, STRANDS, "strand").toUpperCase(Locale.ROOT))
        .distinct()
        .collect(Collectors.joining(","));
  }

  private static String outcomes(List<Integer> in) {
    return in == null
        ? ""
        : in.stream()
            .map(o -> String.valueOf(Inputs.between(o, 1, 7, "A learning outcome")))
            .distinct()
            .sorted()
            .collect(Collectors.joining(","));
  }

  /**
   * Adds or edits an activity. A teacher who is not the coordinator may add one for a learner they
   * already work with, and is its supervisor.
   */
  public void saveActivity(UUID id, ActivityInput in) {
    support.require("intl_core");
    boolean all = ProgrammeSupport.coordinator();
    LocalDate from = Inputs.need(in.startsOn(), "Start date");
    if (in.endsOn() != null && in.endsOn().isBefore(from)) {
      throw ApiException.badRequest("invalid_value", "The end cannot be before the start.");
    }
    UUID student;
    UUID supervisor = all ? in.supervisorId() : me();
    if (all) {
      programmes.checkPerson(supervisor);
    }
    Object[] values = {
      Inputs.req(in.title(), 200, "Title"),
      strands(in.strands()),
      Date.valueOf(from),
      in.endsOn() == null ? null : Date.valueOf(in.endsOn()),
      outcomes(in.outcomes()),
      supervisor,
      Inputs.opt(in.reflection(), 4000, "Reflection")
    };
    if (id == null) {
      student = Inputs.need(in.studentId(), "Student");
      if (programmes.learners(student).isEmpty() || !support.involved(student)) {
        throw ApiException.notFound("Student");
      }
      jdbc.sql(
              "insert into intl_activity (title, strands, starts_on, ends_on, outcomes, supervisor_id, reflection, organization_id, student_id)"
                  + " values (?, string_to_array(?, ','), ?, ?, coalesce(string_to_array(nullif(?, ''), ',')::int[], '{}'), ?, ?, ?, ?)")
          .params(values)
          .params(org(), student)
          .update();
    } else {
      student = supervised("intl_activity", id);
      if (jdbc.sql(
                  "update intl_activity set title = ?, strands = string_to_array(?, ','), starts_on = ?, ends_on = ?, outcomes = coalesce(string_to_array(nullif(?, ''), ',')::int[], '{}'),"
                      + " supervisor_id = ?, reflection = ? where id = ? and status <> 'COMPLETED'")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.conflict(
            "completed", "This activity is signed off. Reopen it to change it.");
      }
    }
    support.log("intl.activity_saved", "student", student);
  }

  /** approve, complete (sign off) or reopen. */
  public void activityStep(UUID id, String step) {
    support.require("intl_core");
    UUID student = supervised("intl_activity", id);
    int n =
        switch (step) {
          case "approve" ->
              jdbc.sql(
                      "update intl_activity set status = 'APPROVED' where id = ? and status = 'PROPOSED'")
                  .param(id)
                  .update();
          case "complete" ->
              jdbc.sql(
                      "update intl_activity set status = 'COMPLETED', signed_off_by = ?, signed_off_at = now() where id = ? and status = 'APPROVED'"
                          + " and reflection is not null and cardinality(outcomes) > 0")
                  .params(me(), id)
                  .update();
          case "reopen" -> {
            support.coordinatorOnly();
            yield jdbc.sql(
                    "update intl_activity set status = 'APPROVED', signed_off_by = null, signed_off_at = null where id = ? and status = 'COMPLETED'")
                .param(id)
                .update();
          }
          default -> throw ApiException.notFound("Action");
        };
    if (n == 0) {
      throw ApiException.conflict(
          "wrong_step",
          step.equals("complete")
              ? "Sign-off needs an approved activity with a reflection and a learning outcome."
              : "This activity is not at that step.");
    }
    support.log("intl.activity_" + step, "student", student);
  }

  /** A reflection written by the learner on the family's phone. */
  void reflect(UUID student, UUID activity, String reflection) {
    if (jdbc.sql(
                "update intl_activity set reflection = ? where id = ? and student_id = ? and status <> 'COMPLETED'")
            .params(Inputs.req(reflection, 1500, "Reflection"), activity, student)
            .update()
        == 0) {
      throw ApiException.conflict("completed", "This activity can no longer be changed.");
    }
    support.log("intl.reflection", "student", student);
  }
}
