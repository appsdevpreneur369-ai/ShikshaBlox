package com.shikshablox.modules.support;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Referrals, support plans, goals, sessions and reviews. */
@Service
public class SupportService {

  static final String MODULE = "STUDENT_SUPPORT";

  public record Referral(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      String reason,
      boolean urgent,
      String status,
      String reply,
      String referredBy,
      Instant referredAt) {}

  public record Plan(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      String kind,
      String title,
      String needs,
      String classroom,
      String familySummary,
      String status,
      LocalDate startsOn,
      LocalDate reviewOn,
      boolean reviewDue,
      String coordinator,
      boolean sharedWithFamily,
      Instant agreedAt) {}

  public record PlanInput(
      UUID studentId,
      String kind,
      String title,
      String needs,
      String classroom,
      String familySummary,
      LocalDate startsOn,
      LocalDate reviewOn,
      boolean sharedWithFamily) {}

  public record Goal(UUID id, String goal, String measure, String progress) {}

  public record Session(
      UUID id,
      String kind,
      LocalDate heldOn,
      Integer minutes,
      String note,
      boolean confidential,
      String author) {}

  public record SessionInput(
      String kind,
      LocalDate heldOn,
      Integer minutes,
      String note,
      boolean confidential,
      LocalDate nextReview) {}

  public record PlanDetail(Plan plan, List<Goal> goals, List<Session> sessions) {}

  public record Adjustment(
      UUID studentId, String studentName, String classLabel, String title, String classroom) {}

  public record Home(List<Referral> mine, List<Adjustment> classroom) {}

  public record Overview(List<Referral> waiting, List<Plan> plans) {}

  private static final Set<String> KINDS =
      Set.of("LEARNING", "ACCOMMODATION", "LANGUAGE", "COUNSELLING", "OTHER");
  private static final Set<String> PROGRESS = Set.of("NOT_STARTED", "WORKING", "MET", "DROPPED");
  private static final Set<String> SESSIONS =
      Set.of("SESSION", "INTERVENTION", "MEETING", "REVIEW");
  private static final Set<String> STATUSES = Set.of("ACTIVE", "CLOSED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  SupportService(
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

  // ------------------------------------------------------------------ everyone on the staff

  public Home home() {
    require();
    return new Home(
        referrals(" where r.referred_by = :me", java.util.Collections.singletonMap("me", me())),
        adjustments());
  }

  /** What a teacher needs to know in class: the adjustment only, never the needs or sessions. */
  private List<Adjustment> adjustments() {
    return jdbc.sql(
            "select st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", p.title, p.classroom from support_plan p join student st on st.id = p.student_id"
                + Inputs.CURRENT_CLASS
                + " where p.status = 'ACTIVE' and p.classroom is not null and st.status = 'ENROLLED'"
                + " and p.kind <> 'COUNSELLING' order by c.grade_order, c.section, st.name")
        .query((rs, i) ->
            new Adjustment(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5)))
        .list();
  }

