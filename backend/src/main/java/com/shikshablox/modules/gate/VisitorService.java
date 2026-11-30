package com.shikshablox.modules.gate;

import static com.shikshablox.modules.gate.GateSupport.oneOf;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Visitor passes, check-in and check-out, and the watch list. */
@Service
public class VisitorService {

  private static final Set<String> PAPERS =
      Set.of("AADHAAR", "DRIVING_LICENCE", "VOTER_ID", "PASSPORT", "WORK_ID", "OTHER", "NONE");

  public record Visit(
      UUID id,
      String passCode,
      String visitorName,
      String phone,
      String company,
      String purpose,
      String host,
      LocalDate expectedOn,
      int people,
      String vehicleNo,
      String status,
      String idSeen,
      String badgeNo,
      String note,
      Instant checkedInAt,
      Instant checkedOutAt) {}

  public record VisitInput(
      String visitorName,
      String phone,
      String company,
      String purpose,
      UUID hostUserId,
      String hostName,
      LocalDate expectedOn,
      Integer people,
      String vehicleNo) {}

  /** What the gate records on arrival; the override reason is only for a watch list match. */
  public record Arrival(String idSeen, String badgeNo, String vehicleNo, String overrideReason) {}

  public record Watch(
      UUID id, String name, String phone, String reason, boolean active, String addedBy) {}

  public record WatchInput(String name, String phone, String reason, Boolean active) {}

  public record Gate(
      List<Visit> expected, List<Visit> inside, List<Visit> done, List<Host> hosts) {}

  public record Host(UUID userId, String name) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final GateSupport support;

  VisitorService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, GateSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  private static final String SELECT =
      "select v.*, coalesce(u.display_name, v.host_name) host from gate_visit v left join app_user u on u.id = v.host_user_id";

  private static Visit map(ResultSet rs, int i) throws SQLException {
    Timestamp in = rs.getTimestamp("checked_in_at");
    Timestamp out = rs.getTimestamp("checked_out_at");
    return new Visit(
        rs.getObject("id", UUID.class),
        rs.getString("pass_code"),
        rs.getString("visitor_name"),
        rs.getString("phone"),
        rs.getString("company"),
        rs.getString("purpose"),
        rs.getString("host"),
        rs.getObject("expected_on", LocalDate.class),
        rs.getInt("people"),
        rs.getString("vehicle_no"),
        rs.getString("status"),
        rs.getString("id_seen"),
        rs.getString("badge_no"),
        rs.getString("note"),
        in == null ? null : in.toInstant(),
        out == null ? null : out.toInstant());
  }

