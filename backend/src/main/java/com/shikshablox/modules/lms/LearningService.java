package com.shikshablox.modules.lms;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Course spaces, lessons, quizzes and progress. */
@Service
public class LearningService {

  static final String MODULE = "LMS";

  public record Course(
      UUID id,
      UUID sectionId,
      String classLabel,
      String subject,
      String title,
      String description,
      String teacher,
      boolean published,
      long lessons,
      long quizzes,
      long learners,
      boolean mine) {}

  public record CourseInput(
      UUID sectionId, String subject, String title, String description, Boolean published) {}

  public record Lesson(
      UUID id,
      int position,
      String kind,
      String title,
      String body,
      String link,
      Instant liveAt,
      boolean published,
      long done) {}

  public record LessonInput(
      String kind,
      String title,
      String body,
      String link,
      LocalDateTime liveAt,
      Boolean published) {}

  public record Question(
      UUID id, String prompt, List<String> choices, Integer correct, int points) {}

  public record Quiz(
      UUID id,
      String title,
      String instructions,
      Instant closesAt,
      int attempts,
      boolean published,
      long attempted,
      List<Question> questions) {}

  public record QuizInput(
      String title,
      String instructions,
      LocalDateTime closesAt,
      Integer attempts,
      Boolean published) {}

  public record QuestionInput(
      String prompt, List<String> choices, Integer correct, Integer points) {}

  public record Progress(
      UUID studentId, String name, long lessonsDone, Integer quizScore, Integer quizOutOf) {}

  public record Detail(
      Course course, List<Lesson> lessons, List<Quiz> quizzes, List<Progress> progress) {}

  public record Overview(boolean manager, List<Course> courses) {}

