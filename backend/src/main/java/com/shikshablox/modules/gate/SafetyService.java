package com.shikshablox.modules.gate;

import static com.shikshablox.modules.gate.GateSupport.oneOf;
import static com.shikshablox.modules.gate.GateSupport.opt;
import static com.shikshablox.modules.gate.GateSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The incident log and the emergency headcount. */
@Service
public class SafetyService {

  private static final Set<String> KINDS =
      Set.of(
          "UNAUTHORISED_PICKUP",
          "WATCH_LIST",
          "TRESPASS",
          "INJURY",
          "AGGRESSION",
          "LOST_CHILD",
          "VEHICLE",
          "EMERGENCY",
          "OTHER");
  private static final Set<String> STATES = Set.of("UNKNOWN", "SAFE", "MISSING", "NOT_ON_SITE");

  public record Note(String note, String by, Instant at) {}

  public record Incident(
      UUID id,
      String kind,
      Instant occurredAt,
      String description,
      String student,
      String status,
      String reportedBy,
      List<Note> notes) {}

  public record IncidentInput(
      String kind, Instant occurredAt, String description, UUID studentId) {}

  public record Person(
      UUID id, String type, String name, String group, String state, String markedBy) {}

  public record Muster(
      UUID id,
      String kind,
      Instant startedAt,
      String startedBy,
      Instant endedAt,
      String note,
      int total,
      int safe,
      int missing,
      int notOnSite,
      int unknown,
      List<Person> people) {}

  public record Mark(UUID id, String state) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final GateSupport support;

  SafetyService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, GateSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  // ------------------------------------------------------------------ incidents

  private static Instant instant(Timestamp t) {
    return t == null ? null : t.toInstant();
  }

  private List<Note> notes(UUID incident) {
    return jdbc.sql(
            "select n.note, u.display_name, n.created_at from gate_incident_note n left join app_user u on u.id = n.added_by where n.incident_id = ? order by n.created_at")
        .param(incident)
        .query((rs, i) -> new Note(rs.getString(1), rs.getString(2), instant(rs.getTimestamp(3))))
        .list();
  }

  /** The log, open ones first; for the people who handle incidents. */
  public List<Incident> incidents(String status) {
    support.require("gate_incidents");
    String only =
        status == null || status.isBlank()
            ? null
            : oneOf(status, Set.of("OPEN", "CLOSED"), "status");
    String sql =
        "select i.*, s.name student, u.display_name reporter from gate_incident i left join student s on s.id = i.student_id"
            + " left join app_user u on u.id = i.reported_by"
            + (only == null ? "" : " where i.status = ?")
            + " order by i.status desc, i.occurred_at desc limit 200";
    var query = only == null ? jdbc.sql(sql) : jdbc.sql(sql).param(only);
    List<Incident> out =
        query
            .query((rs, i) ->
                new Incident(
                    rs.getObject("id", UUID.class),
                    rs.getString("kind"),
                    instant(rs.getTimestamp("occurred_at")),
                    rs.getString("description"),
                    rs.getString("student"),
                    rs.getString("status"),
                    rs.getString("reporter"),
                    List.of()))
            .list()
            .stream()
            .map(x ->
                new Incident(
                    x.id(),
                    x.kind(),
                    x.occurredAt(),
                    x.description(),
                    x.student(),
                    x.status(),
                    x.reportedBy(),
                    notes(x.id())))
            .toList();
    audit.record("gate.incidents_viewed", "gate_incident", "list", null, null);
    return out;
  }