  private List<Referral> referrals(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select r.id, st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", r.reason, r.urgent, r.status, r.reply, u.display_name, r.referred_at"
                + " from support_referral r join student st on st.id = r.student_id"
                + " left join app_user u on u.id = r.referred_by"
                + Inputs.CURRENT_CLASS
                + where
                + " order by r.urgent desc, r.referred_at desc limit 100")
        .params(params)
        .query((rs, i) ->
            new Referral(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getBoolean(6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9),
                rs.getTimestamp(10).toInstant()))
        .list();
  }

  public Home refer(UUID studentId, String reason, boolean urgent) {
    require();
    studentName(Inputs.need(studentId, "Student"));
    jdbc.sql(
            "insert into support_referral (organization_id, student_id, reason, urgent, referred_by) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            Inputs.req(reason, 1000, "What you have noticed"),
            urgent,
            me())
        .update();
    audit.record("support.referred", "student", studentId.toString(), null, null);
    return home();
  }

  // ------------------------------------------------------------------ the support team

  public Overview overview() {
    require();
    return new Overview(referrals(" where r.status = 'WAITING'", Map.of()), plans("", Map.of()));
  }

  public Overview decide(UUID referralId, boolean accept, String reply) {
    require();
    String text = Inputs.opt(reply, 500, "Reply");
    if (!accept && text == null) {
      throw ApiException.badRequest("missing_field", "Tell the person who asked why.");
    }
    int n =
        jdbc.sql(
                "update support_referral set status = ?, reply = ?, decided_at = now() where id = ? and status = 'WAITING'")
            .params(accept ? "ACCEPTED" : "DECLINED", text, referralId)
            .update();
    if (n == 0) {
      throw ApiException.conflict("already_decided", "This referral has already been answered.");
    }
    audit.record("support.referral_decided", "support_referral", referralId.toString(), null, null);
    return overview();
  }

  private List<Plan> plans(String where, Map<String, Object> params) {
    LocalDate soon = Inputs.today().plusDays(14);
    return jdbc.sql(
            "select p.id, st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", p.kind, p.title, p.needs, p.classroom, p.family_summary, p.status, p.starts_on,"
                + " p.review_on, u.display_name, p.shared_with_family, p.agreed_at"
                + " from support_plan p join student st on st.id = p.student_id"
                + " left join app_user u on u.id = p.coordinator"
                + Inputs.CURRENT_CLASS
                + where
                + " order by (p.status = 'CLOSED'), p.review_on nulls last, st.name")
        .params(params)
        .query((rs, i) -> {
          Date review = rs.getDate(12);
          Timestamp agreed = rs.getTimestamp(15);
          String status = rs.getString(10);
          return new Plan(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              rs.getString(7),
              rs.getString(8),
              rs.getString(9),
              status,
              rs.getDate(11).toLocalDate(),
              review == null ? null : review.toLocalDate(),
              status.equals("ACTIVE") && review != null && !review.toLocalDate().isAfter(soon),
              rs.getString(13),
              rs.getBoolean(14),
              agreed == null ? null : agreed.toInstant());
        })
        .list();
  }

  private Plan plan(UUID id) {
    return plans(" where p.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Support plan"));
  }

  public PlanDetail detail(UUID id) {
    require();
    audit.record("support.plan_opened", "support_plan", id.toString(), null, null);
    return view(id);
  }

  private PlanDetail view(UUID id) {
    Plan plan = plan(id);
    // A confidential session note is read only by the person who wrote it.
    List<Session> sessions =
        jdbc.sql(
                "select s.id, s.kind, s.held_on, s.minutes,"
                    + " case when s.confidential and s.author_id is distinct from :me then null else s.note end,"
                    + " s.confidential, u.display_name from support_session s left join app_user u on u.id = s.author_id"
                    + " where s.plan_id = :plan order by s.held_on desc, s.written_at desc")
            .param("me", me())
            .param("plan", id)
            .query((rs, i) ->
                new Session(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getDate(3).toLocalDate(),
                    (Integer) rs.getObject(4),
                    rs.getString(5),
                    rs.getBoolean(6),
                    rs.getString(7)))
            .list();
    return new PlanDetail(plan, goals(id), sessions);
  }

  private List<Goal> goals(UUID planId) {
    return jdbc.sql(
            "select id, goal, measure, progress from support_goal where plan_id = ? order by updated_at")
        .param(planId)
        .query((rs, i) ->
            new Goal(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  public PlanDetail save(UUID id, PlanInput in) {
    require();
    Plan old = id == null ? null : plan(id);
    UUID student = old != null ? old.studentId() : Inputs.need(in.studentId(), "Student");
    studentName(student);
    LocalDate starts = in.startsOn() == null ? Inputs.today() : in.startsOn();
    if (in.reviewOn() != null && in.reviewOn().isBefore(starts)) {
      throw ApiException.badRequest("invalid_value", "The review comes after the start.");
    }
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind of plan");
    String title = Inputs.req(in.title(), 120, "Title");
    String family = Inputs.opt(in.familySummary(), 2000, "Summary for the family");
    if (in.sharedWithFamily() && family == null) {
      throw ApiException.badRequest(
          "missing_field", "Write the summary the family will see before sharing.");
    }
    String needs = Inputs.opt(in.needs(), 4000, "Needs");
    String classroom = Inputs.opt(in.classroom(), 1000, "In the classroom");
    UUID saved = id == null ? UUID.randomUUID() : id;
    // Agreement belongs to the words that were agreed.
    boolean changed =
        old != null
            && !(java.util.Objects.equals(old.familySummary(), family)
                && java.util.Objects.equals(old.classroom(), classroom));
    tx.executeWithoutResult(t -> {
      if (old == null) {
        jdbc.sql(
                "insert into support_plan (id, organization_id, student_id, kind, title, needs, classroom, family_summary, starts_on, review_on, coordinator, shared_with_family)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(
                saved,
                TenantContext.requireOrganizationId(),
                student,
                kind,
                title,
                needs,
                classroom,
                family,
                starts,
                in.reviewOn(),
                me(),
                in.sharedWithFamily())
            .update();
      } else {
        jdbc.sql(
                "update support_plan set kind = ?, title = ?, needs = ?, classroom = ?, family_summary = ?, starts_on = ?, review_on = ?, shared_with_family = ?,"
                    + " agreed_at = case when ? then null else agreed_at end, agreed_by = case when ? then null else agreed_by end where id = ?")
            .params(
                kind,
                title,
                needs,
                classroom,
                family,
                starts,
                in.reviewOn(),
                in.sharedWithFamily(),
                changed,
                changed,
                saved)
            .update();
      }
      audit.record("support.plan_saved", "support_plan", saved.toString(), null, null);
    });
    return view(saved);
  }

  public PlanDetail setStatus(UUID id, String status) {
    require();
    String to = Inputs.oneOf(status, STATUSES, "status");
    Plan plan = plan(id);
    if (to.equals("ACTIVE") && plan.reviewOn() == null) {
      throw ApiException.conflict("no_review", "Set a review date before starting the plan.");
    }
    jdbc.sql("update support_plan set status = ? where id = ?").params(to, id).update();
    audit.record("support.plan_status", "support_plan", id.toString(), null, Map.of("status", to));
    return view(id);
  }

  public PlanDetail addGoal(UUID planId, String goal, String measure) {
    require();
    plan(planId);
    jdbc.sql(
            "insert into support_goal (organization_id, plan_id, goal, measure) values (?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            planId,
            Inputs.req(goal, 300, "Goal"),
            Inputs.opt(measure, 300, "How it is measured"))
        .update();
    return view(planId);
  }

  public PlanDetail progress(UUID planId, UUID goalId, String progress) {
    require();
    int n =
        jdbc.sql("update support_goal set progress = ? where id = ? and plan_id = ?")
            .params(Inputs.oneOf(progress, PROGRESS, "progress"), goalId, planId)
            .update();
    if (n == 0) {
      throw ApiException.notFound("Goal");
    }
    audit.record("support.goal_progress", "support_plan", planId.toString(), null, null);
    return view(planId);
  }

  public PlanDetail addSession(UUID planId, SessionInput in) {
    require();
    Plan plan = plan(planId);
    String kind = Inputs.oneOf(in.kind(), SESSIONS, "kind");
    LocalDate on = in.heldOn() == null ? Inputs.today() : in.heldOn();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    if (kind.equals("REVIEW")
        && plan.status().equals("ACTIVE")
        && (in.nextReview() == null || !in.nextReview().isAfter(on))) {
      throw ApiException.badRequest("missing_field", "Set the date of the next review.");
    }
    Integer minutes = in.minutes() == null ? null : Inputs.between(in.minutes(), 1, 600, "Minutes");
    tx.executeWithoutResult(t -> {
      jdbc.sql(
              "insert into support_session (organization_id, plan_id, kind, held_on, minutes, note, confidential, author_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              planId,
              kind,
              on,
              minutes,
              Inputs.req(in.note(), 4000, "Note"),
              in.confidential(),
              me())
          .update();
      if (kind.equals("REVIEW") && in.nextReview() != null) {
        jdbc.sql("update support_plan set review_on = ? where id = ?")
            .params(in.nextReview(), planId)
            .update();
      }
      audit.record("support.session", "support_plan", planId.toString(), null, null);
    });
    return view(planId);
  }

  // ------------------------------------------------------------------ for families

  record FamilyPlan(
      UUID id,
      String title,
      String summary,
      String classroom,
      LocalDate reviewOn,
      Instant agreedAt,
      List<Goal> goals) {}

  List<FamilyPlan> forFamily(UUID studentId) {
    return plans(
            " where p.student_id = :student and p.status = 'ACTIVE' and p.shared_with_family",
            Map.of("student", studentId))
        .stream()
        .map(p ->
            new FamilyPlan(
                p.id(),
                p.title(),
                p.familySummary(),
                p.classroom(),
                p.reviewOn(),
                p.agreedAt(),
                goals(p.id())))
        .toList();
  }

  void agree(UUID studentId, UUID planId, UUID guardianId) {
    int n =
        jdbc.sql(
                "update support_plan set agreed_at = now(), agreed_by = ? where id = ? and student_id = ?"
                    + " and status = 'ACTIVE' and shared_with_family and agreed_at is null")
            .params(guardianId, planId, studentId)
            .update();
    if (n == 0) {
      throw ApiException.conflict("not_open", "This plan is not waiting for your agreement.");
    }
    audit.record("support.family_agreed", "support_plan", planId.toString(), null, null);
  }
}
