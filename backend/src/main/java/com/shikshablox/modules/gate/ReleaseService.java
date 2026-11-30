package com.shikshablox.modules.gate;

import static com.shikshablox.modules.gate.GateSupport.opt;
import static com.shikshablox.modules.gate.GateSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Who may collect a child, requests to collect early, and the release at the gate. A pass code from
 * an approved request, or an adult on the authorised list whose identity was checked, is needed;
 * anyone else, or a child with a custody restriction, needs a person with authority.
 */
@Service
public class ReleaseService {

  public record Pupil(UUID id, String name, String classLabel, boolean custody, boolean left) {}

  public record Collector(
      String key, String name, String relation, String phone, String source, UUID id) {}

  public record Release(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      LocalDate neededOn,
      LocalTime neededAt,
      String reason,
      String collectorName,
      String collectorRelation,
      String collectorPhone,
      String status,
      String passCode,
      String method,
      String decisionNote,
      boolean fromParent,
      Instant releasedAt,
      String releasedBy) {}

  /** What the gate sees before releasing; the custody note is only for those who handle it. */
  public record Check(
      Pupil student,
      String custodyNote,
      List<Collector> authorised,
      List<String> notAllowed,
      List<Release> today) {}

  public record CollectorInput(String name, String relation, String phone, LocalDate validUntil) {}

  public record ReleaseInput(
      UUID studentId,
      String passCode,
      String collectorKey,
      String otherName,
      Boolean identityChecked,
      String reason) {}

  public record RequestInput(
      UUID studentId,
      LocalDate neededOn,
      LocalTime neededAt,
      String reason,
      String collectorName,
      String collectorRelation,
      String collectorPhone) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final GateSupport support;

  ReleaseService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, GateSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  private static final String PUPIL =
      "select st.id, st.name, c.grade || ' ' || c.section class_label, st.custody_note is not null custody,"
          + " exists (select 1 from gate_release r where r.student_id = st.id and r.needed_on = ? and r.status = 'RELEASED') gone"
          + " from student st"
          + GateSupport.CLASS;

  private static Pupil pupil(ResultSet rs, int i) throws SQLException {
    return new Pupil(
        rs.getObject("id", UUID.class),
        rs.getString("name"),
        rs.getString("class_label"),
        rs.getBoolean("custody"),
        rs.getBoolean("gone"));
  }

  public List<Pupil> search(String q) {
    support.require("pickup_release");
    String term = q == null ? "" : q.trim();
    if (term.length() < 2) {
      return List.of();
    }
    return jdbc.sql(
            PUPIL
                + " where st.status = 'ENROLLED' and (st.name ilike ? or st.admission_no ilike ?) order by st.name limit 15")
        .params(GateSupport.today(), GateSupport.like(term), GateSupport.like(term))
        .query(ReleaseService::pupil)
        .list();
  }

  private Pupil one(UUID studentId) {
    return jdbc.sql(PUPIL + " where st.id = ? and st.status = 'ENROLLED'")
        .params(GateSupport.today(), studentId)
        .query(ReleaseService::pupil)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Student"));
  }

  /** Guardians allowed to collect, early-years pickup adults and others added at the school. */
  private List<Collector> authorised(UUID studentId) {
    List<Collector> out = new ArrayList<>();
    jdbc.sql(
            "select g.id, g.name, initcap(sg.relation), g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id"
                + " where sg.student_id = ? and sg.can_pickup order by sg.is_primary desc, g.name")
        .param(studentId)
        .query((rs, i) ->
            out.add(
                new Collector(
                    "G:" + rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    "GUARDIAN",
                    rs.getObject(1, UUID.class))))
        .list();
    if (support.hasModule("EARLY_YEARS")) {
      jdbc.sql("select id, name, relation, phone from ey_pickup where student_id = ? order by name")
          .param(studentId)
          .query((rs, i) ->
              out.add(
                  new Collector(
                      "E:" + rs.getString(1),
                      rs.getString(2),
                      rs.getString(3),
                      rs.getString(4),
                      "EARLY_YEARS",
                      rs.getObject(1, UUID.class))))
          .list();
    }
    jdbc.sql(
            "select id, name, relation, phone from gate_collector where student_id = ? and (valid_until is null or valid_until >= ?) order by name")
        .params(studentId, GateSupport.today())
        .query((rs, i) ->
            out.add(
                new Collector(
                    "C:" + rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    "ADDED",
                    rs.getObject(1, UUID.class))))
        .list();
    return out;
  }

