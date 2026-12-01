package com.shikshablox.modules.programmes;

import static com.shikshablox.modules.programmes.ProgrammeSupport.me;
import static com.shikshablox.modules.programmes.ProgrammeSupport.org;

import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Courses, the learners in each programme and the school's settings. */
@Service
public class ProgrammeService {

  public record Settings(String schoolProfile, boolean sharePredictions) {}

  public record Course(
      UUID id,
      String programme,
      String name,
      String grading,
      List<String> criteria,
      List<Integer> boundaries,
      BigDecimal credits,
      boolean weighted,
      UUID teacherId,
      String teacher,
      boolean active,
      boolean mine,
      long students) {}

  public record CourseInput(
      String programme,
      String name,
      String grading,
      String criteria,
      String boundaries,
      BigDecimal credits,
      boolean weighted,
      UUID teacherId,
      boolean active) {}

  public record Learner(
      UUID studentId, String name, String classLabel, String programme, String session) {}

  public record Person(UUID id, String name) {}

  /** Something waiting for the coordinator. */
  public record Waiting(
      String kind,
      UUID id,
      UUID studentId,
      String student,
      String course,
      String term,
      String grade,
      String detail,
      String by) {}

  public record Home(
      boolean coordinator,
      Settings settings,
      List<Course> courses,
      List<Learner> students,
      List<Person> teachers,
      List<Waiting> waiting) {}

  private static final Set<String> GRADINGS =
      Set.of("CRITERIA", "SEVEN", "LETTER", "NINE", "FIVE", "GPA", "NARRATIVE");

  private final JdbcClient jdbc;
  private final ProgrammeSupport support;

  ProgrammeService(JdbcClient jdbc, ProgrammeSupport support) {
    this.jdbc = jdbc;
    this.support = support;
  }

  public Settings settings() {
    return jdbc.sql("select school_profile, share_predictions from intl_settings")
        .query((rs, i) -> new Settings(rs.getString(1), rs.getBoolean(2)))
        .optional()
        .orElse(new Settings(null, false));
  }

  static List<String> criteriaNames(String text) {
    return text == null
        ? List.of()
        : Arrays.stream(text.split("\\r?\\n")).map(String::trim).filter(s -> !s.isEmpty()).toList();
  }

  static List<Integer> numbers(String text) {
    return text == null || text.isBlank()
        ? List.of()
        : Arrays.stream(text.split(",")).map(s -> Integer.valueOf(s.trim())).toList();
  }

  /** Courses: all for the coordinator, one's own for a teacher. */
  public List<Course> courses() {
    support.require("intl_assessment");
    boolean all = ProgrammeSupport.coordinator();
    UUID me = me();
    return jdbc
        .sql(
            "select c.id, c.programme, c.name, c.grading, c.criteria, array_to_string(c.boundaries, ','), c.credits, c.weighted, c.teacher_id, u.display_name, c.active,"
                + " (select count(*) from intl_enrolment e where e.course_id = c.id) from intl_course c left join app_user u on u.id = c.teacher_id order by c.programme, c.name")
        .query((rs, i) -> {
          UUID teacher = rs.getObject(9, UUID.class);
          return new Course(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              criteriaNames(rs.getString(5)),
              numbers(rs.getString(6)),
              rs.getBigDecimal(7),
              rs.getBoolean(8),
              teacher,
              rs.getString(10),
              rs.getBoolean(11),
              teacher != null && teacher.equals(me),
              rs.getLong(12));
        })
        .list()
        .stream()
        .filter(c -> all || c.mine())
        .toList();
  }