  /** Anyone on gate duty can report; the entry cannot be changed afterwards. */
  public UUID report(IncidentInput in) {
    support.require("gate_incidents");
    String kind = oneOf(in.kind(), KINDS, "kind of incident");
    String what = req(in.description(), 2000, "What happened");
    Instant at = in.occurredAt() == null ? Instant.now() : in.occurredAt();
    if (at.isAfter(Instant.now().plus(Duration.ofMinutes(5)))
        || at.isBefore(Instant.now().minus(Duration.ofDays(30)))) {
      throw ApiException.badRequest("invalid_date", "Check when it happened.");
    }
    if (in.studentId() != null
        && jdbc.sql("select count(*) from student where id = ?")
                .param(in.studentId())
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.notFound("Student");
    }
    return tx.execute(t -> {
      UUID id =
          jdbc.sql(
                  "insert into gate_incident (organization_id, kind, occurred_at, description, student_id, reported_by) values (?, ?, ?, ?, ?, ?) returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  kind,
                  Timestamp.from(at),
                  what,
                  in.studentId(),
                  support.me())
              .query(UUID.class)
              .single();
      audit.record(
          "gate.incident_reported", "gate_incident", id.toString(), null, Map.of("kind", kind));
      return id;
    });
  }

  /** Adds a follow-up note, and closes the incident when asked. */
  public void followUp(UUID id, String note, boolean close) {
    support.require("gate_incidents");
    String text = req(note, 1000, "Note");
    tx.executeWithoutResult(t -> {
      String status =
          jdbc.sql("select status from gate_incident where id = ? for update")
              .param(id)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Incident"));
      jdbc.sql(
              "insert into gate_incident_note (organization_id, incident_id, note, added_by) values (?, ?, ?, ?)")
          .params(TenantContext.requireOrganizationId(), id, text, support.me())
          .update();
      if (close && status.equals("OPEN")) {
        jdbc.sql("update gate_incident set status = 'CLOSED' where id = ?").param(id).update();
        audit.record("gate.incident_closed", "gate_incident", id.toString(), null, null);
      }
    });
  }

  // ------------------------------------------------------------------ emergency headcount

  private UUID open() {
    return jdbc.sql("select id from gate_muster where ended_at is null")
        .query(UUID.class)
        .optional()
        .orElse(null);
  }

  private Muster load(UUID id) {
    List<Person> people =
        jdbc.sql(
                "select p.*, u.display_name from gate_muster_person p left join app_user u on u.id = p.marked_by where p.muster_id = ? order by p.group_label, p.name")
            .param(id)
            .query((rs, i) ->
                new Person(
                    rs.getObject("id", UUID.class),
                    rs.getString("person_type"),
                    rs.getString("name"),
                    rs.getString("group_label"),
                    rs.getString("state"),
                    rs.getString("display_name")))
            .list();
    return jdbc.sql(
            "select m.*, u.display_name from gate_muster m left join app_user u on u.id = m.started_by where m.id = ?")
        .param(id)
        .query((rs, i) ->
            new Muster(
                id,
                rs.getString("kind"),
                instant(rs.getTimestamp("started_at")),
                rs.getString("display_name"),
                instant(rs.getTimestamp("ended_at")),
                rs.getString("note"),
                people.size(),
                count(people, "SAFE"),
                count(people, "MISSING"),
                count(people, "NOT_ON_SITE"),
                count(people, "UNKNOWN"),
                people))
        .single();
  }

  private static int count(List<Person> people, String state) {
    return (int) people.stream().filter(p -> p.state().equals(state)).count();
  }

  /** The headcount in progress, or null. */
  public Muster current() {
    support.require("emergency_muster");
    UUID id = open();
    return id == null ? null : load(id);
  }

