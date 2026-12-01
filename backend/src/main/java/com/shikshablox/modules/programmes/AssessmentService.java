package com.shikshablox.modules.programmes;

import static com.shikshablox.modules.programmes.ProgrammeSupport.me;
import static com.shikshablox.modules.programmes.ProgrammeSupport.org;

import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Criterion judgements, term results, predicted grades, the diploma core and the transcript. */
@Service
public class AssessmentService {

  public record Judgement(
      UUID id,
      String title,
      LocalDate assessedOn,
      Integer a,
      Integer b,
      Integer c,
      Integer d,
      String comment,
      String by,
      boolean mine) {}

  public record JudgementInput(
      String title,
      LocalDate assessedOn,
      Integer a,
      Integer b,
      Integer c,
      Integer d,
      String comment) {}

  public record Result(
      UUID id,
      String term,
      Integer a,
      Integer b,
      Integer c,
      Integer d,
      String grade,
      String comment,
      String status) {}

  public record ResultInput(
      String term, Integer a, Integer b, Integer c, Integer d, String grade, String comment) {}

  public record Prediction(
      UUID id,
      String grade,
      String rationale,
      String status,
      String proposedBy,
      Instant proposedAt,
      String decisionNote,
      boolean mine) {}

  /** One learner on one course, with everything recorded on it. */
  public record Row(
      UUID enrolmentId,
      UUID studentId,
      String student,
      UUID courseId,
      String course,
      String grading,
      List<String> criteria,
      String level,
      List<Judgement> judgements,
      List<Result> results,
      List<Prediction> predictions,
      List<Integer> suggested) {}

  public record Profile(
      ProgrammeService.Learner learner,
      String tokGrade,
      String eeGrade,
      boolean casMet,
      List<Row> courses,
      GradeRules.Diploma diploma,
      List<WorkService.Project> projects,
      List<WorkService.Activity> activities) {}

  public record TranscriptLine(
      String course,
      String level,
      String term,
      String grade,
      BigDecimal credits,
      boolean weighted,
      String comment) {}

  public record Transcript(
      String school,
      String schoolProfile,
      ProgrammeService.Learner learner,
      LocalDate dateOfBirth,
      String admissionNo,
      List<TranscriptLine> results,
      List<TranscriptLine> predictions,
      GradeRules.Gpa gpa,
      List<WorkService.Project> projects,
      long serviceCompleted,
      LocalDate issuedOn) {}

  private static final Set<String> CORE = Set.of("A", "B", "C", "D", "E");

  private final JdbcClient jdbc;
  private final ProgrammeSupport support;
  private final ProgrammeService programmes;
  private final WorkService work;

  AssessmentService(
      JdbcClient jdbc, ProgrammeSupport support, ProgrammeService programmes, WorkService work) {
    this.jdbc = jdbc;
    this.support = support;
    this.programmes = programmes;
    this.work = work;
  }

  private static Integer num(ResultSet rs, int column) throws SQLException {
    int v = rs.getInt(column);
    return rs.wasNull() ? null : v;
  }

  private List<Judgement> judgements(UUID enrolment) {
    UUID me = me();
    return jdbc.sql(
            "select j.id, j.title, j.assessed_on, j.a, j.b, j.c, j.d, j.comment, u.display_name, j.recorded_by from intl_judgement j left join app_user u on u.id = j.recorded_by"
                + " where j.enrolment_id = ? order by j.assessed_on desc, j.recorded_at desc")
        .param(enrolment)
        .query((rs, i) -> {
          UUID by = rs.getObject(10, UUID.class);
          return new Judgement(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getDate(3).toLocalDate(),
              num(rs, 4),
              num(rs, 5),
              num(rs, 6),
              num(rs, 7),
              rs.getString(8),
              rs.getString(9),
              by != null && by.equals(me));
        })
        .list();
  }

  private List<Result> results(UUID enrolment) {
    return jdbc.sql(
            "select id, term, a, b, c, d, grade, comment, status from intl_result where enrolment_id = ? order by term")
        .param(enrolment)
        .query((rs, i) ->
            new Result(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                num(rs, 3),
                num(rs, 4),
                num(rs, 5),
                num(rs, 6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9)))
        .list();
  }

  private List<Prediction> predictions(UUID enrolment) {
    UUID me = me();
    return jdbc.sql(
            "select p.id, p.grade, p.rationale, p.status, u.display_name, p.proposed_at, p.decision_note, p.proposed_by from intl_prediction p left join app_user u on u.id = p.proposed_by"
                + " where p.enrolment_id = ? order by p.proposed_at desc")
        .param(enrolment)
        .query((rs, i) -> {
          UUID by = rs.getObject(8, UUID.class);
          return new Prediction(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getTimestamp(6).toInstant(),
              rs.getString(7),
              by != null && by.equals(me));
        })
        .list();
  }

