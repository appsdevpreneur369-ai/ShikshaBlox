package com.shikshablox.modules.assistant;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Drafting help: asking, the evidence behind it, approval and the monthly limit. */
@Service
public class AssistantService {

  static final String MODULE = "AI_COPILOT";

  public record Settings(boolean enabled, int monthlyLimit) {}

  public record Draft(
      UUID id,
      String task,
      String student,
      String request,
      List<String> evidence,
      String draft,
      String finalText,
      String status,
      String provider,
      Instant createdAt) {}

  public record Home(
      Settings settings,
      long usedThisMonth,
      String provider,
      List<String> tasks,
      List<Draft> mine) {}

  public record Ask(String task, String points, String tone, UUID studentId) {}

  private static final Map<String, String> FEATURE =
      Map.of(
          "NOTICE", "ai_drafting",
          "PARENT_MESSAGE", "ai_drafting",
          "REPORT_COMMENT", "ai_report_comments",
          "LESSON_OUTLINE", "ai_lesson_support");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final AiProvider provider;

  AssistantService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      AiProvider provider) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.provider = provider;
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static UUID me() {
    return TenantContext.userId().orElseThrow(() -> ApiException.notFound("Account"));
  }

  private Settings settings() {
    return jdbc.sql("select enabled, monthly_limit from ai_settings")
        .query((rs, i) -> new Settings(rs.getBoolean(1), rs.getInt(2)))
        .optional()
        .orElse(new Settings(true, 200));
  }

  private long used() {
    return jdbc.sql("select count(*) from ai_draft where created_at >= ?::date")
        .param(Inputs.today().withDayOfMonth(1))
        .query(Long.class)
        .single();
  }

  private static List<String> lines(String text) {
    return text == null
        ? List.of()
        : Arrays.stream(text.split("\\r?\\n")).map(String::trim).filter(l -> !l.isEmpty()).toList();
  }

  private List<Draft> drafts(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select d.id, d.task, s.name, d.request, d.evidence, d.draft, d.final_text, d.status, d.provider, d.created_at"
                + " from ai_draft d left join student s on s.id = d.student_id"
                + where
                + " order by d.created_at desc limit 30")
        .params(params)
        .query((rs, i) ->
            new Draft(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                lines(rs.getString(5)),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9),
                rs.getTimestamp(10).toInstant()))
        .list();
  }

  public Home home() {
    require();
    return new Home(
        settings(),
        used(),
        provider.name(),
        FEATURE.keySet().stream()
            .filter(k -> entitlements.hasFeature(MODULE, FEATURE.get(k)))
            .sorted()
            .toList(),
        drafts(" where d.author_id = :me", Map.of("me", me())));
  }

  /** Facts the school already holds, in words; nothing that identifies the family. */
  private List<String> evidence(UUID student) {
    List<String> facts = new ArrayList<>();
    if (entitlements.hasModule("ATTENDANCE")) {
      jdbc.sql(
              "select round(count(*) filter (where m.status in ('P', 'L')) * 100.0 / nullif(count(*), 0))::int"
                  + " from attendance_mark m join attendance_session s on s.id = m.session_id where m.student_id = ? and s.date > ?")
          .params(student, Inputs.today().minusDays(90))
          .query((rs, i) -> rs.getString(1) == null ? "" : rs.getString(1))
          .optional()
          .filter(v -> !v.isEmpty())
          .ifPresent(v -> facts.add("Attendance over the last 90 days was " + v + "%"));
    }
    if (entitlements.hasModule("BEHAVIOUR")) {
      List<String> praise =
          jdbc.sql(
                  "select lower(k.name) from behaviour_entry b join behaviour_category k on k.id = b.category_id"
                      + " where b.student_id = ? and b.kind = 'POSITIVE' and b.cancelled_at is null and b.happened_on > ?"
                      + " group by k.name order by count(*) desc limit 2")
              .params(student, Inputs.today().minusDays(120))
              .query(String.class)
              .list();
      if (!praise.isEmpty()) {
        facts.add("Teachers have noted " + String.join(" and ", praise));
      }
    }
    if (entitlements.hasModule("ACTIVITIES")) {
      List<String> won =
          jdbc.sql(
                  "select title from activity_achievement where student_id = ? and achieved_on > ? order by achieved_on desc limit 2")
              .params(student, Inputs.today().minusDays(180))
              .query(String.class)
              .list();
      if (!won.isEmpty()) {
        facts.add("Achievements include " + String.join(" and ", won));
      }
    }
    return facts;
  }

  public Home ask(Ask in) {
    require();
    String task = Inputs.oneOf(in.task(), FEATURE.keySet(), "kind of draft");
    if (!entitlements.hasFeature(MODULE, FEATURE.get(task))) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "feature_not_in_plan", "This is not part of your plan.");
    }
    String points = in.points() == null ? "" : in.points().trim();
    if (points.length() > 2000) {
      throw ApiException.badRequest("too_long", "Keep the points under 2,000 characters.");
    }
    String tone = "FORMAL".equals(in.tone()) ? "FORMAL" : "FRIENDLY";
    String firstName = null;
    List<String> facts = List.of();
    if (task.equals("REPORT_COMMENT")) {
      UUID student = Inputs.need(in.studentId(), "Student");
      firstName =
          jdbc.sql("select split_part(name, ' ', 1) from student where id = ?")
              .param(student)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Student"));
      facts = evidence(student);
    } else {
      Inputs.req(points, 2000, "Your points");
    }
    AiProvider.Request request =
        new AiProvider.Request(task, lines(points), tone, firstName, facts);
    if (task.equals("REPORT_COMMENT") && facts.isEmpty() && lines(points).isEmpty()) {
      throw ApiException.conflict(
          "nothing_to_say", "There is nothing recorded yet. Write a point or two of your own.");
    }
    List<String> evidence = facts;
    tx.executeWithoutResult(t -> {
      jdbc.sql("select pg_advisory_xact_lock(hashtext('ai' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      Settings s = settings();
      if (!s.enabled()) {
        throw ApiException.conflict("off", "The school has switched drafting help off.");
      }
      if (used() >= s.monthlyLimit()) {
        throw ApiException.conflict(
            "limit", "This month's limit of " + s.monthlyLimit() + " drafts is used up.");
      }
      String draft = provider.write(request);
      jdbc.sql(
              "insert into ai_draft (organization_id, task, student_id, request, evidence, draft, provider, author_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              task,
              task.equals("REPORT_COMMENT") ? in.studentId() : null,
              points,
              evidence.isEmpty() ? null : String.join("\n", evidence),
              draft,
              provider.name(),
              me())
          .update();
      audit.record("assistant.drafted", "ai_draft", task, null, null);
    });
    return home();
  }

  /** The writer approves their own wording, or throws the draft away. Nothing is published. */
  public Home decide(UUID id, boolean approve, String text) {
    require();
    String finalText = approve ? Inputs.req(text, 8000, "The text") : null;
    int n =
        jdbc.sql(
                "update ai_draft set status = ?, final_text = ?, decided_at = now() where id = ? and author_id = ? and status = 'DRAFT'")
            .params(approve ? "APPROVED" : "DISCARDED", finalText, id, me())
            .update();
    if (n == 0) {
      throw ApiException.conflict("closed", "This draft is not waiting for your decision.");
    }
    audit.record(
        approve ? "assistant.approved" : "assistant.discarded",
        "ai_draft",
        id.toString(),
        null,
        null);
    return home();
  }

  public Home save(Settings in) {
    require();
    jdbc.sql(
            "insert into ai_settings (organization_id, enabled, monthly_limit) values (?, ?, ?)"
                + " on conflict (organization_id) do update set enabled = excluded.enabled, monthly_limit = excluded.monthly_limit")
        .params(
            TenantContext.requireOrganizationId(),
            in.enabled(),
            Inputs.between(in.monthlyLimit(), 0, 100000, "Monthly limit"))
        .update();
    audit.record(
        "assistant.settings",
        "ai_settings",
        "school",
        null,
        Map.of("enabled", in.enabled(), "limit", in.monthlyLimit()));
    return home();
  }

  static Set<String> tasks() {
    return FEATURE.keySet();
  }
}
