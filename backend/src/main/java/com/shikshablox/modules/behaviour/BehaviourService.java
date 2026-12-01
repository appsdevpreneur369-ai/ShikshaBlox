package com.shikshablox.modules.behaviour;

import com.shikshablox.modules.activities.HouseService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Behaviour records, follow-up actions and pastoral notes. */
@Service
public class BehaviourService {

  static final String MODULE = "BEHAVIOUR";

  public record Category(UUID id, String name, String kind, int points, boolean active) {}

  public record CategoryInput(String name, String kind, Integer points, Boolean active) {}

  public record Step(UUID id, int points, int windowDays, String suggestion) {}

  public record StepInput(Integer points, Integer windowDays, String suggestion) {}

  public record Entry(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      String category,
      String kind,
      int points,
      String note,
      LocalDate happenedOn,
      boolean familyVisible,
      String recordedBy,
      boolean cancelled,
      String cancelReason,
      boolean canCancel) {}

  public record EntryInput(
      UUID studentId,
      UUID categoryId,
      String note,
      LocalDate happenedOn,
      Boolean familyVisible,
      boolean housePoints) {}

  public record Action(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      String kind,
      Instant scheduledAt,
      String venue,
      String reason,
      String status,
      String outcome,
      boolean familyVisible,
      Instant acknowledgedAt,
      String createdBy) {}

  public record ActionInput(
      UUID studentId,
      String kind,
      LocalDateTime scheduledAt,
      String venue,
      String reason,
      Boolean familyVisible) {}

  public record Note(UUID id, String body, String author, Instant writtenAt) {}

  public record FollowUp(
      UUID studentId, String studentName, String classLabel, int points, String suggestion) {}

  public record Overview(
      boolean manager,
      boolean actions,
      boolean notes,
      boolean stepsAvailable,
      boolean houses,
      List<Category> categories,
      List<Step> steps,
      List<FollowUp> followUps,
      List<Entry> recent,
      List<Action> planned) {}

  public record StudentRecord(
      UUID studentId,
      String name,
      long positivePoints,
      long concernPoints,
      List<Entry> entries,
      List<Action> actions,
      List<Note> notes) {}