  private List<Row> rows(String condition, Map<String, Object> params) {
    record Base(
        UUID enrolment,
        UUID student,
        String name,
        UUID course,
        String title,
        String grading,
        String criteria,
        String level) {}
    List<Base> bases =
        jdbc.sql(
                "select e.id, e.student_id, s.name, c.id, c.name, c.grading, c.criteria, e.level from intl_enrolment e join student s on s.id = e.student_id join intl_course c on c.id = e.course_id"
                    + condition
                    + " order by c.name, s.name")
            .params(params)
            .query((rs, i) ->
                new Base(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getString(3),
                    rs.getObject(4, UUID.class),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getString(7),
                    rs.getString(8)))
            .list();
    return bases.stream()
        .map(b -> {
          List<Judgement> marks = judgements(b.enrolment());
          List<Integer> suggested = new ArrayList<>();
          if (b.grading().equals("CRITERIA")) {
            suggested.add(GradeRules.suggest(marks.stream().map(Judgement::a).toList()));
            suggested.add(GradeRules.suggest(marks.stream().map(Judgement::b).toList()));
            suggested.add(GradeRules.suggest(marks.stream().map(Judgement::c).toList()));
            suggested.add(GradeRules.suggest(marks.stream().map(Judgement::d).toList()));
          }
          return new Row(
              b.enrolment(),
              b.student(),
              b.name(),
              b.course(),
              b.title(),
              b.grading(),
              ProgrammeService.criteriaNames(b.criteria()),
              b.level(),
              marks,
              results(b.enrolment()),
              predictions(b.enrolment()),
              suggested);
        })
        .toList();
  }

  /** A course with every learner on it, for its teacher or the coordinator. */
  public List<Row> course(UUID course) {
    support.require("intl_assessment");
    if (programmes.courses().stream().noneMatch(c -> c.id().equals(course))) {
      throw ApiException.notFound("Course");
    }
    return rows(" where c.id = :id", Map.of("id", course));
  }

  /**
   * A learner's record. A teacher sees only the courses they teach and the work they supervise; the
   * diploma check is the coordinator's.
   */
  public Profile profile(UUID student) {
    support.require("intl_assessment");
    var learner = programmes.learners(Inputs.need(student, "Student"));
    if (learner.isEmpty() || !support.involved(student)) {
      throw ApiException.notFound("Student");
    }
    boolean all = ProgrammeSupport.coordinator();
    List<Row> courses =
        all
            ? rows(" where e.student_id = :s", Map.of("s", student))
            : rows(
                " where e.student_id = :s and c.teacher_id = :me",
                Map.of("s", student, "me", me()));
    record Core(String tok, String ee, boolean cas) {}
    Core core =
        jdbc.sql("select tok_grade, ee_grade, cas_met from intl_student where student_id = ?")
            .param(student)
            .query((rs, i) -> new Core(rs.getString(1), rs.getString(2), rs.getBoolean(3)))
            .single();
    GradeRules.Diploma diploma = null;
    if (all && learner.get(0).programme().equals("DP")) {
      diploma =
          GradeRules.diploma(
              courses.stream()
                  .map(r ->
                      new GradeRules.Subject(
                          r.level(),
                          r.predictions().stream()
                              .filter(p -> p.status().equals("APPROVED"))
                              .map(Prediction::grade)
                              .findFirst()
                              .orElse(null)))
                  .toList(),
              core.tok(),
              core.ee(),
              core.cas());
    }
    return new Profile(
        learner.get(0),
        all ? core.tok() : null,
        all ? core.ee() : null,
        core.cas(),
        courses,
        diploma,
        work.projects(student),
        work.activities(student));
  }

  private static Integer level(Integer v) {
    return v == null ? null : Inputs.between(v, 0, 8, "A criterion level");
  }

