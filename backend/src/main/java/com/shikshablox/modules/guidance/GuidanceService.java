package com.shikshablox.modules.guidance;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Counselling records, applications and the documents asked of staff. */
@Service
public class GuidanceService {

  static final String MODULE = "GUIDANCE";

  public record Summary(
      UUID studentId,
      String name,
      String classLabel,
      long openApplications,
      LocalDate nextDeadline,
      String accepted,
      boolean consent) {}

  /** An application or document with a date coming up or passed. */
  public record Due(
      UUID studentId, String student, String what, LocalDate on, String who, boolean late) {}

  public record Person(UUID id, String name) {}

  public record Home(List<Summary> students, List<Due> due, List<Person> staff) {}

  public record Profile(
      String intended,
      String countries,
      String privateNote,
      LocalDate consentOn,
      String consentSource,
      String consentReference,
      LocalDate surveyOn,
      List<GuidanceRules.Area> interests) {}

  public record ProfileInput(String intended, String countries, String privateNote) {}

  public record Meeting(
      UUID id,
      LocalDate metOn,
      String kind,
      String summary,
      String privateNote,
      String nextStep,
      LocalDate nextStepDue,
      boolean done,
      String by) {}

  public record MeetingInput(
      LocalDate metOn,
      String kind,
      String summary,
      String privateNote,
      String nextStep,
      LocalDate nextStepDue) {}

  public record Choice(
      UUID id,
      String university,
      String course,
      String country,
      String band,
      String status,
      LocalDate deadline,
      String applyThrough,
      LocalDate submittedOn,
      LocalDate decisionOn,
      String conditions,
      String scholarship) {}

  public record ChoiceInput(
      String university,
      String course,
      String country,
      String band,
      LocalDate deadline,
      String applyThrough) {}

  public record Move(String status, LocalDate on, String conditions, String scholarship) {}

  public record Document(
      UUID id,
      UUID choiceId,
      String university,
      String kind,
      UUID assignedTo,
      String assignee,
      LocalDate dueOn,
      String status,
      LocalDate sentOn,
      String note) {}

  public record DocumentInput(UUID choiceId, String kind, UUID assignedTo, LocalDate dueOn) {}

  public record Test(UUID id, String test, LocalDate takenOn, String score) {}

  public record TestInput(String test, LocalDate takenOn, String score) {}

  public record Student(
      UUID studentId,
      String name,
      String classLabel,
      Profile profile,
      List<Meeting> meetings,
      List<Choice> choices,
      List<Document> documents,
      List<Test> tests) {}

  /** A document asked of the signed-in member of staff: only what is needed to write it. */
  public record Request(
      UUID id,
      String student,
      String kind,
      String university,
      String course,
      LocalDate dueOn,
      String status,
      String note,
      boolean consent) {}

  public record Count(String label, long students) {}

  public record Destination(
      String student,
      String university,
      String course,
      String country,
      String status,
      LocalDate decisionOn) {}

  public record Outcomes(
      long students,
      List<Count> byStatus,
      List<Count> acceptedByCountry,
      List<Destination> accepted) {}

  private static final Set<String> DOCUMENTS =
      Set.of(
          "TRANSCRIPT",
          "COUNSELLOR_RECOMMENDATION",
          "TEACHER_RECOMMENDATION",
          "SCHOOL_PROFILE",
          "PREDICTED_GRADES",
          "OTHER");

  private static final Set<String> TESTS =
      Set.of("SAT", "ACT", "IELTS", "TOEFL", "PTE", "DUOLINGO", "AP", "OTHER");

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;

