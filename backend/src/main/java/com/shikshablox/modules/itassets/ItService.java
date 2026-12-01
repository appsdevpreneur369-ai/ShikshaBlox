package com.shikshablox.modules.itassets;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Devices, loans, personal devices, the rules and IT requests. */
@Service
public class ItService {

  static final String MODULE = "IT_ASSETS";

  public record Policy(int version, String body) {}

  public record Loan(
      UUID id,
      UUID deviceId,
      String tag,
      String model,
      UUID studentId,
      String borrower,
      LocalDate lentOn,
      LocalDate dueOn,
      String conditionOut,
      LocalDate returnedOn,
      String conditionIn,
      String acceptedBy,
      Instant acceptedAt,
      boolean overdue) {}

  public record Device(
      UUID id,
      String tag,
      String kind,
      String model,
      String serial,
      LocalDate purchasedOn,
      LocalDate warrantyUntil,
      String condition,
      String note,
      String with) {}

  public record DeviceInput(
      String tag,
      String kind,
      String model,
      String serial,
      LocalDate purchasedOn,
      LocalDate warrantyUntil,
      String condition,
      String note) {}

  public record LoanInput(UUID studentId, UUID userId, LocalDate dueOn, String conditionOut) {}

  public record Personal(
      UUID id,
      String owner,
      boolean student,
      String kind,
      String model,
      String mac,
      String status,
      String acceptedBy,
      int acceptedVersion) {}

  public record PersonalInput(String kind, String model, String mac, Boolean accept) {}

  public record Ticket(
      UUID id,
      String number,
      String title,
      String detail,
      String device,
      String status,
      boolean urgent,
      String reply,
      String raisedBy,
      Instant raisedAt) {}

  public record TicketInput(String title, String detail, UUID deviceId, boolean urgent) {}

  public record Mine(
      Policy policy, List<Loan> loans, List<Personal> personal, List<Ticket> tickets) {}

  public record Borrower(UUID userId, String name) {}

  public record Desk(
      Policy policy,
      List<Device> devices,
      List<Loan> openLoans,
      List<Personal> personal,
      List<Ticket> tickets,
      List<Borrower> staff) {}

  private static final Set<String> KINDS =
      Set.of("LAPTOP", "TABLET", "DESKTOP", "PROJECTOR", "PHONE", "NETWORK", "OTHER");
  private static final Set<String> PERSONAL = Set.of("LAPTOP", "TABLET", "PHONE", "OTHER");
  private static final Set<String> CONDITIONS = Set.of("WORKING", "REPAIR", "LOST", "RETIRED");
  private static final Set<String> DECISIONS = Set.of("APPROVED", "BLOCKED", "REMOVED");
  private static final Set<String> TICKETS = Set.of("OPEN", "IN_PROGRESS", "RESOLVED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  ItService(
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
    return TenantContext.userId().orElseThrow(() -> ApiException.notFound("Account"));
  }

  private String nameOf(UUID user) {
    return jdbc.sql(
            "select u.display_name from app_user u join role_assignment r on r.user_id = u.id and r.organization_id = ? where u.id = ? limit 1")
        .params(TenantContext.requireOrganizationId(), user)
        .query(String.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Staff member"));
  }

  Policy policy() {
    return jdbc.sql("select version, body from it_policy order by version desc limit 1")
        .query((rs, i) -> new Policy(rs.getInt(1), rs.getString(2)))
        .optional()
        .orElse(null);
  }

  private List<Loan> loans(String where, Map<String, Object> params) {
    LocalDate today = Inputs.today();
    return jdbc.sql(
            "select l.id, d.id, d.tag, d.model, l.student_id, l.borrower, l.lent_on, l.due_on, l.condition_out, l.returned_on, l.condition_in, l.accepted_by, l.accepted_at"
                + " from it_loan l join it_device d on d.id = l.device_id"
                + where
                + " order by (l.returned_on is not null), l.lent_on desc limit 200")
        .params(params)
        .query((rs, i) -> {
          var due = rs.getDate(8);
          var back = rs.getDate(10);
          Timestamp at = rs.getTimestamp(13);
          return new Loan(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getString(4),
              rs.getObject(5, UUID.class),
              rs.getString(6),
              rs.getDate(7).toLocalDate(),
              due == null ? null : due.toLocalDate(),
              rs.getString(9),
              back == null ? null : back.toLocalDate(),
              rs.getString(11),
              rs.getString(12),
              at == null ? null : at.toInstant(),
              back == null && due != null && due.toLocalDate().isBefore(today));
        })
        .list();
  }

  private List<Personal> personal(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select id, owner, student_id is not null, kind, model, mac, status, accepted_by, accepted_version from it_byod"
                + where
                + " order by (status <> 'PENDING'), registered_at desc limit 300")
        .params(params)
        .query((rs, i) ->
            new Personal(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getBoolean(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getInt(9)))
        .list();
  }

  private List<Ticket> tickets(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select t.id, t.number, t.title, t.detail, case when d.id is null then null else d.tag || ' ' || d.model end, t.status, t.urgent, t.reply, u.display_name, t.raised_at"
                + " from it_ticket t left join it_device d on d.id = t.device_id left join app_user u on u.id = t.raised_by"
                + where
                + " order by (t.status = 'RESOLVED'), t.urgent desc, t.raised_at limit 200")
        .params(params)
        .query((rs, i) ->
            new Ticket(
                rs.getObject(1, UUID.class),
                String.format("IT-%04d", rs.getInt(2)),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getBoolean(7),
                rs.getString(8),
                rs.getString(9),
                rs.getTimestamp(10).toInstant()))
        .list();
  }

