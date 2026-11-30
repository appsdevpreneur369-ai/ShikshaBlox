package com.shikshablox.modules.health;

import static com.shikshablox.modules.health.HealthSupport.oneOf;
import static com.shikshablox.modules.health.HealthSupport.opt;
import static com.shikshablox.modules.health.HealthSupport.req;

import com.shikshablox.modules.comms.BroadcastService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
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

/** The nurse's visit log and the notice to parents. */
@Service
public class VisitService {

  private static final Set<String> OUTCOMES =
      Set.of("BACK_TO_CLASS", "RESTING", "SENT_HOME", "HOSPITAL");
  static final String TEMPLATE = "health_room_notice";
  static final String DEFAULT_BODY = "Dear {{name}}, {{title}}. {{details}} {{link}}";

  public record Visit(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      Instant arrivedAt,
      String complaint,
      String observations,
      BigDecimal temperature,
      String treatment,
      String outcome,
      Instant leftAt,
      Instant parentToldAt,
      String recordedBy) {}

  public record VisitInput(
      UUID studentId,
      String complaint,
      String observations,
      BigDecimal temperature,
      String treatment) {}

  public record Closing(String observations, String treatment, String outcome) {}

  /** Whether a notice was queued, and if not why. */
  public record Told(Visit visit, boolean sent, String reason) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final HealthSupport support;
  private final BroadcastService broadcasts;

  VisitService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      HealthSupport support,
      @Lazy BroadcastService broadcasts) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.broadcasts = broadcasts;
  }

  static final String SELECT =
      "select v.*, st.name student_name, c.grade || ' ' || c.section class_label, u.display_name recorder from health_visit v"
          + " join student st on st.id = v.student_id"
          + HealthSupport.CLASS
          + " left join app_user u on u.id = v.recorded_by";

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }

  static Visit map(ResultSet rs, int i) throws SQLException {
    return new Visit(
        rs.getObject("id", UUID.class),
        rs.getObject("student_id", UUID.class),
        rs.getString("student_name"),
        rs.getString("class_label"),
        instant(rs, "arrived_at"),
        rs.getString("complaint"),
        rs.getString("observations"),
        rs.getBigDecimal("temperature"),
        rs.getString("treatment"),
        rs.getString("outcome"),
        instant(rs, "left_at"),
        instant(rs, "parent_told_at"),
        rs.getString("recorder"));
  }

  /** Everyone still in the health room, and the visits of one day. */
  public List<Visit> day(LocalDate date) {
    support.require("nurse_visits");
    LocalDate d = date == null ? HealthSupport.today() : date;
    List<Visit> out =
        jdbc.sql(
                SELECT
                    + " where v.left_at is null or (v.arrived_at at time zone 'Asia/Kolkata')::date = ? order by v.left_at is not null, v.arrived_at desc")
            .param(d)
            .query(VisitService::map)
            .list();
    audit.record("health.visits_viewed", "health_visit", d.toString(), null, null);
    return out;
  }

  Visit get(UUID id) {
    return jdbc.sql(SELECT + " where v.id = ?")
        .param(id)
        .query(VisitService::map)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Visit"));
  }

  private static BigDecimal temperature(BigDecimal t) {
    if (t == null) {
      return null;
    }
    if (t.compareTo(BigDecimal.valueOf(30)) < 0 || t.compareTo(BigDecimal.valueOf(45)) > 0) {
      throw ApiException.badRequest("invalid_value", "Temperature is in Celsius, from 30 to 45.");
    }
    return t.setScale(1, RoundingMode.HALF_UP);
  }

  public Visit arrive(VisitInput in) {
    support.require("nurse_visits");
    String complaint = req(in.complaint(), 300, "Complaint");
    BigDecimal heat = temperature(in.temperature());
    UUID id =
        tx.execute(t -> {
          // Locked so that two people cannot open two visits for the same child.
          jdbc.sql("select id from student where id = ? and status = 'ENROLLED' for update")
              .param(in.studentId())
              .query(UUID.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Student"));
          if (jdbc.sql("select count(*) from health_visit where student_id = ? and left_at is null")
                  .param(in.studentId())
                  .query(Long.class)
                  .single()
              > 0) {
            throw ApiException.conflict(
                "already_here", "This child is already recorded as in the health room.");
          }
          UUID out =
              jdbc.sql(
                      "insert into health_visit (organization_id, student_id, complaint, observations, temperature, treatment, recorded_by)"
                          + " values (?, ?, ?, ?, ?, ?, ?) returning id")
                  .params(
                      TenantContext.requireOrganizationId(),
                      in.studentId(),
                      complaint,
                      opt(in.observations(), 2000, "Observations"),
                      heat,
                      opt(in.treatment(), 1000, "Care given"),
                      support.me())
                  .query(UUID.class)
                  .single();
          audit.record("health.visit_opened", "health_visit", out.toString(), null, null);
          return out;
        });
    return get(id);
  }

  /** Records how the visit ended. */
  public Visit leave(UUID id, Closing in) {
    support.require("nurse_visits");
    String outcome = oneOf(in.outcome(), OUTCOMES, "outcome");
    tx.executeWithoutResult(t -> {
      int n =
          jdbc.sql(
                  "update health_visit set observations = coalesce(?, observations), treatment = coalesce(?, treatment), outcome = ?, left_at = now()"
                      + " where id = ? and left_at is null")
              .params(
                  opt(in.observations(), 2000, "Observations"),
                  opt(in.treatment(), 1000, "Care given"),
                  outcome,
                  id)
              .update();
      if (n == 0) {
        throw ApiException.conflict("closed", "This visit has already ended.");
      }
      audit.record(
          "health.visit_closed", "health_visit", id.toString(), null, Map.of("outcome", outcome));
    });
    return get(id);
  }

  /**
   * Queues a short notice to the guardians. It says that the child visited the health room, never
   * why: details are for a telephone call.
   */
  public Told tellParents(UUID id) {
    support.require("health_notices");
    Visit v = get(id);
    if (v.parentToldAt() != null) {
      throw ApiException.conflict("already_sent", "A notice has already been sent for this visit.");
    }
    if (!support.hasModule("COMMS")) {
      return new Told(v, false, "Messaging is not part of your plan. Please telephone.");
    }
    List<String> phones =
        jdbc.sql(
                "select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = ? and g.phone is not null")
            .param(v.studentId())
            .query(String.class)
            .list();
    BroadcastService.AlertResult r =
        tx.execute(t -> {
          BroadcastService.AlertResult result =
              broadcasts.alert(
                  v.studentName() + " visited the school health room today",
                  "Please check the parent portal or telephone the school.",
                  TEMPLATE,
                  DEFAULT_BODY,
                  phones);
          if (result.broadcastId() != null) {
            jdbc.sql("update health_visit set parent_told_at = now() where id = ?")
                .param(id)
                .update();
            audit.record("health.parents_told", "health_visit", id.toString(), null, null);
          }
          return result;
        });
    return new Told(get(id), r.broadcastId() != null, r.skippedReason());
  }

  /** The nurse telephoned: note that the parents know. */
  public Visit toldByPhone(UUID id) {
    support.require("nurse_visits");
    if (jdbc.sql(
                "update health_visit set parent_told_at = now() where id = ? and parent_told_at is null")
            .param(id)
            .update()
        == 0) {
      throw ApiException.conflict("already_sent", "Parents are already recorded as informed.");
    }
    audit.record("health.parents_telephoned", "health_visit", id.toString(), null, null);
    return get(id);
  }
}