  public void judge(UUID enrolment, JudgementInput in) {
    support.require("intl_assessment");
    var course = support.assessed(enrolment);
    if (!course.grading().equals("CRITERIA")) {
      throw ApiException.conflict("not_criteria", "This course is not assessed by criteria.");
    }
    if (in.a() == null && in.b() == null && in.c() == null && in.d() == null) {
      throw ApiException.badRequest("missing_field", "Give a level for at least one criterion.");
    }
    LocalDate on = in.assessedOn() == null ? Inputs.today() : in.assessedOn();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    jdbc.sql(
            "insert into intl_judgement (organization_id, enrolment_id, title, assessed_on, a, b, c, d, comment, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            org(),
            enrolment,
            Inputs.req(in.title(), 160, "Task"),
            Date.valueOf(on),
            level(in.a()),
            level(in.b()),
            level(in.c()),
            level(in.d()),
            Inputs.opt(in.comment(), 1000, "Comment"),
            me())
        .update();
    support.log("intl.judged", "intl_enrolment", enrolment);
  }

  /** Removes a judgement entered by mistake: the writer's own, or any by the coordinator. */
  public void removeJudgement(UUID id) {
    support.require("intl_assessment");
    UUID enrolment =
        jdbc.sql("select enrolment_id from intl_judgement where id = ?")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Judgement"));
    support.assessed(enrolment);
    if (jdbc.sql("delete from intl_judgement where id = :id and (:all or recorded_by = :me)")
            .param("id", id)
            .param("all", ProgrammeSupport.coordinator())
            .param("me", me())
            .update()
        == 0) {
      throw ApiException.notFound("Judgement");
    }
    support.log("intl.judgement_removed", "intl_enrolment", enrolment);
  }

  public void saveResult(UUID enrolment, ResultInput in) {
    support.require("intl_assessment");
    var course = support.assessed(enrolment);
    String term = Inputs.req(in.term(), 60, "Term");
    Integer a = null;
    Integer b = null;
    Integer c = null;
    Integer d = null;
    String grade = Inputs.opt(in.grade(), 4, "Grade");
    String comment = Inputs.opt(in.comment(), 2000, "Comment");
    switch (course.grading()) {
      case "CRITERIA" -> {
        a = level(Inputs.need(in.a(), "Criterion A"));
        b = level(Inputs.need(in.b(), "Criterion B"));
        c = level(Inputs.need(in.c(), "Criterion C"));
        d = level(Inputs.need(in.d(), "Criterion D"));
        grade = GradeRules.criteriaGrade(ProgrammeService.numbers(course.boundaries()), a, b, c, d);
      }
      case "NARRATIVE" -> {
        grade = null;
        Inputs.need(comment, "Comment");
      }
      default -> grade = grade(course.grading(), grade);
    }
    int n =
        jdbc.sql(
                "insert into intl_result (organization_id, enrolment_id, term, a, b, c, d, grade, comment, entered_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                    + " on conflict (enrolment_id, term) do update set a = excluded.a, b = excluded.b, c = excluded.c, d = excluded.d, grade = excluded.grade,"
                    + " comment = excluded.comment, entered_by = excluded.entered_by where intl_result.status = 'DRAFT'")
            .params(org(), enrolment, term, a, b, c, d, grade, comment, me())
            .update();
    if (n == 0) {
      throw ApiException.conflict(
          "approved", "This result is approved. Ask the coordinator to reopen it.");
    }
    support.log("intl.result_saved", "intl_enrolment", enrolment);
  }

  private static String grade(String grading, String value) {
    String g = value == null ? null : value.toUpperCase(java.util.Locale.ROOT);
    if (!GradeRules.valid(grading, g)) {
      throw ApiException.badRequest("invalid_value", "That grade does not belong to this course.");
    }
    return g;
  }

  public void decideResult(UUID id, boolean approve) {
    support.require("intl_assessment");
    support.coordinatorOnly();
    int n =
        approve
            ? jdbc.sql(
                    "update intl_result set status = 'APPROVED', approved_by = ?, approved_at = now() where id = ? and status = 'DRAFT'")
                .params(me(), id)
                .update()
            : jdbc.sql(
                    "update intl_result set status = 'DRAFT', approved_by = null, approved_at = null where id = ? and status = 'APPROVED'")
                .param(id)
                .update();
    if (n == 0) {
      throw ApiException.conflict("wrong_step", "This result is not at that step.");
    }
    support.log(approve ? "intl.result_approved" : "intl.result_reopened", "intl_result", id);
  }

  public void predict(UUID enrolment, String grade, String rationale) {
    support.require("intl_predictions");
    var course = support.assessed(enrolment);
    if (course.grading().equals("NARRATIVE")) {
      throw ApiException.conflict("no_grade", "This course has no grades to predict.");
    }
    try {
      jdbc.sql(
              "insert into intl_prediction (organization_id, enrolment_id, grade, rationale, proposed_by) values (?, ?, ?, ?, ?)")
          .params(
              org(),
              enrolment,
              grade(course.grading(), Inputs.req(grade, 4, "Grade")),
              Inputs.req(rationale, 1000, "Reason"),
              me())
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("open", "A predicted grade is already waiting for approval.");
    }
    support.log("intl.predicted", "intl_enrolment", enrolment);
  }