  private static final Set<String> KINDS = Set.of("POSITIVE", "CONCERN");
  private static final Set<String> ACTIONS =
      Set.of("DETENTION", "RESTORATIVE", "PARENT_MEETING", "MENTORING");
  private static final Set<String> CLOSED = Set.of("DONE", "MISSED", "CANCELLED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final HouseService houses;

  BehaviourService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      HouseService houses) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.houses = houses;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  private void require(String feature) {
    entitlements.requireModule(MODULE);
    if (!has(feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  private static boolean manager() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("behaviour:manage"));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private String studentName(UUID id) {
    return jdbc.sql("select name from student where id = ?")
        .param(id)
        .query(String.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Student"));
  }

  public Overview overview() {
    require("behaviour_log");
    boolean actions = has("pastoral_actions");
    return new Overview(
        manager(),
        actions,
        has("pastoral_notes"),
        has("escalation_steps"),
        entitlements.hasModule("ACTIVITIES"),
        categories(),
        steps(),
        has("escalation_steps") ? followUps() : List.of(),
        entries(" order by e.recorded_at desc limit 30", Map.of()),
        actions
            ? actions(" where a.status = 'PLANNED' order by a.scheduled_at limit 100", Map.of())
            : List.of());
  }

  // ------------------------------------------------------------------ categories and steps

  List<Category> categories() {
    return jdbc.sql(
            "select id, name, kind, points, active from behaviour_category order by active desc, kind desc, points, name")
        .query((rs, i) ->
            new Category(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getInt(4),
                rs.getBoolean(5)))
        .list();
  }

  public Overview saveCategory(UUID id, CategoryInput in) {
    require("behaviour_categories");
    String name = Inputs.req(in.name(), 60, "Category name");
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind");
    int points = Inputs.between(in.points(), 0, 10, "Points");
    try {
      if (id == null) {
        insertCategory(name, kind, points);
      } else if (jdbc.sql(
                  "update behaviour_category set name = ?, kind = ?, points = ?, active = ? where id = ?")
              .params(name, kind, points, in.active() == null || in.active(), id)
              .update()
          == 0) {
        throw ApiException.notFound("Category");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a category with this name.");
    }
    audit.record("behaviour.category_saved", "behaviour_category", name, null, null);
    return overview();
  }

  private void insertCategory(String name, String kind, int points) {
    jdbc.sql(
            "insert into behaviour_category (organization_id, name, kind, points) values (?, ?, ?, ?) ")
        .params(TenantContext.requireOrganizationId(), name, kind, points)
        .update();
  }

  /** A usual starting set, for a school that has none yet. */
  public Overview usualCategories() {
    require("behaviour_categories");
    if (!categories().isEmpty()) {
      throw ApiException.conflict("not_empty", "Categories have already been set up.");
    }
    tx.executeWithoutResult(t -> {
      insertCategory("Kindness and helping", "POSITIVE", 2);
      insertCategory("Excellent work", "POSITIVE", 3);
      insertCategory("Responsibility and leadership", "POSITIVE", 3);
      insertCategory("Late to class", "CONCERN", 1);
      insertCategory("Work not done", "CONCERN", 1);
      insertCategory("Disturbing the class", "CONCERN", 2);
      insertCategory("Hurtful behaviour", "CONCERN", 5);
      if (has("escalation_steps")) {
        insertStep(5, 30, "Class teacher talks with the student");
        insertStep(10, 30, "Meet the parents and agree a plan");
      }
    });
    return overview();
  }

  List<Step> steps() {
    return jdbc.sql(
            "select id, points, window_days, suggestion from behaviour_step order by points, window_days")
        .query((rs, i) ->
            new Step(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3), rs.getString(4)))
        .list();
  }

  private void insertStep(int points, int days, String suggestion) {
    jdbc.sql(
            "insert into behaviour_step (organization_id, points, window_days, suggestion) values (?, ?, ?, ?)")
        .params(TenantContext.requireOrganizationId(), points, days, suggestion)
        .update();
  }

  public Overview addStep(StepInput in) {
    require("escalation_steps");
    try {
      insertStep(
          Inputs.between(in.points(), 1, 500, "Points"),
          Inputs.between(in.windowDays(), 1, 366, "Days"),
          Inputs.req(in.suggestion(), 200, "Suggested follow-up"));
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict(
          "duplicate", "There is already a step for these points and days.");
    }
    return overview();
  }

  public Overview removeStep(UUID id) {
    require("escalation_steps");
    jdbc.sql("delete from behaviour_step where id = ?").param(id).update();
    return overview();
  }

  /**
   * Students whose concerns have reached a step and for whom nothing has been planned since the
   * latest concern.
   */
  private List<FollowUp> followUps() {
    List<BehaviourRules.Step> steps =
        steps().stream()
            .map(s -> new BehaviourRules.Step(s.points(), s.windowDays(), s.suggestion()))
            .toList();
    if (steps.isEmpty()) {
      return List.of();
    }
    record Row(UUID student, String name, String classLabel, LocalDate on, int points) {}
    Map<UUID, List<Row>> byStudent = new LinkedHashMap<>();
    jdbc.sql(
            "select st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", b.happened_on, b.points from behaviour_entry b join student st on st.id = b.student_id"
                + Inputs.CURRENT_CLASS
                + " where b.kind = 'CONCERN' and b.cancelled_at is null and st.status = 'ENROLLED'"
                + " and b.happened_on > current_date - 367"
                + " and not exists (select 1 from behaviour_action a where a.student_id = st.id and a.status <> 'CANCELLED'"
                + "   and a.created_at > (select max(x.recorded_at) from behaviour_entry x where x.student_id = st.id"
                + "     and x.kind = 'CONCERN' and x.cancelled_at is null))"
                + " order by st.name")
        .query((rs, i) ->
            new Row(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getDate(4).toLocalDate(),
                rs.getInt(5)))
        .list()
        .forEach(r -> byStudent.computeIfAbsent(r.student(), k -> new ArrayList<>()).add(r));
    List<FollowUp> out = new ArrayList<>();
    byStudent.forEach((id, rows) ->
        BehaviourRules.reached(
                steps,
                rows.stream().map(r -> new BehaviourRules.Concern(r.on(), r.points())).toList(),
                Inputs.today())
            .ifPresent(r ->
                out.add(
                    new FollowUp(
                        id,
                        rows.get(0).name(),
                        rows.get(0).classLabel(),
                        r.points(),
                        r.step().suggestion()))));
    out.sort((a, b) -> b.points() - a.points());
    return out;
  }

  // ------------------------------------------------------------------ entries

  private List<Entry> entries(String tail, Map<String, Object> params) {
    boolean manager = manager();
    UUID me = me();
    return jdbc.sql(
            "select e.id, st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", k.name, e.kind, e.points, e.note, e.happened_on, e.family_visible, u.display_name,"
                + " e.cancelled_at is not null, e.cancel_reason, e.recorded_by, e.recorded_at"
                + " from behaviour_entry e join behaviour_category k on k.id = e.category_id"
                + " join student st on st.id = e.student_id"
                + " left join app_user u on u.id = e.recorded_by"
                + CLASS_JOIN
                + tail)
        .params(params)
        .query((rs, i) -> {
          boolean cancelled = rs.getBoolean(12);
          boolean mine = me != null && me.equals(rs.getObject(14, UUID.class));
          boolean today =
              rs.getTimestamp(15)
                  .toInstant()
                  .atZone(Inputs.IST)
                  .toLocalDate()
                  .equals(Inputs.today());
          return new Entry(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              rs.getInt(7),
              rs.getString(8),
              rs.getDate(9).toLocalDate(),
              rs.getBoolean(10),
              rs.getString(11),
              cancelled,
              rs.getString(13),
              !cancelled && (manager || (mine && today)));
        })
        .list();
  }

  /** The class join with its own names, because {@code e} already means the behaviour entry. */
  private static final String CLASS_JOIN =
      " left join sis_settings y on y.organization_id = st.organization_id"
          + " left join student_enrolment en on en.student_id = st.id and en.academic_year = y.current_year"
          + " left join class_section c on c.id = en.class_section_id";

  public StudentRecord record(UUID studentId) {
    require("behaviour_log");
    String name = studentName(studentId);
    List<Entry> list =
        entries(
            " where e.student_id = :student order by e.happened_on desc, e.recorded_at desc",
            Map.of("student", studentId));
    return new StudentRecord(
        studentId,
        name,
        total(list, "POSITIVE"),
        total(list, "CONCERN"),
        list,
        has("pastoral_actions")
            ? actions(
                " where a.student_id = :student order by a.scheduled_at desc",
                Map.of("student", studentId))
            : List.of(),
        has("pastoral_notes") ? notes(studentId) : List.of());
  }

  private static long total(List<Entry> list, String kind) {
    return list.stream()
        .filter(e -> !e.cancelled() && e.kind().equals(kind))
        .mapToLong(Entry::points)
        .sum();
  }

  public StudentRecord add(EntryInput in) {
    require("behaviour_log");
    UUID student = Inputs.need(in.studentId(), "Student");
    studentName(student);
    Category category =
        categories().stream()
            .filter(c -> c.id().equals(in.categoryId()) && c.active())
            .findFirst()
            .orElseThrow(() -> ApiException.badRequest("invalid_value", "Choose a category."));
    LocalDate on = in.happenedOn() == null ? Inputs.today() : in.happenedOn();
    if (on.isAfter(Inputs.today()) || on.isBefore(Inputs.today().minusDays(60))) {
      throw ApiException.badRequest("invalid_value", "The date must be within the last 60 days.");
    }
    boolean positive = category.kind().equals("POSITIVE");
    // Praise reaches the family unless switched off; a concern only when the writer chooses.
    boolean visible = in.familyVisible() == null ? positive : in.familyVisible();
    String note = Inputs.opt(in.note(), 500, "Note");
    tx.executeWithoutResult(t -> {
      UUID point =
          positive && in.housePoints() && entitlements.hasModule("ACTIVITIES")
              ? houses.credit(student, category.points(), category.name()).orElse(null)
              : null;
      jdbc.sql(
              "insert into behaviour_entry (organization_id, student_id, category_id, kind, points, note, happened_on, family_visible, house_point_id, recorded_by)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              student,
              category.id(),
              category.kind(),
              category.points(),
              note,
              on,
              visible,
              point,
              me())
          .update();
      audit.record(
          "behaviour.recorded",
          "student",
          student.toString(),
          null,
          Map.of("kind", category.kind()));
    });
    return record(student);
  }

  public StudentRecord cancel(UUID id, String reason) {
    require("behaviour_log");
    String why = Inputs.req(reason, 200, "Reason");
    Entry entry =
        entries(" where e.id = :id", Map.of("id", id)).stream()
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Entry"));
    if (!entry.canCancel()) {
      throw ApiException.conflict(
          "cannot_cancel", "Only your own entries from today can be cancelled.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql("select house_point_id from behaviour_entry where id = ? for update")
          .param(id)
          .query((rs, i) -> new UUID[] {rs.getObject(1, UUID.class)})
          .optional()
          .map(a -> a[0])
          .ifPresent(houses::withdraw);
      jdbc.sql(
              "update behaviour_entry set cancelled_at = now(), cancel_reason = ? where id = ? and cancelled_at is null")
          .params(why, id)
          .update();
      audit.record("behaviour.cancelled", "behaviour_entry", id.toString(), null, null);
    });
    return record(entry.studentId());
  }

  // ------------------------------------------------------------------ actions and notes

  private List<Action> actions(String tail, Map<String, Object> params) {
    return jdbc.sql(
            "select a.id, st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", a.kind, a.scheduled_at, a.venue, a.reason, a.status, a.outcome, a.family_visible,"
                + " a.acknowledged_at, u.display_name from behaviour_action a join student st on st.id = a.student_id"
                + " left join app_user u on u.id = a.created_by"
                + CLASS_JOIN
                + tail)
        .params(params)
        .query((rs, i) -> {
          Timestamp seen = rs.getTimestamp(12);
          return new Action(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getTimestamp(6).toInstant(),
              rs.getString(7),
              rs.getString(8),
              rs.getString(9),
              rs.getString(10),
              rs.getBoolean(11),
              seen == null ? null : seen.toInstant(),
              rs.getString(13));
        })
        .list();
  }

  public StudentRecord plan(ActionInput in) {
    require("pastoral_actions");
    UUID student = Inputs.need(in.studentId(), "Student");
    studentName(student);
    String kind = Inputs.oneOf(in.kind(), ACTIONS, "kind of follow-up");
    if (kind.equals("DETENTION") && !manager()) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "not_allowed", "A detention is set by the school office.");
    }
    Instant at = Inputs.need(in.scheduledAt(), "Date and time").atZone(Inputs.IST).toInstant();
    jdbc.sql(
            "insert into behaviour_action (organization_id, student_id, kind, scheduled_at, venue, reason, family_visible, created_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            kind,
            Timestamp.from(at),
            Inputs.opt(in.venue(), 80, "Venue"),
            Inputs.req(in.reason(), 300, "Reason"),
            // Families are always told about a detention.
            kind.equals("DETENTION") || in.familyVisible() == null || in.familyVisible(),
            me())
        .update();
    audit.record(
        "behaviour.action_planned", "student", student.toString(), null, Map.of("kind", kind));
    return record(student);
  }

  public StudentRecord close(UUID actionId, String status, String outcome) {
    require("pastoral_actions");
    String to = Inputs.oneOf(status, CLOSED, "result");
    String what = Inputs.opt(outcome, 1000, "Outcome");
    UUID student =
        jdbc.sql(
                "update behaviour_action set status = ?, outcome = ? where id = ? and status = 'PLANNED'"
                    + " and (? or created_by = ?) returning student_id")
            .params(to, what, actionId, manager(), me())
            .query(UUID.class)
            .optional()
            .orElseThrow(() ->
                ApiException.conflict(
                    "cannot_close",
                    "This follow-up is already closed, or someone else planned it."));
    audit.record("behaviour.action_closed", "behaviour_action", actionId.toString(), null, null);
    return record(student);
  }

  private List<Note> notes(UUID studentId) {
    // A pastoral note is read by its writer and by whoever manages behaviour.
    return jdbc.sql(
            "select n.id, n.body, u.display_name, n.written_at from behaviour_note n left join app_user u on u.id = n.author_id"
                + " where n.student_id = :student and (:manager or n.author_id = :me) order by n.written_at desc")
        .param("student", studentId)
        .param("manager", manager())
        .param("me", me())
        .query((rs, i) ->
            new Note(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getTimestamp(4).toInstant()))
        .list();
  }

  public StudentRecord addNote(UUID studentId, String body) {
    require("pastoral_notes");
    studentName(studentId);
    jdbc.sql(
            "insert into behaviour_note (organization_id, student_id, body, author_id) values (?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(), studentId, Inputs.req(body, 2000, "Note"), me())
        .update();
    audit.record("behaviour.note_added", "student", studentId.toString(), null, null);
    return record(studentId);
  }

  // ------------------------------------------------------------------ for families

  record FamilyRecord(List<Entry> entries, List<Action> actions) {}

  /** Only what the school chose to share: no notes, no hidden or cancelled entries, no names. */
  FamilyRecord forFamily(UUID studentId) {
    List<Entry> shared =
        entries(
                " where e.student_id = :student and e.family_visible and e.cancelled_at is null"
                    + " and e.happened_on > current_date - 180 order by e.happened_on desc, e.recorded_at desc limit 30",
                Map.of("student", studentId))
            .stream()
            .map(e ->
                new Entry(
                    e.id(),
                    e.studentId(),
                    e.studentName(),
                    e.classLabel(),
                    e.category(),
                    e.kind(),
                    e.points(),
                    e.note(),
                    e.happenedOn(),
                    true,
                    null,
                    false,
                    null,
                    false))
            .toList();
    List<Action> planned =
        has("pastoral_actions")
            ? actions(
                    " where a.student_id = :student and a.family_visible and a.status = 'PLANNED' order by a.scheduled_at",
                    Map.of("student", studentId))
                .stream()
                .map(a ->
                    new Action(
                        a.id(),
                        a.studentId(),
                        a.studentName(),
                        a.classLabel(),
                        a.kind(),
                        a.scheduledAt(),
                        a.venue(),
                        a.reason(),
                        a.status(),
                        null,
                        true,
                        a.acknowledgedAt(),
                        null))
                .toList()
            : List.of();
    return new FamilyRecord(shared, planned);
  }

  void acknowledge(UUID studentId, UUID actionId) {
    int n =
        jdbc.sql(
                "update behaviour_action set acknowledged_at = coalesce(acknowledged_at, now())"
                    + " where id = ? and student_id = ? and family_visible")
            .params(actionId, studentId)
            .update();
    if (n == 0) {
      throw ApiException.notFound("Follow-up");
    }
    audit.record(
        "behaviour.family_acknowledged", "behaviour_action", actionId.toString(), null, null);
  }
}