  // ------------------------------------------------------------------ everyone on the staff

  public Mine mine() {
    require();
    UUID me = me();
    return new Mine(
        policy(),
        loans(" where l.user_id = :me", Map.of("me", me)),
        personal(" where user_id = :me and status <> 'REMOVED'", Map.of("me", me)),
        tickets(" where t.raised_by = :me", Map.of("me", me)));
  }

  public Mine raise(TicketInput in) {
    require();
    String title = Inputs.req(in.title(), 120, "What is the problem");
    String detail = Inputs.opt(in.detail(), 1000, "Detail");
    UUID me = me();
    tx.executeWithoutResult(t -> {
      jdbc.sql("select pg_advisory_xact_lock(hashtext('it' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      jdbc.sql(
              "insert into it_ticket (organization_id, number, title, detail, device_id, urgent, raised_by)"
                  + " values (?, (select coalesce(max(number), 0) + 1 from it_ticket), ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(), title, detail, in.deviceId(), in.urgent(), me)
          .update();
      audit.record("it.requested", "it_ticket", title, null, null);
    });
    return mine();
  }

  /** The signed-in borrower confirms receipt and accepts the rules. */
  public Mine accept(UUID loanId) {
    require();
    UUID me = me();
    accept(" and user_id = :owner", me, loanId, nameOf(me));
    return mine();
  }

  private void accept(String and, UUID owner, UUID loanId, String name) {
    Policy policy = policy();
    int n =
        jdbc.sql(
                "update it_loan set accepted_by = :name, accepted_at = now(), accepted_version = :version where id = :id and returned_on is null and accepted_at is null"
                    + and)
            .param("name", name)
            .param("version", policy == null ? null : policy.version(), java.sql.Types.INTEGER)
            .param("id", loanId)
            .param("owner", owner)
            .update();
    if (n == 0) {
      throw ApiException.conflict("not_open", "This loan is not waiting for your acceptance.");
    }
    audit.record("it.loan_accepted", "it_loan", loanId.toString(), null, null);
  }

  private void register(
      UUID student, UUID user, String owner, String acceptedBy, PersonalInput in) {
    Policy policy = policy();
    if (policy == null) {
      throw ApiException.conflict("no_rules", "The school has not published its device rules yet.");
    }
    if (!Boolean.TRUE.equals(in.accept())) {
      throw ApiException.badRequest("missing_field", "Accept the device rules to register.");
    }
    String mac = Inputs.opt(in.mac(), 17, "MAC address");
    if (mac != null) {
      mac = mac.toUpperCase(Locale.ROOT).replace('-', ':');
      if (!mac.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")) {
        throw ApiException.badRequest(
            "invalid_value", "A MAC address looks like AA:BB:CC:11:22:33.");
      }
    }
    long existing =
        jdbc.sql(
                "select count(*) from it_byod where coalesce(student_id, user_id) = ? and status <> 'REMOVED'")
            .param(student != null ? student : user)
            .query(Long.class)
            .single();
    if (existing >= 4) {
      throw ApiException.conflict("too_many", "Remove an old device first (four at most).");
    }
    jdbc.sql(
            "insert into it_byod (organization_id, student_id, user_id, owner, kind, model, mac, accepted_by, accepted_version) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            user,
            owner,
            Inputs.oneOf(in.kind(), PERSONAL, "kind"),
            Inputs.req(in.model(), 120, "Make and model"),
            mac,
            acceptedBy,
            policy.version())
        .update();
    audit.record("it.personal_registered", "it_byod", owner, null, null);
  }

  public Mine registerMine(PersonalInput in) {
    require();
    UUID me = me();
    String name = nameOf(me);
    register(null, me, name, name, in);
    return mine();
  }

  public Mine removeMine(UUID id) {
    require();
    jdbc.sql("update it_byod set status = 'REMOVED' where id = ? and user_id = ?")
        .params(id, me())
        .update();
    return mine();
  }

  // ------------------------------------------------------------------ the IT desk

  public Desk desk() {
    require();
    List<Device> devices =
        jdbc.sql(
                "select d.id, d.tag, d.kind, d.model, d.serial, d.purchased_on, d.warranty_until, d.condition, d.note, l.borrower"
                    + " from it_device d left join it_loan l on l.device_id = d.id and l.returned_on is null order by (d.condition = 'RETIRED'), d.tag")
            .query((rs, i) -> {
              var bought = rs.getDate(6);
              var warranty = rs.getDate(7);
              return new Device(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  rs.getString(5),
                  bought == null ? null : bought.toLocalDate(),
                  warranty == null ? null : warranty.toLocalDate(),
                  rs.getString(8),
                  rs.getString(9),
                  rs.getString(10));
            })
            .list();
    List<Borrower> staff =
        jdbc.sql(
                "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id where r.organization_id = ? and r.role <> 'VIEWER' order by u.display_name")
            .param(TenantContext.requireOrganizationId())
            .query((rs, i) -> new Borrower(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    return new Desk(
        policy(),
        devices,
        loans(" where l.returned_on is null", Map.of()),
        personal(" where status <> 'REMOVED'", Map.of()),
        tickets("", Map.of()),
        staff);
  }

  public Desk publish(String body) {
    require();
    jdbc.sql(
            "insert into it_policy (organization_id, version, body) values (?, (select coalesce(max(version), 0) + 1 from it_policy), ?)")
        .params(TenantContext.requireOrganizationId(), Inputs.req(body, 10000, "Rules"))
        .update();
    audit.record("it.policy_published", "it_policy", "devices", null, null);
    return desk();
  }

  public Desk saveDevice(UUID id, DeviceInput in) {
    require();
    String condition =
        in.condition() == null ? "WORKING" : Inputs.oneOf(in.condition(), CONDITIONS, "condition");
    if (id != null && !condition.equals("WORKING") && open(id)) {
      throw ApiException.conflict("on_loan", "Record the return before changing its condition.");
    }
    Object[] values = {
      Inputs.req(in.tag(), 30, "Tag number").toUpperCase(Locale.ROOT),
      Inputs.oneOf(in.kind(), KINDS, "kind"),
      Inputs.req(in.model(), 120, "Make and model"),
      Inputs.opt(in.serial(), 80, "Serial number"),
      in.purchasedOn(),
      in.warrantyUntil(),
      condition,
      Inputs.opt(in.note(), 500, "Note")
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into it_device (tag, kind, model, serial, purchased_on, warranty_until, condition, note, organization_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update it_device set tag = ?, kind = ?, model = ?, serial = ?, purchased_on = ?, warranty_until = ?, condition = ?, note = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Device");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a device with this tag.");
    }
    audit.record("it.device_saved", "it_device", String.valueOf(values[0]), null, null);
    return desk();
  }

  private boolean open(UUID device) {
    return jdbc.sql("select count(*) from it_loan where device_id = ? and returned_on is null")
            .param(device)
            .query(Long.class)
            .single()
        > 0;
  }

  public Desk lend(UUID deviceId, LoanInput in) {
    require();
    if ((in.studentId() == null) == (in.userId() == null)) {
      throw ApiException.badRequest("invalid_value", "Choose a student or a staff member.");
    }
    String condition =
        jdbc.sql("select condition from it_device where id = ?")
            .param(deviceId)
            .query(String.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Device"));
    if (!condition.equals("WORKING")) {
      throw ApiException.conflict("not_working", "Only a working device is lent.");
    }
    String borrower =
        in.studentId() != null
            ? jdbc.sql("select name from student where id = ? and status = 'ENROLLED'")
                .param(in.studentId())
                .query(String.class)
                .optional()
                .orElseThrow(() -> ApiException.notFound("Student"))
            : nameOf(in.userId());
    if (in.dueOn() != null && in.dueOn().isBefore(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The return date is in the past.");
    }
    try {
      jdbc.sql(
              "insert into it_loan (organization_id, device_id, student_id, user_id, borrower, lent_on, due_on, condition_out, lent_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              deviceId,
              in.studentId(),
              in.userId(),
              borrower,
              Inputs.today(),
              in.dueOn(),
              Inputs.req(in.conditionOut(), 300, "Condition when lent"),
              TenantContext.userId().orElse(null))
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("on_loan", "This device is already lent.");
    }
    audit.record("it.lent", "it_device", deviceId.toString(), null, null);
    return desk();
  }

  public Desk giveBack(UUID loanId, String conditionIn, String deviceCondition) {
    require();
    String how = Inputs.req(conditionIn, 300, "Condition when returned");
    String condition =
        deviceCondition == null
            ? "WORKING"
            : Inputs.oneOf(deviceCondition, CONDITIONS, "condition");
    tx.executeWithoutResult(t -> {
      UUID device =
          jdbc.sql(
                  "update it_loan set returned_on = ?, condition_in = ? where id = ? and returned_on is null returning device_id")
              .params(Inputs.today(), how, loanId)
              .query(UUID.class)
              .optional()
              .orElseThrow(() -> ApiException.conflict("returned", "This loan is already closed."));
      jdbc.sql("update it_device set condition = ? where id = ?")
          .params(condition, device)
          .update();
      audit.record("it.returned", "it_loan", loanId.toString(), null, null);
    });
    return desk();
  }

  public Desk decide(UUID personalId, String status) {
    require();
    if (jdbc.sql("update it_byod set status = ? where id = ?")
            .params(Inputs.oneOf(status, DECISIONS, "decision"), personalId)
            .update()
        == 0) {
      throw ApiException.notFound("Device");
    }
    audit.record(
        "it.personal_decided", "it_byod", personalId.toString(), null, Map.of("status", status));
    return desk();
  }

  public Desk answer(UUID ticketId, String status, String reply) {
    require();
    String to = Inputs.oneOf(status, TICKETS, "status");
    String text = Inputs.opt(reply, 1000, "Reply");
    if (to.equals("RESOLVED")) {
      Inputs.need(text, "Reply");
    }
    if (jdbc.sql(
                "update it_ticket set status = :status, reply = coalesce(:reply, reply), resolved_at = case when :status = 'RESOLVED' then now() end where id = :id")
            .param("status", to)
            .param("reply", text, java.sql.Types.VARCHAR)
            .param("id", ticketId)
            .update()
        == 0) {
      throw ApiException.notFound("Request");
    }
    audit.record("it.answered", "it_ticket", ticketId.toString(), null, null);
    return desk();
  }

  // ------------------------------------------------------------------ for families

  record FamilyChild(UUID studentId, String name, List<Loan> loans, List<Personal> personal) {}

  record FamilyView(Policy policy, List<FamilyChild> children) {}

  FamilyChild forFamily(UUID studentId, String name) {
    return new FamilyChild(
        studentId,
        name,
        loans(
            " where l.student_id = :student and l.returned_on is null",
            Map.of("student", studentId)),
        personal(
            " where student_id = :student and status <> 'REMOVED'", Map.of("student", studentId)));
  }

  void familyAccept(UUID studentId, UUID loanId, String guardianName) {
    accept(" and student_id = :owner", studentId, loanId, guardianName);
  }

  void familyRegister(UUID studentId, String student, String guardian, PersonalInput in) {
    register(studentId, null, student, guardian, in);
  }

  void familyRemove(UUID studentId, UUID id) {
    jdbc.sql("update it_byod set status = 'REMOVED' where id = ? and student_id = ?")
        .params(id, studentId)
        .update();
  }

  String guardianName(UUID guardian) {
    return jdbc.sql("select name from guardian where id = ?")
        .param(guardian)
        .query(String.class)
        .single();
  }
}