  /** Approval is a second pair of eyes: never the person who proposed the grade. */
  public void decidePrediction(UUID id, boolean approve, String note) {
    support.require("intl_predictions");
    support.coordinatorOnly();
    record Open(UUID proposer) {}
    Open open =
        jdbc.sql("select proposed_by from intl_prediction where id = ? and status = 'PROPOSED'")
            .param(id)
            .query((rs, i) -> new Open(rs.getObject(1, UUID.class)))
            .optional()
            .orElseThrow(
                () -> ApiException.conflict("closed", "This grade is not waiting for a decision."));
    if (open.proposer() != null && open.proposer().equals(me())) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "own_proposal",
          "Someone else must decide a predicted grade you proposed.");
    }
    String why = Inputs.opt(note, 500, "Note");
    if (!approve) {
      Inputs.need(why, "Reason for returning it");
    }
    int n =
        jdbc.sql(
                "update intl_prediction set status = ?, decision_note = ?, decided_by = ?, decided_at = now() where id = ? and status = 'PROPOSED'")
            .params(approve ? "APPROVED" : "RETURNED", why, me(), id)
            .update();
    if (n == 0) {
      throw ApiException.conflict("closed", "This grade is not waiting for a decision.");
    }
    support.log(
        approve ? "intl.prediction_approved" : "intl.prediction_returned", "intl_prediction", id);
  }

  public void core(UUID student, String tok, String ee, boolean casMet) {
    support.require("intl_core");
    support.coordinatorOnly();
    String t = tok == null || tok.isBlank() ? null : Inputs.oneOf(tok, CORE, "grade");
    String x = ee == null || ee.isBlank() ? null : Inputs.oneOf(ee, CORE, "grade");
    if (jdbc.sql(
                "update intl_student set tok_grade = ?, ee_grade = ?, cas_met = ? where student_id = ?")
            .params(t, x, casMet, student)
            .update()
        == 0) {
      throw ApiException.notFound("Student");
    }
    support.log("intl.core_saved", "student", student);
  }

  /** The school's own record of approved grades, to print. */
  public Transcript transcript(UUID student) {
    support.require("intl_transcript");
    support.coordinatorOnly();
    var learner = programmes.learners(student);
    if (learner.isEmpty()) {
      throw ApiException.notFound("Student");
    }
    List<TranscriptLine> results =
        lines(
            "select c.name, e.level, r.term, r.grade, c.credits, c.weighted, r.comment from intl_result r join intl_enrolment e on e.id = r.enrolment_id join intl_course c on c.id = e.course_id"
                + " where e.student_id = ? and r.status = 'APPROVED' order by r.term, c.name",
            student);
    List<TranscriptLine> predictions =
        lines(
            "select distinct on (c.name, e.id) c.name, e.level, null, p.grade, c.credits, c.weighted, null from intl_prediction p join intl_enrolment e on e.id = p.enrolment_id join intl_course c on c.id = e.course_id"
                + " where e.student_id = ? and p.status = 'APPROVED' order by c.name, e.id, p.proposed_at desc",
            student);
    record Who(String school, LocalDate born, String number) {}
    Who who =
        jdbc.sql(
                "select o.name, s.date_of_birth, s.admission_no from student s join organization o on o.id = s.organization_id where s.id = ?")
            .param(student)
            .query((rs, i) -> {
              Date born = rs.getDate(2);
              return new Who(
                  rs.getString(1), born == null ? null : born.toLocalDate(), rs.getString(3));
            })
            .single();
    support.log("intl.transcript_opened", "student", student);
    return new Transcript(
        who.school(),
        programmes.settings().schoolProfile(),
        learner.get(0),
        who.born(),
        who.number(),
        results,
        predictions,
        GradeRules.gpa(
            results.stream()
                .map(l -> new GradeRules.Mark(l.credits(), l.weighted(), l.grade()))
                .toList()),
        work.projects(student),
        work.activities(student).stream().filter(x -> x.status().equals("COMPLETED")).count(),
        Inputs.today());
  }

  private List<TranscriptLine> lines(String sql, UUID student) {
    return jdbc.sql(sql)
        .param(student)
        .query((rs, i) ->
            new TranscriptLine(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getBigDecimal(5),
                rs.getBoolean(6),
                rs.getString(7)))
        .list();
  }
}