  public List<Host> hosts() {
    support.requireModule();
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role <> 'VIEWER' and u.status = 'ACTIVE' order by u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> new Host(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  /** Today at the gate: who is expected, who is inside (from any day) and who has left. */
  public Gate today() {
    support.require("visitor_passes");
    LocalDate today = GateSupport.today();
    return new Gate(
        jdbc.sql(
                SELECT + " where v.status = 'EXPECTED' and v.expected_on = ? order by v.created_at")
            .param(today)
            .query(VisitorService::map)
            .list(),
        jdbc.sql(SELECT + " where v.status = 'INSIDE' order by v.checked_in_at")
            .query(VisitorService::map)
            .list(),
        jdbc.sql(
                SELECT
                    + " where v.status in ('LEFT', 'DENIED') and v.expected_on = ? order by coalesce(v.checked_out_at, v.created_at) desc limit 200")
            .param(today)
            .query(VisitorService::map)
            .list(),
        hosts());
  }

  public Visit get(UUID id) {
    support.require("visitor_passes");
    return jdbc.sql(SELECT + " where v.id = ?")
        .param(id)
        .query(VisitorService::map)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Visitor pass"));
  }

  /** Finds a pass that can still be used, by its code. */
  public Visit byCode(String typed) {
    support.require("visitor_passes");
    String code = GateRules.clean(typed);
    if (code == null) {
      throw ApiException.badRequest("invalid_code", "A pass code has six letters and numbers.");
    }
    return jdbc.sql(SELECT + " where v.pass_code = ? and v.status in ('EXPECTED', 'INSIDE')")
        .param(code)
        .query(VisitorService::map)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Visitor pass"));
  }

  /** Registers an expected visitor and gives them a pass code. */
  public Visit register(VisitInput in) {
    support.require("visitor_passes");
    String name = req(in.visitorName(), 120, "Visitor's name");
    String phone = GateSupport.phone(in.phone(), false);
    String purpose = req(in.purpose(), 200, "Purpose");
    LocalDate day = in.expectedOn() == null ? GateSupport.today() : in.expectedOn();
    if (day.isBefore(GateSupport.today()) || day.isAfter(GateSupport.today().plusDays(60))) {
      throw ApiException.badRequest("invalid_date", "Choose a day within the next two months.");
    }
    int people = in.people() == null ? 1 : in.people();
    if (people < 1 || people > 50) {
      throw ApiException.badRequest("invalid_value", "A pass covers 1 to 50 people.");
    }
    if (in.hostUserId() != null
        && hosts().stream().noneMatch(h -> h.userId().equals(in.hostUserId()))) {
      throw ApiException.badRequest("invalid_value", "Choose a host from your staff.");
    }
    UUID id =
        tx.execute(t -> {
          // A code in use is simply drawn again.
          for (int attempt = 0; attempt < 8; attempt++) {
            var made =
                jdbc.sql(
                        "insert into gate_visit (organization_id, pass_code, visitor_name, phone, company, purpose, host_user_id, host_name,"
                            + " expected_on, people, vehicle_no, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                            + " on conflict (organization_id, pass_code) where status in ('EXPECTED', 'INSIDE') do nothing returning id")
                    .params(
                        TenantContext.requireOrganizationId(),
                        GateRules.code(),
                        name,
                        phone,
                        opt(in.company(), 120, "Company"),
                        purpose,
                        in.hostUserId(),
                        opt(in.hostName(), 120, "Person to meet"),
                        day,
                        people,
                        opt(in.vehicleNo(), 20, "Vehicle number"),
                        support.me())
                    .query(UUID.class)
                    .optional();
            if (made.isPresent()) {
              audit.record(
                  "gate.visitor_registered", "gate_visit", made.get().toString(), null, null);
              return made.get();
            }
          }
          throw ApiException.conflict("try_again", "Please try again.");
        });
    return get(id);
  }

  private Visit locked(UUID id) {
    jdbc.sql("select id from gate_visit where id = ? for update")
        .param(id)
        .query(UUID.class)
        .list();
    return get(id);
  }

  private List<Watch> matches(String name, String phone) {
    return watchList(true).stream()
        .filter(w -> GateRules.matches(name, phone, w.name(), w.phone()))
        .toList();
  }

  /** Lets a visitor in. Someone on the watch list needs a manager and a reason. */
  public Visit checkIn(UUID id, Arrival in, boolean manager) {
    support.require("visitor_passes");
    String paper =
        in.idSeen() == null || in.idSeen().isBlank()
            ? "NONE"
            : oneOf(in.idSeen(), PAPERS, "identity paper");
    String badge = opt(in.badgeNo(), 20, "Badge number");
    String vehicle = opt(in.vehicleNo(), 20, "Vehicle number");
    String reason = opt(in.overrideReason(), 200, "Reason");
    Visit v = get(id);
    List<Watch> hits = support.has("watch_list") ? matches(v.visitorName(), v.phone()) : List.of();
    if (!hits.isEmpty() && (!manager || reason == null)) {
      // Recorded even though entry is refused: the attempt matters. Trying again with the same
      // pass does not add another entry.
      String what =
          "Watch list match at the gate: " + v.visitorName() + " (pass " + v.passCode() + ")";
      jdbc.sql(
              "insert into gate_incident (organization_id, kind, occurred_at, description, reported_by) select ?, 'WATCH_LIST', now(), ?, ?"
                  + " where not exists (select 1 from gate_incident where kind = 'WATCH_LIST' and description = ? and occurred_at > now() - interval '1 day')")
          .params(TenantContext.requireOrganizationId(), what, support.me(), what)
          .update();
      throw ApiException.conflict(
          "watch_list",
          "This visitor matches the watch list. Do not let them in; call the office.");
    }
    tx.executeWithoutResult(t -> {
      Visit now = locked(id);
      if (!now.status().equals("EXPECTED")) {
        throw ApiException.conflict("not_expected", "This pass has already been used or closed.");
      }
      if (!now.expectedOn().equals(GateSupport.today())) {
        throw ApiException.conflict("wrong_day", "This pass is for another day.");
      }
      jdbc.sql(
              "update gate_visit set status = 'INSIDE', id_seen = ?, badge_no = ?, vehicle_no = coalesce(?, vehicle_no),"
                  + " watch_override = ?, checked_in_at = now(), checked_in_by = ? where id = ?")
          .params(paper, badge, vehicle, hits.isEmpty() ? null : reason, support.me(), id)
          .update();
      audit.record(
          "gate.checked_in",
          "gate_visit",
          id.toString(),
          null,
          hits.isEmpty() ? null : Map.of("watchListOverride", reason));
    });
    return get(id);
  }

  public Visit checkOut(UUID id) {
    support.require("visitor_passes");
    tx.executeWithoutResult(t -> {
      if (!locked(id).status().equals("INSIDE")) {
        throw ApiException.conflict("not_inside", "This visitor is not inside.");
      }
      jdbc.sql(
              "update gate_visit set status = 'LEFT', checked_out_at = now(), checked_out_by = ? where id = ?")
          .params(support.me(), id)
          .update();
      audit.record("gate.checked_out", "gate_visit", id.toString(), null, null);
    });
    return get(id);
  }

  /** Turns an expected visitor away, or cancels the pass. */
  public Visit close(UUID id, boolean denied, String note) {
    support.require("visitor_passes");
    String why = denied ? req(note, 200, "Reason") : opt(note, 200, "Note");
    tx.executeWithoutResult(t -> {
      if (!locked(id).status().equals("EXPECTED")) {
        throw ApiException.conflict("not_expected", "This pass has already been used or closed.");
      }
      jdbc.sql("update gate_visit set status = ?, note = ? where id = ?")
          .params(denied ? "DENIED" : "CANCELLED", why, id)
          .update();
      audit.record(
          denied ? "gate.visitor_denied" : "gate.pass_cancelled",
          "gate_visit",
          id.toString(),
          null,
          null);
    });
    return get(id);
  }

  // ------------------------------------------------------------------ a person's own visitors

  /** Passes the signed-in person made for visitors from today onwards. */
  public List<Visit> mine() {
    if (!support.has("visitor_passes")) {
      return List.of();
    }
    return jdbc.sql(
            SELECT
                + " where v.created_by = ? and v.expected_on >= ? and v.status in ('EXPECTED', 'INSIDE') order by v.expected_on, v.created_at")
        .params(support.me(), GateSupport.today())
        .query(VisitorService::map)
        .list();
  }

  /** A member of staff expects someone: the host is always themselves. */
  public List<Visit> expect(VisitInput in) {
    support.require("visitor_passes");
    if (mine().size() >= 20) {
      throw ApiException.badRequest("too_many", "You already have 20 passes waiting.");
    }
    register(
        new VisitInput(
            in.visitorName(),
            in.phone(),
            in.company(),
            in.purpose(),
            support.me(),
            null,
            in.expectedOn(),
            in.people(),
            in.vehicleNo()));
    return mine();
  }

  public List<Visit> withdraw(UUID id) {
    if (mine().stream().noneMatch(v -> v.id().equals(id))) {
      throw ApiException.notFound("Visitor pass");
    }
    close(id, false, null);
    return mine();
  }

  // ------------------------------------------------------------------ watch list

  private List<Watch> watchList(boolean activeOnly) {
    return jdbc.sql(
            "select w.*, u.display_name from gate_watch w left join app_user u on u.id = w.added_by"
                + (activeOnly ? " where w.active" : "")
                + " order by w.active desc, w.name")
        .query((rs, i) ->
            new Watch(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("phone"),
                rs.getString("reason"),
                rs.getBoolean("active"),
                rs.getString("display_name")))
        .list();
  }

  public List<Watch> watch() {
    support.require("watch_list");
    return watchList(false);
  }

  public List<Watch> saveWatch(UUID id, WatchInput in) {
    support.require("watch_list");
    String name = req(in.name(), 120, "Name");
    String phone = GateSupport.phone(in.phone(), false);
    String reason = req(in.reason(), 300, "Reason");
    boolean active = !Boolean.FALSE.equals(in.active());
    if (id == null) {
      jdbc.sql(
              "insert into gate_watch (organization_id, name, phone, reason, active, added_by) values (?, ?, ?, ?, ?, ?)")
          .params(TenantContext.requireOrganizationId(), name, phone, reason, active, support.me())
          .update();
    } else if (jdbc.sql(
                "update gate_watch set name = ?, phone = ?, reason = ?, active = ? where id = ?")
            .params(name, phone, reason, active, id)
            .update()
        == 0) {
      throw ApiException.notFound("Watch list entry");
    }
    // The audit trail records that the list changed, not who is on it.
    audit.record(
        "gate.watch_list_changed", "gate_watch", id == null ? "new" : id.toString(), null, null);
    return watchList(false);
  }

  public List<Watch> deleteWatch(UUID id) {
    support.require("watch_list");
    if (jdbc.sql("delete from gate_watch where id = ?").param(id).update() == 0) {
      throw ApiException.notFound("Watch list entry");
    }
    audit.record("gate.watch_list_removed", "gate_watch", id.toString(), null, null);
    return watchList(false);
  }
}