  private static final String RELEASES =
      "select r.*, st.name student_name, c.grade || ' ' || c.section class_label, u.display_name releaser from gate_release r"
          + " join student st on st.id = r.student_id"
          + GateSupport.CLASS
          + " left join app_user u on u.id = r.released_by";

  private static Release release(ResultSet rs, int i) throws SQLException {
    Timestamp at = rs.getTimestamp("released_at");
    return new Release(
        rs.getObject("id", UUID.class),
        rs.getObject("student_id", UUID.class),
        rs.getString("student_name"),
        rs.getString("class_label"),
        rs.getObject("needed_on", LocalDate.class),
        rs.getObject("needed_at", LocalTime.class),
        rs.getString("reason"),
        rs.getString("collector_name"),
        rs.getString("collector_relation"),
        rs.getString("collector_phone"),
        rs.getString("status"),
        rs.getString("pass_code"),
        rs.getString("method"),
        rs.getString("decision_note"),
        rs.getObject("guardian_id") != null,
        at == null ? null : at.toInstant(),
        rs.getString("releaser"));
  }

  private static Release hidden(Release r) {
    // The gate does not need the code: the person collecting has to bring it.
    return new Release(
        r.id(),
        r.studentId(),
        r.studentName(),
        r.classLabel(),
        r.neededOn(),
        r.neededAt(),
        r.reason(),
        r.collectorName(),
        r.collectorRelation(),
        r.collectorPhone(),
        r.status(),
        null,
        r.method(),
        r.decisionNote(),
        r.fromParent(),
        r.releasedAt(),
        r.releasedBy());
  }