  GuidanceService(JdbcClient jdbc, AuditService audit, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private void require(String feature) {
    entitlements.requireModule(MODULE);
    if (!entitlements.hasFeature(MODULE, feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "feature_not_in_plan", "This is not part of your plan.");
    }
  }

  private static UUID org() {
    return TenantContext.requireOrganizationId();
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private static LocalDate day(ResultSet rs, int column) throws SQLException {
    Date d = rs.getDate(column);
    return d == null ? null : d.toLocalDate();
  }

  private static Date sql(LocalDate d) {
    return d == null ? null : Date.valueOf(d);
  }

  private void log(String action, UUID student) {
    audit.record(action, "student", String.valueOf(student), null, null);
  }

  private List<Person> staff() {
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role <> 'VIEWER' order by u.display_name")
        .param(org())
        .query((rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  public Home home() {
    require("guidance_profiles");
    List<Summary> students =
        jdbc.sql(
                "select st.id, st.name, "
                    + Inputs.CLASS_LABEL
                    + ", (select count(*) from guid_choice x where x.student_id = st.id and x.status in ('SHORTLISTED', 'APPLYING')),"
                    + " (select min(x.deadline) from guid_choice x where x.student_id = st.id and x.status in ('SHORTLISTED', 'APPLYING')),"
                    + " (select x.university from guid_choice x where x.student_id = st.id and x.status = 'ACCEPTED'),"
                    + " g.consent_on is not null from guid_student g join student st on st.id = g.student_id"
                    + Inputs.CURRENT_CLASS
                    + " order by st.name")
            .query((rs, i) ->
                new Summary(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getLong(4),
                    day(rs, 5),
                    rs.getString(6),
                    rs.getBoolean(7)))
            .list();
    LocalDate today = Inputs.today();
    List<Due> due =
        jdbc.sql(
                "select x.student_id, s.name, x.what, x.on_date, x.who from ("
                    + " select student_id, 'Apply: ' || university || ' · ' || course as what, deadline as on_date, null::text as who from guid_choice"
                    + "   where status in ('SHORTLISTED', 'APPLYING') and deadline is not null"
                    + " union all select d.student_id, initcap(replace(d.kind, '_', ' ')), d.due_on, u.display_name from guid_document d left join app_user u on u.id = d.assigned_to"
                    + "   where d.status in ('REQUESTED', 'IN_PROGRESS')"
                    + " union all select student_id, 'Next step: ' || next_step, next_step_due, null from guid_meeting where not done and next_step is not null and next_step_due is not null"
                    + " ) x join student s on s.id = x.student_id where x.on_date <= ? order by x.on_date, s.name limit 200")
            .param(sql(today.plusDays(60)))
            .query((rs, i) ->
                new Due(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    day(rs, 4),
                    rs.getString(5),
                    day(rs, 4).isBefore(today)))
            .list();
    return new Home(students, due, staff());
  }

  public void start(UUID student) {
    require("guidance_profiles");
    if (jdbc.sql("select count(*) from student where id = ? and status = 'ENROLLED'")
            .param(Inputs.need(student, "Student"))
            .query(Long.class)
            .single()
        == 0) {
      throw ApiException.notFound("Student");
    }
    jdbc.sql(
            "insert into guid_student (student_id, organization_id, started_on) values (?, ?, ?) on conflict (student_id) do nothing")
        .params(student, org(), sql(Inputs.today()))
        .update();
    log("guidance.started", student);
  }

  Profile profile(UUID student) {
    return jdbc.sql(
            "select intended, countries, private_note, consent_on, consent_source, consent_reference, survey_on, array_to_string(survey_answers, ',') from guid_student where student_id = ?")
        .param(student)
        .query((rs, i) -> {
          String answers = rs.getString(8);
          return new Profile(
              rs.getString(1),
              rs.getString(2),
              rs.getString(3),
              day(rs, 4),
              rs.getString(5),
              rs.getString(6),
              day(rs, 7),
              answers == null
                  ? List.of()
                  : GuidanceRules.score(
                      Arrays.stream(answers.split(",")).map(Integer::valueOf).toList()));
        })
        .optional()
        .orElseThrow(() -> ApiException.notFound("Student"));
  }

  List<Meeting> meetings(UUID student) {
    return jdbc.sql(
            "select m.id, m.met_on, m.kind, m.summary, m.private_note, m.next_step, m.next_step_due, m.done, u.display_name from guid_meeting m left join app_user u on u.id = m.recorded_by"
                + " where m.student_id = ? order by m.met_on desc, m.recorded_at desc")
        .param(student)
        .query((rs, i) ->
            new Meeting(
                rs.getObject(1, UUID.class),
                day(rs, 2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                day(rs, 7),
                rs.getBoolean(8),
                rs.getString(9)))
        .list();
  }

  List<Choice> choices(UUID student) {
    return jdbc.sql(
            "select id, university, course, country, band, status, deadline, apply_through, submitted_on, decision_on, conditions, scholarship from guid_choice"
                + " where student_id = ? order by deadline nulls last, added_at")
        .param(student)
        .query((rs, i) ->
            new Choice(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                day(rs, 7),
                rs.getString(8),
                day(rs, 9),
                day(rs, 10),
                rs.getString(11),
                rs.getString(12)))
        .list();
  }

  List<Document> documents(UUID student) {
    return jdbc.sql(
            "select d.id, d.choice_id, c.university, d.kind, d.assigned_to, u.display_name, d.due_on, d.status, d.sent_on, d.note from guid_document d"
                + " left join guid_choice c on c.id = d.choice_id left join app_user u on u.id = d.assigned_to where d.student_id = ? order by d.due_on")
        .param(student)
        .query((rs, i) ->
            new Document(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, UUID.class),
                rs.getString(6),
                day(rs, 7),
                rs.getString(8),
                day(rs, 9),
                rs.getString(10)))
        .list();
  }

  List<Test> tests(UUID student) {
    return jdbc.sql(
            "select id, test, taken_on, score from guid_test where student_id = ? order by taken_on desc")
        .param(student)
        .query((rs, i) ->
            new Test(rs.getObject(1, UUID.class), rs.getString(2), day(rs, 3), rs.getString(4)))
        .list();
  }

  public Student student(UUID id) {
    require("guidance_profiles");
    Profile profile = profile(id);
    var who =
        jdbc.sql(
                "select st.name, "
                    + Inputs.CLASS_LABEL
                    + " from student st"
                    + Inputs.CURRENT_CLASS
                    + " where st.id = ?")
            .param(id)
            .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)})
            .single();
    // The file holds private notes: each opening is recorded.
    log("guidance.opened", id);
    return new Student(
        id, who[0], who[1], profile, meetings(id), choices(id), documents(id), tests(id));
  }

  public void saveProfile(UUID student, ProfileInput in) {
    require("guidance_profiles");
    if (jdbc.sql(
                "update guid_student set intended = ?, countries = ?, private_note = ? where student_id = ?")
            .params(
                Inputs.opt(in.intended(), 500, "Intended study"),
                Inputs.opt(in.countries(), 300, "Countries"),
                Inputs.opt(in.privateNote(), 4000, "Private note"),
                student)
            .update()
        == 0) {
      throw ApiException.notFound("Student");
    }
    log("guidance.profile", student);
  }

  /** Consent given on paper, with where the form is kept; or, when blank, consent withdrawn. */
  public void paperConsent(UUID student, boolean given, String reference) {
    require("guidance_applications");
    consent(
        student,
        given,
        "PAPER",
        given ? Inputs.req(reference, 200, "Where the signed form is kept") : null);
  }

  void consent(UUID student, boolean given, String source, String reference) {
    if (jdbc.sql(
                "update guid_student set consent_on = ?, consent_source = ?, consent_reference = ? where student_id = ?")
            .params(given ? sql(Inputs.today()) : null, given ? source : null, reference, student)
            .update()
        == 0) {
      throw ApiException.notFound("Student");
    }
    log(given ? "guidance.consent_given" : "guidance.consent_withdrawn", student);
  }

  void survey(UUID student, List<Integer> answers) {
    if (!GuidanceRules.complete(answers)) {
      throw ApiException.badRequest("incomplete", "Please answer every statement from 1 to 5.");
    }
    jdbc.sql(
            "update guid_student set survey_answers = string_to_array(?, ',')::int[], survey_on = ? where student_id = ?")
        .params(
            String.join(",", answers.stream().map(String::valueOf).toList()),
            sql(Inputs.today()),
            student)
        .update();
    log("guidance.survey", student);
  }

  public void addMeeting(UUID student, MeetingInput in) {
    require("guidance_profiles");
    profile(student);
    LocalDate on = in.metOn() == null ? Inputs.today() : in.metOn();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    jdbc.sql(
            "insert into guid_meeting (organization_id, student_id, met_on, kind, summary, private_note, next_step, next_step_due, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            org(),
            student,
            sql(on),
            Inputs.oneOf(in.kind(), Set.of("ONE_TO_ONE", "FAMILY", "GROUP"), "kind"),
            Inputs.req(in.summary(), 2000, "Summary"),
            Inputs.opt(in.privateNote(), 4000, "Private note"),
            Inputs.opt(in.nextStep(), 500, "Next step"),
            sql(in.nextStepDue()),
            me())
        .update();
    log("guidance.meeting", student);
  }

  private UUID studentOf(String table, UUID id) {
    return jdbc.sql("select student_id from " + table + " where id = ?")
        .param(id)
        .query(UUID.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Record"));
  }

  public void stepDone(UUID meeting) {
    require("guidance_profiles");
    UUID student = studentOf("guid_meeting", meeting);
    jdbc.sql("update guid_meeting set done = true where id = ?").param(meeting).update();
    log("guidance.step_done", student);
  }

  public void saveChoice(UUID student, UUID id, ChoiceInput in) {
    require("guidance_applications");
    Object[] values = {
      Inputs.req(in.university(), 160, "University"),
      Inputs.req(in.course(), 160, "Course"),
      Inputs.req(in.country(), 80, "Country"),
      Inputs.oneOf(in.band(), Set.of("REACH", "MATCH", "SAFETY"), "band"),
      sql(in.deadline()),
      Inputs.opt(in.applyThrough(), 80, "Applied through")
    };
    if (id == null) {
      profile(student);
      jdbc.sql(
              "insert into guid_choice (university, course, country, band, deadline, apply_through, organization_id, student_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(values)
          .params(org(), student)
          .update();
    } else {
      student = studentOf("guid_choice", id);
      jdbc.sql(
              "update guid_choice set university = ?, course = ?, country = ?, band = ?, deadline = ?, apply_through = ? where id = ?")
          .params(values)
          .param(id)
          .update();
    }
    log("guidance.choice", student);
  }

  /** Removes a university that was only ever on the shortlist. */
  public void removeChoice(UUID id) {
    require("guidance_applications");
    UUID student = studentOf("guid_choice", id);
    if (jdbc.sql("delete from guid_choice where id = ? and status = 'SHORTLISTED'")
            .param(id)
            .update()
        == 0) {
      throw ApiException.conflict(
          "applied", "An application is kept on the record. Mark it withdrawn instead.");
    }
    log("guidance.choice_removed", student);
  }

  public void move(UUID id, Move in) {
    require("guidance_applications");
    UUID student = studentOf("guid_choice", id);
    String to = Inputs.oneOf(in.status(), GuidanceRules.statuses(), "status");
    String from =
        jdbc.sql("select status from guid_choice where id = ?")
            .param(id)
            .query(String.class)
            .single();
    if (!GuidanceRules.mayMove(from, to)) {
      throw ApiException.conflict("wrong_step", "An application cannot go from that step to this.");
    }
    LocalDate on = in.on() == null ? Inputs.today() : in.on();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    boolean decision = Set.of("OFFER", "CONDITIONAL", "WAITLISTED", "REJECTED").contains(to);
    try {
      if (jdbc.sql(
                  "update guid_choice set status = :to, submitted_on = case when :to = 'SUBMITTED' then :on when :to in ('SHORTLISTED', 'APPLYING') then null else submitted_on end,"
                      + " decision_on = case when :decision then :on when :to in ('SHORTLISTED', 'APPLYING', 'SUBMITTED') then null else decision_on end,"
                      + " conditions = coalesce(:conditions, conditions), scholarship = coalesce(:scholarship, scholarship) where id = :id and status = :from")
              .param("to", to)
              .param("on", sql(on))
              .param("decision", decision)
              .param("conditions", Inputs.opt(in.conditions(), 500, "Conditions"))
              .param("scholarship", Inputs.opt(in.scholarship(), 300, "Scholarship"))
              .param("id", id)
              .param("from", from)
              .update()
          == 0) {
        throw ApiException.conflict("changed", "Someone else changed this. Please look again.");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict(
          "already_accepted", "Another place is already accepted. Decline it first.");
    }
    log("guidance.choice_" + to.toLowerCase(java.util.Locale.ROOT), student);
  }

  public void requestDocument(UUID student, DocumentInput in) {
    require("guidance_applications");
    profile(student);
    if (in.choiceId() != null && !studentOf("guid_choice", in.choiceId()).equals(student)) {
      throw ApiException.notFound("Application");
    }
    if (in.assignedTo() != null
        && staff().stream().noneMatch(p -> p.id().equals(in.assignedTo()))) {
      throw ApiException.badRequest("invalid_value", "Choose a member of staff from the list.");
    }
    jdbc.sql(
            "insert into guid_document (organization_id, student_id, choice_id, kind, assigned_to, due_on) values (?, ?, ?, ?, ?, ?)")
        .params(
            org(),
            student,
            in.choiceId(),
            Inputs.oneOf(in.kind(), DOCUMENTS, "document"),
            in.assignedTo(),
            sql(Inputs.need(in.dueOn(), "Due date")))
        .update();
    log("guidance.document_asked", student);
  }

  public void documentStatus(UUID id, String status, String note) {
    require("guidance_applications");
    setDocument(
        id,
        Inputs.oneOf(
            status, Set.of("REQUESTED", "IN_PROGRESS", "SENT", "DECLINED", "CANCELLED"), "status"),
        note);
  }

  private void setDocument(UUID id, String status, String note) {
    UUID student = studentOf("guid_document", id);
    if (status.equals("SENT") && profile(student).consentOn() == null) {
      throw ApiException.conflict(
          "no_consent", "The family has not agreed to documents being sent.");
    }
    if (jdbc.sql(
                "update guid_document set status = ?, sent_on = ?, note = coalesce(?, note) where id = ? and status not in ('SENT', 'CANCELLED')")
            .params(
                status,
                status.equals("SENT") ? sql(Inputs.today()) : null,
                Inputs.opt(note, 500, "Note"),
                id)
            .update()
        == 0) {
      throw ApiException.conflict("closed", "This request is closed.");
    }
    log("guidance.document_" + status.toLowerCase(java.util.Locale.ROOT), student);
  }

  public List<Request> myRequests() {
    if (!available()) {
      return List.of();
    }
    return jdbc.sql(
            "select d.id, s.name, d.kind, c.university, c.course, d.due_on, d.status, d.note, g.consent_on is not null from guid_document d"
                + " join guid_student g on g.student_id = d.student_id join student s on s.id = d.student_id left join guid_choice c on c.id = d.choice_id"
                + " where d.assigned_to = ? and (d.status in ('REQUESTED', 'IN_PROGRESS') or d.sent_on > ?) order by d.due_on")
        .params(me(), sql(Inputs.today().minusDays(14)))
        .query((rs, i) ->
            new Request(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                day(rs, 6),
                rs.getString(7),
                rs.getString(8),
                rs.getBoolean(9)))
        .list();
  }

  /** The person asked answers: started, sent or cannot. Others get "not found". */
  public void answerRequest(UUID id, String status, String note) {
    require("guidance_applications");
    String to = Inputs.oneOf(status, Set.of("IN_PROGRESS", "SENT", "DECLINED"), "answer");
    if (jdbc.sql("select count(*) from guid_document where id = ? and assigned_to = ?")
            .params(id, me())
            .query(Long.class)
            .single()
        == 0) {
      throw ApiException.notFound("Request");
    }
    if (to.equals("DECLINED")) {
      Inputs.req(note, 500, "Reason");
    }
    setDocument(id, to, note);
  }

  public void addTest(UUID student, TestInput in) {
    require("guidance_applications");
    profile(student);
    jdbc.sql(
            "insert into guid_test (organization_id, student_id, test, taken_on, score) values (?, ?, ?, ?, ?)")
        .params(
            org(),
            student,
            Inputs.oneOf(in.test(), TESTS, "test"),
            sql(Inputs.need(in.takenOn(), "Date")),
            Inputs.opt(in.score(), 80, "Score"))
        .update();
    log("guidance.test", student);
  }

  public void removeTest(UUID id) {
    require("guidance_applications");
    UUID student = studentOf("guid_test", id);
    jdbc.sql("delete from guid_test where id = ?").param(id).update();
    log("guidance.test_removed", student);
  }

  private List<Count> counts(String query) {
    return jdbc.sql(query).query((rs, i) -> new Count(rs.getString(1), rs.getLong(2))).list();
  }

  /** Where this school's counselled students applied and went. */
  public Outcomes outcomes() {
    require("guidance_outcomes");
    long students = jdbc.sql("select count(*) from guid_student").query(Long.class).single();
    List<Destination> accepted =
        jdbc.sql(
                "select s.name, c.university, c.course, c.country, c.status, c.decision_on from guid_choice c join student s on s.id = c.student_id where c.status = 'ACCEPTED' order by c.university, s.name")
            .query((rs, i) ->
                new Destination(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    day(rs, 6)))
            .list();
    return new Outcomes(
        students,
        counts(
            "select status, count(distinct student_id) from guid_choice group by status order by 2 desc, 1"),
        counts(
            "select country, count(*) from guid_choice where status = 'ACCEPTED' group by country order by 2 desc, 1"),
        accepted);
  }

  /** Every application, for the school's own analysis; the download is recorded. */
  public String export() {
    require("guidance_outcomes");
    StringBuilder out =
        new StringBuilder("Student,University,Course,Country,Band,Status,Deadline,Decision\r\n");
    jdbc.sql(
            "select s.name, c.university, c.course, c.country, c.band, c.status, c.deadline, c.decision_on from guid_choice c join student s on s.id = c.student_id order by s.name, c.university")
        .query(rs -> {
          for (int i = 1; i <= 8; i++) {
            out.append(i == 1 ? "" : ",").append(cell(rs.getString(i)));
          }
          out.append("\r\n");
        });
    audit.record("guidance.exported", "guid_choice", "all", null, Map.of("format", "csv"));
    return out.toString();
  }

  static String cell(String v) {
    if (v == null) {
      return "";
    }
    String s = v.matches("(?s)^[=+\\-@\\t\\r].*") ? "'" + v : v;
    return s.matches("(?s).*[\",\\r\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
  }
}