  /**
   * Starts a headcount with everyone who may be on site: students not recorded absent, on leave or
   * collected today, staff not marked away, and visitors inside.
   */
  public Muster start(String kind) {
    support.require("emergency_muster");
    String what = oneOf(kind, Set.of("DRILL", "EMERGENCY"), "kind");
    UUID org = TenantContext.requireOrganizationId();
    LocalDate today = GateSupport.today();
    UUID id =
        tx.execute(t -> {
          UUID muster;
          try {
            muster =
                jdbc.sql(
                        "insert into gate_muster (organization_id, kind, started_by) values (?, ?, ?) returning id")
                    .params(org, what, support.me())
                    .query(UUID.class)
                    .single();
          } catch (DuplicateKeyException e) {
            throw ApiException.conflict("running", "A headcount is already in progress.");
          }
          jdbc.sql(
                  "insert into gate_muster_person (organization_id, muster_id, person_type, ref_id, name, group_label)"
                      + " select ?, ?, 'STUDENT', st.id, st.name, coalesce(c.grade || ' ' || c.section, 'No class') from student st"
                      + GateSupport.CLASS
                      + " where st.status = 'ENROLLED'"
                      // Marked absent or on leave in every session taken today.
                      + " and not exists (select 1 from attendance_mark m join attendance_session s on s.id = m.session_id"
                      + " where m.student_id = st.id and s.date = ? having count(*) > 0 and bool_and(m.status in ('A', 'LV')))"
                      + " and not exists (select 1 from leave_request l where l.student_id = st.id and l.status = 'APPROVED' and ? between l.from_date and l.to_date)"
                      + " and not exists (select 1 from gate_release r where r.student_id = st.id and r.needed_on = ? and r.status = 'RELEASED')")
              .params(org, muster, today, today, today)
              .update();
          if (support.hasModule("STAFF_HR")) {
            jdbc.sql(
                    "insert into gate_muster_person (organization_id, muster_id, person_type, ref_id, name, group_label)"
                        + " select ?, ?, 'STAFF', s.id, s.name, 'Staff' from staff s where s.status = 'ACTIVE' and not exists"
                        + " (select 1 from staff_attendance a where a.staff_id = s.id and a.date = ? and a.status in ('A', 'LV'))")
                .params(org, muster, today)
                .update();
          }
          jdbc.sql(
                  "insert into gate_muster_person (organization_id, muster_id, person_type, ref_id, name, group_label)"
                      + " select ?, ?, 'VISITOR', v.id, v.visitor_name || case when v.people > 1 then ' (+' || (v.people - 1) || ')' else '' end, 'Visitors'"
                      + " from gate_visit v where v.status = 'INSIDE'")
              .params(org, muster)
              .update();
          audit.record(
              "gate.muster_started", "gate_muster", muster.toString(), null, Map.of("kind", what));
          return muster;
        });
    return load(id);
  }

  public Muster mark(UUID musterId, List<Mark> marks) {
    support.require("emergency_muster");
    if (marks == null || marks.isEmpty() || marks.size() > 2000) {
      throw ApiException.badRequest("missing_field", "Nothing to save.");
    }
    if (!musterId.equals(open())) {
      throw ApiException.conflict("ended", "This headcount has ended.");
    }
    tx.executeWithoutResult(t -> {
      for (Mark m : marks) {
        jdbc.sql(
                "update gate_muster_person set state = ?, marked_by = ?, marked_at = now() where id = ? and muster_id = ?")
            .params(oneOf(m.state(), STATES, "state"), support.me(), m.id(), musterId)
            .update();
      }
    });
    return load(musterId);
  }

  /** Ends the headcount. Anyone still unaccounted for has to be explained. */
  public Muster end(UUID musterId, String note) {
    support.require("emergency_muster");
    String text = opt(note, 500, "Note");
    tx.executeWithoutResult(t -> {
      if (!musterId.equals(open())) {
        throw ApiException.conflict("ended", "This headcount has ended.");
      }
      Muster m = load(musterId);
      int open = m.unknown() + m.missing();
      if (open > 0 && text == null) {
        throw ApiException.conflict(
            "unaccounted",
            open + " person(s) are missing or not yet counted. Write what happened to end anyway.");
      }
      jdbc.sql("update gate_muster set ended_at = now(), ended_by = ?, note = ? where id = ?")
          .params(support.me(), text, musterId)
          .update();
      audit.record(
          "gate.muster_ended",
          "gate_muster",
          musterId.toString(),
          null,
          Map.of("unaccounted", open));
    });
    return load(musterId);
  }
}