  public Check check(UUID studentId, boolean manager) {
    support.require("pickup_release");
    Pupil p = one(studentId);
    String note =
        manager
            ? jdbc
                .sql("select custody_note from student where id = ?")
                .param(studentId)
                .query((rs, i) -> rs.getString(1))
                .list()
                .stream()
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null)
            : null;
    List<String> notAllowed =
        jdbc.sql(
                "select g.name || ' (' || lower(sg.relation) || ')' from student_guardian sg join guardian g on g.id = sg.guardian_id"
                    + " where sg.student_id = ? and not sg.can_pickup order by g.name")
            .param(studentId)
            .query(String.class)
            .list();
    List<Release> today =
        jdbc
            .sql(
                RELEASES
                    + " where r.student_id = ? and r.needed_on = ? and r.status in ('REQUESTED', 'APPROVED', 'RELEASED') order by r.created_at")
            .params(studentId, GateSupport.today())
            .query(ReleaseService::release)
            .list()
            .stream()
            .map(ReleaseService::hidden)
            .toList();
    return new Check(p, note, authorised(studentId), notAllowed, today);
  }

  public Check addCollector(UUID studentId, CollectorInput in, boolean manager) {
    support.require("pickup_release");
    one(studentId);
    String name = req(in.name(), 120, "Name");
    if (in.validUntil() != null && in.validUntil().isBefore(GateSupport.today())) {
      throw ApiException.badRequest("invalid_date", "The end date has passed.");
    }
    if (authorised(studentId).stream().filter(c -> c.source().equals("ADDED")).count() >= 8) {
      throw ApiException.badRequest("too_many", "Up to 8 added adults per child.");
    }
    jdbc.sql(
            "insert into gate_collector (organization_id, student_id, name, relation, phone, valid_until, added_by) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            name,
            opt(in.relation(), 60, "Relationship"),
            GateSupport.phone(in.phone(), false),
            in.validUntil(),
            support.me())
        .update();
    audit.record("gate.collector_added", "student", studentId.toString(), null, null);
    return check(studentId, manager);
  }

  public Check removeCollector(UUID collectorId, boolean manager) {
    support.require("pickup_release");
    UUID student =
        jdbc.sql("delete from gate_collector where id = ? returning student_id")
            .param(collectorId)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Collector"));
    audit.record("gate.collector_removed", "student", student.toString(), null, null);
    return check(student, manager);
  }

  /** The day's releases and the requests waiting for a decision. */
  public List<Release> list(LocalDate date, boolean codes) {
    support.require("pickup_release");
    LocalDate day = date == null ? GateSupport.today() : date;
    List<Release> out =
        jdbc.sql(
                RELEASES
                    + " where r.needed_on = ? or (r.status = 'REQUESTED' and r.needed_on >= ?) order by r.needed_on, r.needed_at nulls last, st.name")
            .params(day, GateSupport.today())
            .query(ReleaseService::release)
            .list();
    return codes ? out : out.stream().map(ReleaseService::hidden).toList();
  }

  private Release get(UUID id) {
    return jdbc.sql(RELEASES + " where r.id = ?")
        .param(id)
        .query(ReleaseService::release)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Request"));
  }

  private UUID insertRequest(RequestInput in, UUID guardian, String status) {
    one(in.studentId());
    LocalDate day = in.neededOn() == null ? GateSupport.today() : in.neededOn();
    if (day.isBefore(GateSupport.today()) || day.isAfter(GateSupport.today().plusDays(30))) {
      throw ApiException.badRequest("invalid_date", "Choose a day within the next month.");
    }
    long open =
        jdbc.sql(
                "select count(*) from gate_release where student_id = ? and needed_on = ? and status in ('REQUESTED', 'APPROVED', 'RELEASED')")
            .params(in.studentId(), day)
            .query(Long.class)
            .single();
    if (open > 0) {
      throw ApiException.conflict(
          "duplicate", "There is already a collection arranged for that day.");
    }
    return jdbc.sql(
            "insert into gate_release (organization_id, student_id, guardian_id, needed_on, needed_at, reason, collector_name, collector_relation,"
                + " collector_phone, status, pass_code, decided_by, decided_at, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
        .params(
            TenantContext.requireOrganizationId(),
            in.studentId(),
            guardian,
            day,
            in.neededAt(),
            opt(in.reason(), 300, "Reason"),
            req(in.collectorName(), 120, "Who will collect"),
            opt(in.collectorRelation(), 60, "Relationship"),
            GateSupport.phone(in.collectorPhone(), false),
            status,
            status.equals("APPROVED") ? GateRules.code() : null,
            status.equals("APPROVED") ? support.me() : null,
            status.equals("APPROVED") ? Timestamp.from(Instant.now()) : null,
            support.me())
        .query(UUID.class)
        .single();
  }

  /** The office arranges a collection (for example after a parent telephones). */
  public Release arrange(RequestInput in) {
    support.require("collection_requests");
    UUID id =
        tx.execute(t -> {
          UUID out = insertRequest(in, null, "APPROVED");
          audit.record("gate.collection_arranged", "gate_release", out.toString(), null, null);
          return out;
        });
    return get(id);
  }

  public Release decide(UUID id, boolean approve, String note) {
    support.require("collection_requests");
    String why = approve ? opt(note, 300, "Note") : req(note, 300, "Reason");
    tx.executeWithoutResult(t -> {
      int n =
          jdbc.sql(
                  "update gate_release set status = ?, pass_code = ?, decision_note = ?, decided_by = ?, decided_at = now() where id = ? and status = 'REQUESTED'")
              .params(
                  approve ? "APPROVED" : "REJECTED",
                  approve ? GateRules.code() : null,
                  why,
                  support.me(),
                  id)
              .update();
      if (n == 0) {
        throw ApiException.conflict("not_waiting", "This request is no longer waiting.");
      }
      audit.record(
          approve ? "gate.collection_approved" : "gate.collection_refused",
          "gate_release",
          id.toString(),
          null,
          null);
    });
    return get(id);
  }

  public Release cancel(UUID id) {
    support.require("collection_requests");
    if (jdbc.sql(
                "update gate_release set status = 'CANCELLED' where id = ? and status in ('REQUESTED', 'APPROVED')")
            .param(id)
            .update()
        == 0) {
      throw ApiException.conflict("not_open", "This can no longer be cancelled.");
    }
    audit.record("gate.collection_cancelled", "gate_release", id.toString(), null, null);
    return get(id);
  }

  /** Hands a child over and records to whom, how and by whom. */
  public Release release(ReleaseInput in, boolean manager) {
    support.require("pickup_release");
    String reason = opt(in.reason(), 300, "Reason");
    UUID id =
        tx.execute(t -> {
          // The student row is locked so that two gates cannot release the same child.
          jdbc.sql("select id from student where id = ? for update")
              .param(in.studentId())
              .query(UUID.class)
              .list();
          Pupil p = one(in.studentId());
          if (p.left()) {
            throw ApiException.conflict("already_left", p.name() + " has already left today.");
          }
          LocalDate today = GateSupport.today();
          if (in.passCode() != null && !in.passCode().isBlank()) {
            String code = GateRules.clean(in.passCode());
            UUID approved =
                jdbc.sql(
                        "select id from gate_release where student_id = ? and needed_on = ? and status = 'APPROVED' and pass_code = ?")
                    .params(in.studentId(), today, code == null ? "" : code)
                    .query(UUID.class)
                    .optional()
                    .orElseThrow(() ->
                        ApiException.badRequest(
                            "wrong_code", "That code does not match this child today."));
            refuseIf(GateRules.refusal(true, false, p.custody(), manager, reason != null));
            jdbc.sql(
                    "update gate_release set status = 'RELEASED', method = 'PASS_CODE', released_by = ?, released_at = now() where id = ?")
                .params(support.me(), approved)
                .update();
            record(approved, in.studentId(), "PASS_CODE", null);
            return approved;
          }
          Collector who =
              authorised(in.studentId()).stream()
                  .filter(c -> c.key().equals(in.collectorKey()))
                  .findFirst()
                  .orElse(null);
          if (in.collectorKey() != null && !in.collectorKey().isBlank() && who == null) {
            throw ApiException.badRequest(
                "not_authorised", "That person is no longer on the authorised list.");
          }
          String name = who == null ? req(in.otherName(), 120, "Who is collecting") : who.name();
          refuseIf(GateRules.refusal(false, who != null, p.custody(), manager, reason != null));
          if (who != null && !Boolean.TRUE.equals(in.identityChecked())) {
            throw ApiException.badRequest(
                "check_identity", "Check the person's identity and confirm it.");
          }
          String method = who != null && !p.custody() ? "ID_CHECK" : "OVERRIDE";
          // An approved request for today that was collected without its code is closed with it.
          jdbc.sql(
                  "update gate_release set status = 'CANCELLED', decision_note = 'Collected without the code' where student_id = ? and needed_on = ? and status in ('REQUESTED', 'APPROVED')")
              .params(in.studentId(), today)
              .update();
          UUID out;
          try {
            out =
                jdbc.sql(
                        "insert into gate_release (organization_id, student_id, needed_on, reason, collector_name, collector_relation, collector_phone,"
                            + " status, method, released_by, released_at, created_by) values (?, ?, ?, ?, ?, ?, ?, 'RELEASED', ?, ?, now(), ?) returning id")
                    .params(
                        TenantContext.requireOrganizationId(),
                        in.studentId(),
                        today,
                        reason,
                        name,
                        who == null ? null : who.relation(),
                        who == null ? null : who.phone(),
                        method,
                        support.me(),
                        support.me())
                    .query(UUID.class)
                    .single();
          } catch (DuplicateKeyException e) {
            throw ApiException.conflict("already_left", p.name() + " has already left today.");
          }
          record(out, in.studentId(), method, reason);
          return out;
        });
    return hidden(get(id));
  }

  private static void refuseIf(String refusal) {
    if (refusal != null) {
      throw ApiException.conflict("not_released", refusal);
    }
  }

  private void record(UUID release, UUID student, String method, String reason) {
    audit.record(
        "gate.child_released",
        "gate_release",
        release.toString(),
        null,
        reason == null
            ? Map.of("student", student.toString(), "method", method)
            : Map.of("student", student.toString(), "method", method, "reason", reason));
  }

  // ------------------------------------------------------------------ the parent portal

  public record FamilyView(List<String> authorised, List<Release> requests) {}

  /** What a parent sees for one child; null when the school does not use early collection. */
  public FamilyView forStudent(UUID studentId) {
    if (!support.has("collection_requests")) {
      return null;
    }
    return new FamilyView(
        authorised(studentId).stream().map(Collector::name).distinct().toList(),
        jdbc.sql(
                RELEASES
                    + " where r.student_id = ? and r.needed_on >= ? order by r.needed_on, r.created_at")
            .params(studentId, GateSupport.today().minusDays(7))
            .query(ReleaseService::release)
            .list());
  }

  /** A parent asks for a child to be collected; the school decides. */
  public void request(UUID guardianId, RequestInput in) {
    support.require("collection_requests");
    long mine =
        jdbc.sql("select count(*) from student_guardian where guardian_id = ? and student_id = ?")
            .params(guardianId, in.studentId())
            .query(Long.class)
            .single();
    if (mine == 0) {
      throw ApiException.notFound("Student");
    }
    req(in.reason(), 300, "Reason");
    tx.executeWithoutResult(t -> {
      UUID id = insertRequest(in, guardianId, "REQUESTED");
      audit.record("gate.collection_requested", "gate_release", id.toString(), null, null);
    });
  }

  public void withdraw(UUID guardianId, UUID releaseId) {
    support.require("collection_requests");
    int n =
        jdbc.sql(
                "update gate_release r set status = 'CANCELLED' where r.id = ? and r.status in ('REQUESTED', 'APPROVED')"
                    + " and exists (select 1 from student_guardian sg where sg.student_id = r.student_id and sg.guardian_id = ?)")
            .params(releaseId, guardianId)
            .update();
    if (n == 0) {
      throw ApiException.notFound("Request");
    }
    audit.record("gate.collection_withdrawn", "gate_release", releaseId.toString(), null, null);
  }
}