  List<Learner> learners(UUID only) {
    return jdbc.sql(
            "select st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", p.programme, p.session from intl_student p join student st on st.id = p.student_id"
                + Inputs.CURRENT_CLASS
                + " where (cast(:only as uuid) is null or st.id = :only) order by p.programme, st.name")
        .param("only", only)
        .query((rs, i) ->
            new Learner(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5)))
        .list();
  }

  /** Staff who can teach or supervise. */
  List<Person> teachers() {
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role in ('TEACHER', 'EXAM_CELL', 'PROGRAMME_COORDINATOR', 'SCHOOL_ADMIN') order by u.display_name")
        .param(org())
        .query((rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  void checkPerson(UUID id) {
    if (id != null && teachers().stream().noneMatch(p -> p.id().equals(id))) {
      throw ApiException.badRequest("invalid_value", "Choose a member of staff from the list.");
    }
  }

  private List<Waiting> waiting() {
    return jdbc.sql(
            "select x.kind, x.id, e.student_id, s.name, c.name, x.term, x.grade, x.detail, u.display_name from ("
                + " select 'result' as kind, id, enrolment_id, term, grade, comment as detail, entered_by as by_user from intl_result where status = 'DRAFT'"
                + " union all select 'prediction', id, enrolment_id, null, grade, rationale, proposed_by from intl_prediction where status = 'PROPOSED') x"
                + " join intl_enrolment e on e.id = x.enrolment_id join student s on s.id = e.student_id join intl_course c on c.id = e.course_id"
                + " left join app_user u on u.id = x.by_user order by x.kind, s.name limit 500")
        .query((rs, i) ->
            new Waiting(
                rs.getString(1),
                rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9)))
        .list();
  }

  public Home home() {
    support.require("intl_assessment");
    boolean all = ProgrammeSupport.coordinator();
    return new Home(
        all,
        settings(),
        courses(),
        learners(null).stream().filter(l -> all || support.involved(l.studentId())).toList(),
        all ? teachers() : List.of(),
        all ? waiting() : List.of());
  }

  public void saveSettings(Settings in) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    jdbc.sql(
            "insert into intl_settings (organization_id, school_profile, share_predictions) values (?, ?, ?)"
                + " on conflict (organization_id) do update set school_profile = excluded.school_profile, share_predictions = excluded.share_predictions")
        .params(
            org(), Inputs.opt(in.schoolProfile(), 4000, "School profile"), in.sharePredictions())
        .update();
    support.log("intl.settings", "intl_settings", "school");
  }

  public UUID saveCourse(UUID id, CourseInput in) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    String grading = Inputs.oneOf(in.grading(), GRADINGS, "grading model");
    String criteria = null;
    String boundaries = null;
    if (grading.equals("CRITERIA")) {
      List<String> names = criteriaNames(Inputs.req(in.criteria(), 400, "Criteria"));
      if (names.size() != 4) {
        throw ApiException.badRequest("invalid_value", "Name four criteria, one on each line.");
      }
      criteria = String.join("\n", names);
      boundaries = boundaries(in.boundaries());
    }
    checkPerson(in.teacherId());
    BigDecimal credits = in.credits() == null ? BigDecimal.ZERO : in.credits();
    if (credits.signum() < 0 || credits.compareTo(new BigDecimal("40")) > 0) {
      throw ApiException.badRequest("invalid_value", "Credits must be from 0 to 40.");
    }
    Object[] values = {
      Inputs.oneOf(in.programme(), ProgrammeSupport.PROGRAMMES, "programme"),
      Inputs.req(in.name(), 120, "Name"),
      grading,
      criteria,
      boundaries,
      credits,
      in.weighted(),
      in.teacherId(),
      in.active()
    };
    try {
      if (id == null) {
        id =
            jdbc.sql(
                    "insert into intl_course (programme, name, grading, criteria, boundaries, credits, weighted, teacher_id, active, organization_id)"
                        + " values (?, ?, ?, ?, string_to_array(?, ',')::int[], ?, ?, ?, ?, ?) returning id")
                .params(values)
                .param(org())
                .query(UUID.class)
                .single();
      } else {
        var before =
            jdbc.sql(
                    "select grading, programme, exists (select 1 from intl_enrolment e where e.course_id = c.id) from intl_course c where id = ?")
                .param(id)
                .query(
                    (rs, i) -> Map.entry(rs.getString(1) + "/" + rs.getString(2), rs.getBoolean(3)))
                .optional()
                .orElseThrow(() -> ApiException.notFound("Course"));
        if (before.getValue() && !before.getKey().equals(grading + "/" + values[0])) {
          throw ApiException.conflict(
              "in_use", "Students take this course: its programme and grading stay as they are.");
        }
        jdbc.sql(
                "update intl_course set programme = ?, name = ?, grading = ?, criteria = ?, boundaries = string_to_array(?, ',')::int[], credits = ?, weighted = ?, teacher_id = ?, active = ? where id = ?")
            .params(values)
            .param(id)
            .update();
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "This programme already has a course of that name.");
    }
    support.log("intl.course_saved", "intl_course", id);
    return id;
  }

  /** Seven rising totals between 1 and 32; the usual ones when left empty. */
  static String boundaries(String text) {
    List<Integer> mins;
    try {
      mins = text == null || text.isBlank() ? GradeRules.DEFAULT_BOUNDARIES : numbers(text);
    } catch (NumberFormatException e) {
      throw ApiException.badRequest("invalid_value", "Boundaries are numbers separated by commas.");
    }
    boolean rising = mins.size() == 7 && mins.get(0) >= 1 && mins.get(6) <= 32;
    for (int i = 1; rising && i < mins.size(); i++) {
      rising = mins.get(i) > mins.get(i - 1);
    }
    if (!rising) {
      throw ApiException.badRequest(
          "invalid_value", "Give seven rising totals from 1 to 32, for grades 1 to 7.");
    }
    List<String> out = new ArrayList<>();
    mins.forEach(m -> out.add(String.valueOf(m)));
    return String.join(",", out);
  }

  public void enrol(UUID student, String programme, String session) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    String p = Inputs.oneOf(programme, ProgrammeSupport.PROGRAMMES, "programme");
    if (jdbc.sql("select count(*) from student where id = ? and status = 'ENROLLED'")
            .param(Inputs.need(student, "Student"))
            .query(Long.class)
            .single()
        == 0) {
      throw ApiException.notFound("Student");
    }
    String current =
        jdbc.sql("select programme from intl_student where student_id = ?")
            .param(student)
            .query(String.class)
            .optional()
            .orElse(null);
    if (current != null && !current.equals(p) && courseCount(student) > 0) {
      throw ApiException.conflict(
          "has_courses", "Remove the student's courses before changing the programme.");
    }
    jdbc.sql(
            "insert into intl_student (student_id, organization_id, programme, session, enrolled_on) values (?, ?, ?, ?, ?)"
                + " on conflict (student_id) do update set programme = excluded.programme, session = excluded.session")
        .params(student, org(), p, Inputs.opt(session, 40, "Session"), Inputs.today())
        .update();
    support.log("intl.enrolled", "student", student, Map.of("programme", p));
  }

  private long courseCount(UUID student) {
    return jdbc.sql("select count(*) from intl_enrolment where student_id = ?")
        .param(student)
        .query(Long.class)
        .single();
  }

  /** Takes a learner out of the programme record; not once there are approved grades. */
  public void leave(UUID student) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    if (jdbc.sql(
            "select exists (select 1 from intl_enrolment e where e.student_id = :s and (exists (select 1 from intl_prediction p where p.enrolment_id = e.id)"
                + " or exists (select 1 from intl_result r where r.enrolment_id = e.id and r.status = 'APPROVED')))")
        .param("s", student)
        .query(Boolean.class)
        .single()) {
      throw ApiException.conflict(
          "has_grades", "This student has predicted or approved grades; the record is kept.");
    }
    if (jdbc.sql("delete from intl_student where student_id = ?").param(student).update() == 0) {
      throw ApiException.notFound("Student");
    }
    support.log("intl.left", "student", student);
  }

  public void addCourse(UUID student, UUID course, String level) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    var facts =
        jdbc.sql(
                "select c.programme from intl_course c join intl_student s on s.programme = c.programme where c.id = ? and s.student_id = ? and c.active")
            .params(Inputs.need(course, "Course"), student)
            .query(String.class)
            .optional()
            .orElseThrow(() ->
                ApiException.badRequest(
                    "wrong_programme", "Choose a course of the student's programme."));
    String lv = null;
    if (facts.equals("DP")) {
      lv = Inputs.oneOf(level, Set.of("HL", "SL"), "level");
    }
    try {
      jdbc.sql(
              "insert into intl_enrolment (organization_id, student_id, course_id, level) values (?, ?, ?, ?)")
          .params(org(), student, course, lv)
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "The student already takes this course.");
    }
    support.log("intl.course_added", "student", student);
  }

  public void removeCourse(UUID enrolment) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    if (jdbc.sql(
            "select exists (select 1 from intl_judgement where enrolment_id = :e) or exists (select 1 from intl_result where enrolment_id = :e)"
                + " or exists (select 1 from intl_prediction where enrolment_id = :e)")
        .param("e", enrolment)
        .query(Boolean.class)
        .single()) {
      throw ApiException.conflict("has_marks", "This course has marks; it stays on the record.");
    }
    if (jdbc.sql("delete from intl_enrolment where id = ?").param(enrolment).update() == 0) {
      throw ApiException.notFound("Course");
    }
    support.log("intl.course_removed", "intl_enrolment", enrolment);
  }
}