  private static final Set<String> KINDS = Set.of("READING", "VIDEO", "LIVE", "RECORDING");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  LearningService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static boolean manager() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("lms:manage"));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private List<Course> courses(String where, Map<String, Object> params) {
    UUID me = me();
    boolean manager = manager();
    return jdbc.sql(
            "select k.id, c.id, c.grade || ' ' || c.section, k.subject, k.title, k.description, u.display_name, k.published,"
                + " (select count(*) from lms_lesson l where l.course_id = k.id),"
                + " (select count(*) from lms_quiz q where q.course_id = k.id),"
                + " (select count(*) from student_enrolment e join student s on s.id = e.student_id where e.class_section_id = c.id and s.status = 'ENROLLED'),"
                + " k.teacher_user_id"
                + " from lms_course k join class_section c on c.id = k.class_section_id"
                + " left join app_user u on u.id = k.teacher_user_id"
                + where
                + " order by c.grade_order, c.section, k.subject, k.title")
        .params(params)
        .query((rs, i) ->
            new Course(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getBoolean(8),
                rs.getLong(9),
                rs.getLong(10),
                rs.getLong(11),
                manager || (me != null && me.equals(rs.getObject(12, UUID.class)))))
        .list();
  }

  /** Teachers see their own course spaces; managers see all. */
  public Overview overview() {
    require();
    return new Overview(manager(), courses("", Map.of()).stream().filter(Course::mine).toList());
  }

  private Course own(UUID id) {
    require();
    Course c =
        courses(" where k.id = :id", Map.of("id", id)).stream()
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Course"));
    if (!c.mine()) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "not_allowed", "This course belongs to another teacher.");
    }
    return c;
  }

  public Detail save(UUID id, CourseInput in) {
    require();
    Course old = id == null ? null : own(id);
    String subject = Inputs.req(in.subject(), 60, "Subject");
    String title = Inputs.req(in.title(), 120, "Title");
    String description = Inputs.opt(in.description(), 1000, "Description");
    boolean published = Boolean.TRUE.equals(in.published());
    UUID saved = id == null ? UUID.randomUUID() : id;
    if (old == null) {
      UUID section = Inputs.need(in.sectionId(), "Class");
      if (jdbc.sql("select count(*) from class_section where id = ?")
              .param(section)
              .query(Long.class)
              .single()
          == 0) {
        throw ApiException.notFound("Class");
      }
      jdbc.sql(
              "insert into lms_course (id, organization_id, class_section_id, subject, title, description, teacher_user_id, published) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              saved,
              TenantContext.requireOrganizationId(),
              section,
              subject,
              title,
              description,
              me(),
              published)
          .update();
    } else {
      jdbc.sql(
              "update lms_course set subject = ?, title = ?, description = ?, published = ? where id = ?")
          .params(subject, title, description, published, saved)
          .update();
    }
    audit.record("lms.course_saved", "lms_course", saved.toString(), null, null);
    return view(saved);
  }

  public void delete(UUID id) {
    own(id);
    long attempts =
        jdbc.sql(
                "select count(*) from lms_attempt a join lms_quiz q on q.id = a.quiz_id where q.course_id = ?")
            .param(id)
            .query(Long.class)
            .single();
    if (attempts > 0) {
      throw ApiException.conflict(
          "has_attempts", "Learners have taken quizzes here. Unpublish the course instead.");
    }
    jdbc.sql("delete from lms_course where id = ?").param(id).update();
    audit.record("lms.course_removed", "lms_course", id.toString(), null, null);
  }

  // ------------------------------------------------------------------ lessons

  private List<Lesson> lessons(UUID course) {
    return jdbc.sql(
            "select l.id, l.position, l.kind, l.title, l.body, l.link, l.live_at, l.published,"
                + " (select count(*) from lms_progress p where p.lesson_id = l.id) from lms_lesson l where l.course_id = ? order by l.position")
        .param(course)
        .query((rs, i) -> {
          Timestamp live = rs.getTimestamp(7);
          return new Lesson(
              rs.getObject(1, UUID.class),
              rs.getInt(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              live == null ? null : live.toInstant(),
              rs.getBoolean(8),
              rs.getLong(9));
        })
        .list();
  }

  static String link(String value) {
    String l = Inputs.opt(value, 500, "Link");
    if (l != null && !l.matches("https://[^\\s]+")) {
      throw ApiException.badRequest(
          "invalid_value", "A link starts with https:// and has no spaces.");
    }
    return l;
  }

  public Detail saveLesson(UUID courseId, UUID id, LessonInput in) {
    own(courseId);
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind");
    String link = link(in.link());
    if (!kind.equals("READING")) {
      Inputs.need(link, "Link");
    }
    if (kind.equals("LIVE")) {
      entitlements.requireModule(MODULE);
      Inputs.need(in.liveAt(), "Date and time of the live class");
    }
    String title = Inputs.req(in.title(), 120, "Title");
    String body = Inputs.opt(in.body(), 5000, "Text");
    Timestamp live =
        kind.equals("LIVE") ? Timestamp.from(in.liveAt().atZone(Inputs.IST).toInstant()) : null;
    boolean published = in.published() == null || in.published();
    if (id == null) {
      jdbc.sql(
              "insert into lms_lesson (organization_id, course_id, position, kind, title, body, link, live_at, published)"
                  + " values (?, ?, (select coalesce(max(position), 0) + 1 from lms_lesson where course_id = ?), ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              courseId,
              courseId,
              kind,
              title,
              body,
              link,
              live,
              published)
          .update();
    } else if (jdbc.sql(
                "update lms_lesson set kind = ?, title = ?, body = ?, link = ?, live_at = ?, published = ? where id = ? and course_id = ?")
            .params(kind, title, body, link, live, published, id, courseId)
            .update()
        == 0) {
      throw ApiException.notFound("Lesson");
    }
    return view(courseId);
  }

  public Detail removeLesson(UUID courseId, UUID id) {
    own(courseId);
    jdbc.sql("delete from lms_lesson where id = ? and course_id = ?").params(id, courseId).update();
    return view(courseId);
  }

  // ------------------------------------------------------------------ quizzes

  private List<Question> questions(UUID quiz, boolean withAnswers) {
    return jdbc.sql(
            "select id, prompt, choices, correct, points from lms_question where quiz_id = ? order by position")
        .param(quiz)
        .query((rs, i) ->
            new Question(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                Arrays.asList(rs.getString(3).split("\n")),
                withAnswers ? rs.getInt(4) : null,
                rs.getInt(5)))
        .list();
  }

  private List<Quiz> quizzes(String where, Object param, boolean withAnswers) {
    return jdbc
        .sql(
            "select q.id, q.title, q.instructions, q.closes_at, q.attempts, q.published,"
                + " (select count(distinct student_id) from lms_attempt a where a.quiz_id = q.id) from lms_quiz q "
                + where
                + " order by q.created_at")
        .param(param)
        .query((rs, i) -> {
          Timestamp closes = rs.getTimestamp(4);
          return new Quiz(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              closes == null ? null : closes.toInstant(),
              rs.getInt(5),
              rs.getBoolean(6),
              rs.getLong(7),
              List.of());
        })
        .list()
        .stream()
        .map(q ->
            new Quiz(
                q.id(),
                q.title(),
                q.instructions(),
                q.closesAt(),
                q.attempts(),
                q.published(),
                q.attempted(),
                questions(q.id(), withAnswers)))
        .toList();
  }

  private Quiz quiz(UUID courseId, UUID quizId) {
    return quizzes("where q.course_id = ?", courseId, true).stream()
        .filter(q -> q.id().equals(quizId))
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Quiz"));
  }

  public Detail saveQuiz(UUID courseId, UUID id, QuizInput in) {
    own(courseId);
    entitlements.requireModule(MODULE);
    Quiz old = id == null ? null : quiz(courseId, id);
    String title = Inputs.req(in.title(), 120, "Title");
    String instructions = Inputs.opt(in.instructions(), 1000, "Instructions");
    Timestamp closes =
        in.closesAt() == null ? null : Timestamp.from(in.closesAt().atZone(Inputs.IST).toInstant());
    int attempts = in.attempts() == null ? 1 : Inputs.between(in.attempts(), 1, 5, "Attempts");
    boolean published = Boolean.TRUE.equals(in.published());
    if (published && (old == null || old.questions().isEmpty())) {
      throw ApiException.conflict("no_questions", "Add questions before publishing the quiz.");
    }
    if (old == null) {
      jdbc.sql(
              "insert into lms_quiz (organization_id, course_id, title, instructions, closes_at, attempts, published) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              courseId,
              title,
              instructions,
              closes,
              attempts,
              published)
          .update();
    } else {
      jdbc.sql(
              "update lms_quiz set title = ?, instructions = ?, closes_at = ?, attempts = ?, published = ? where id = ?")
          .params(title, instructions, closes, attempts, published, id)
          .update();
    }
    return view(courseId);
  }

  public Detail addQuestion(UUID courseId, UUID quizId, QuestionInput in) {
    own(courseId);
    Quiz quiz = quiz(courseId, quizId);
    if (quiz.attempted() > 0) {
      throw locked();
    }
    if (quiz.questions().size() >= 30) {
      throw ApiException.conflict("too_many", "A quiz has at most 30 questions.");
    }
    List<String> choices = QuizRules.choices(in.choices());
    int correct = Inputs.between(in.correct(), 1, choices.size(), "The right choice");
    jdbc.sql(
            "insert into lms_question (organization_id, quiz_id, position, prompt, choices, correct, points)"
                + " values (?, ?, (select coalesce(max(position), 0) + 1 from lms_question where quiz_id = ?), ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            quizId,
            quizId,
            Inputs.req(in.prompt(), 500, "Question"),
            String.join("\n", choices),
            correct,
            in.points() == null ? 1 : Inputs.between(in.points(), 1, 20, "Points"))
        .update();
    return view(courseId);
  }

  private static ApiException locked() {
    return ApiException.conflict(
        "attempted", "Learners have answered this quiz, so its questions cannot change.");
  }

  public Detail removeQuestion(UUID courseId, UUID quizId, UUID questionId) {
    own(courseId);
    Quiz quiz = quiz(courseId, quizId);
    if (quiz.attempted() > 0) {
      throw locked();
    }
    jdbc.sql("delete from lms_question where id = ? and quiz_id = ?")
        .params(questionId, quizId)
        .update();
    if (quiz.questions().size() == 1) {
      jdbc.sql("update lms_quiz set published = false where id = ?").param(quizId).update();
    }
    return view(courseId);
  }

  private List<Progress> progress(Course course) {
    return jdbc.sql(
            "select s.id, s.name,"
                + " (select count(*) from lms_progress p join lms_lesson l on l.id = p.lesson_id where l.course_id = :course and p.student_id = s.id),"
                + " (select sum(best) from (select max(a.score) best from lms_attempt a join lms_quiz q on q.id = a.quiz_id where q.course_id = :course and a.student_id = s.id group by a.quiz_id) x),"
                + " (select sum(best) from (select max(a.out_of) best from lms_attempt a join lms_quiz q on q.id = a.quiz_id where q.course_id = :course and a.student_id = s.id group by a.quiz_id) y)"
                + " from student_enrolment e join student s on s.id = e.student_id where e.class_section_id = :section and s.status = 'ENROLLED' order by e.roll_no nulls last, s.name")
        .param("course", course.id())
        .param("section", course.sectionId())
        .query((rs, i) -> {
          int score = rs.getInt(4);
          boolean none = rs.wasNull();
          int outOf = rs.getInt(5);
          return new Progress(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getLong(3),
              none ? null : score,
              none ? null : outOf);
        })
        .list();
  }

  public Detail view(UUID id) {
    Course c = own(id);
    return new Detail(c, lessons(id), quizzes("where q.course_id = ?", id, true), progress(c));
  }

  // ------------------------------------------------------------------ for learners

  record Attempt(int number, int score, int outOf, List<Integer> answers) {}

  record LearnerQuiz(
      UUID id,
      String title,
      String instructions,
      Instant closesAt,
      boolean open,
      int attemptsLeft,
      List<Question> questions,
      List<Attempt> attempts) {}

  record LearnerLesson(
      UUID id, String kind, String title, String body, String link, Instant liveAt, boolean done) {}

  record LearnerCourse(
      UUID id,
      String subject,
      String title,
      String teacher,
      List<LearnerLesson> lessons,
      List<LearnerQuiz> quizzes) {}

  /** The published courses of the class the child is in this year. */
  private List<Course> coursesOf(UUID student) {
    return courses(
        " where k.published and k.class_section_id in (select e.class_section_id from student_enrolment e"
            + " join sis_settings y on y.current_year = e.academic_year and y.organization_id = e.organization_id where e.student_id = :student)",
        Map.of("student", student));
  }

  private List<Attempt> attempts(UUID quiz, UUID student) {
    return jdbc.sql(
            "select number, score, out_of, answers from lms_attempt where quiz_id = ? and student_id = ? order by number")
        .params(quiz, student)
        .query((rs, i) ->
            new Attempt(
                rs.getInt(1),
                rs.getInt(2),
                rs.getInt(3),
                Arrays.stream(rs.getString(4).split(","))
                    .map(Integer::valueOf)
                    .collect(Collectors.toList())))
        .list();
  }

  private LearnerQuiz forLearner(Quiz q, UUID student) {
    List<Attempt> done = attempts(q.id(), student);
    boolean past = q.closesAt() != null && Instant.now().isAfter(q.closesAt());
    boolean open = !past && done.size() < q.attempts();
    // The right answers are shown only once nothing more can be handed in.
    boolean reveal = !open && !done.isEmpty() && (past || done.size() >= q.attempts());
    return new LearnerQuiz(
        q.id(),
        q.title(),
        q.instructions(),
        q.closesAt(),
        open,
        Math.max(0, q.attempts() - done.size()),
        open || !done.isEmpty() ? questions(q.id(), reveal) : List.of(),
        done);
  }

  List<LearnerCourse> forStudent(UUID student) {
    return coursesOf(student).stream()
        .map(c -> {
          Set<UUID> done =
              Set.copyOf(
                  jdbc.sql(
                          "select p.lesson_id from lms_progress p join lms_lesson l on l.id = p.lesson_id where l.course_id = ? and p.student_id = ?")
                      .params(c.id(), student)
                      .query(UUID.class)
                      .list());
          return new LearnerCourse(
              c.id(),
              c.subject(),
              c.title(),
              c.teacher(),
              lessons(c.id()).stream()
                  .filter(Lesson::published)
                  .map(l ->
                      new LearnerLesson(
                          l.id(),
                          l.kind(),
                          l.title(),
                          l.body(),
                          l.link(),
                          l.liveAt(),
                          done.contains(l.id())))
                  .toList(),
              quizzes("where q.published and q.course_id = ?", c.id(), false).stream()
                  .map(q -> forLearner(q, student))
                  .toList());
        })
        .toList();
  }

  void done(UUID student, UUID lessonId, boolean done) {
    boolean visible =
        forStudent(student).stream()
            .anyMatch(c -> c.lessons().stream().anyMatch(l -> l.id().equals(lessonId)));
    if (!visible) {
      throw ApiException.notFound("Lesson");
    }
    if (done) {
      jdbc.sql(
              "insert into lms_progress (organization_id, lesson_id, student_id) values (?, ?, ?) on conflict do nothing")
          .params(TenantContext.requireOrganizationId(), lessonId, student)
          .update();
    } else {
      jdbc.sql("delete from lms_progress where lesson_id = ? and student_id = ?")
          .params(lessonId, student)
          .update();
    }
  }

  void submit(UUID student, UUID quizId, List<Integer> answers) {
    tx.executeWithoutResult(t -> {
      // One hand-in at a time for a learner.
      jdbc.sql("select pg_advisory_xact_lock(hashtext('quiz' || ? || ?))")
          .params(quizId.toString(), student.toString())
          .query((rs, i) -> 0)
          .single();
      LearnerQuiz quiz =
          forStudent(student).stream()
              .flatMap(c -> c.quizzes().stream())
              .filter(q -> q.id().equals(quizId))
              .findFirst()
              .orElseThrow(() -> ApiException.notFound("Quiz"));
      if (!quiz.open()) {
        throw ApiException.conflict("closed", "This quiz can no longer be answered.");
      }
      List<QuizRules.Key> keys =
          questions(quizId, true).stream()
              .map(q -> new QuizRules.Key(q.correct(), q.points()))
              .toList();
      QuizRules.Mark mark = QuizRules.mark(keys, answers);
      jdbc.sql(
              "insert into lms_attempt (organization_id, quiz_id, student_id, number, answers, score, out_of) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              quizId,
              student,
              quiz.attempts().size() + 1,
              answers.stream()
                  .map(a -> String.valueOf(a == null ? 0 : a))
                  .collect(Collectors.joining(",")),
              mark.score(),
              mark.outOf())
          .update();
      audit.record("lms.quiz_submitted", "lms_quiz", quizId.toString(), null, null);
    });
  }
}
