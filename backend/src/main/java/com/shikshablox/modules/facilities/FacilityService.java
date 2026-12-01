package com.shikshablox.modules.facilities;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Repair requests, inspections and bookings. */
@Service
public class FacilityService {

  static final String MODULE = "FACILITIES";

  public record Ticket(
      UUID id,
      String number,
      String title,
      String detail,
      String location,
      String category,
      String priority,
      String status,
      Instant dueAt,
      boolean overdue,
      String assignee,
      UUID vendorId,
      String vendor,
      long costPaise,
      String raisedBy,
      Instant raisedAt,
      Instant resolvedAt,
      List<Note> notes) {}

  public record Note(String body, String author, Instant writtenAt) {}

  public record TicketInput(
      String title, String detail, String location, String category, String priority) {}

  public record TicketUpdate(
      String status,
      String priority,
      String assignee,
      UUID vendorId,
      Long costPaise,
      String note) {}

  public record Space(
      UUID id, String name, String kind, Integer capacity, boolean needsApproval, boolean active) {}

  public record SpaceInput(
      String name, String kind, Integer capacity, boolean needsApproval, Boolean active) {}

  public record Booking(
      UUID id,
      UUID spaceId,
      String space,
      Instant startsAt,
      Instant endsAt,
      String purpose,
      Integer attendees,
      String status,
      String reply,
      String requestedBy,
      boolean mine) {}

  public record BookingInput(
      UUID spaceId,
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      String purpose,
      Integer attendees) {}

  public record Home(
      boolean manager, List<Ticket> mine, List<Space> spaces, List<Booking> bookings) {}

  public record Check(
      UUID id,
      String title,
      String kind,
      boolean statutory,
      int everyDays,
      LocalDate nextDue,
      String responsible,
      String certificateNo,
      LocalDate certificateExpires,
      boolean active,
      boolean due,
      boolean expiring) {}

  public record CheckInput(
      String title,
      String kind,
      boolean statutory,
      Integer everyDays,
      LocalDate nextDue,
      String responsible,
      Boolean active) {}

  public record Inspection(
      LocalDate doneOn,
      String result,
      String note,
      String certificateNo,
      LocalDate certificateExpires,
      String by) {}

  public record CheckDetail(Check check, List<Inspection> history) {}

  public record Vendor(UUID id, String name) {}

  public record Work(List<Ticket> tickets, List<Check> checks, List<Vendor> vendors) {}

  private static final Set<String> CATEGORIES =
      Set.of("ELECTRICAL", "PLUMBING", "CIVIL", "FURNITURE", "CLEANING", "SAFETY", "OTHER");
  private static final Set<String> STATUSES =
      Set.of("OPEN", "IN_PROGRESS", "ON_HOLD", "RESOLVED", "CANCELLED");
  private static final Set<String> SPACE_KINDS = Set.of("ROOM", "HALL", "GROUND", "LAB", "OTHER");
  private static final Set<String> CHECK_KINDS =
      Set.of("FIRE", "ELECTRICAL", "LIFT", "WATER", "BUILDING", "OTHER");
  private static final Set<String> RESULTS = Set.of("PASS", "ATTENTION", "FAIL");

  /** How soon a repair should be finished, by priority. */
  static Duration responseTime(String priority) {
    return switch (priority) {
      case "URGENT" -> Duration.ofHours(4);
      case "HIGH" -> Duration.ofHours(24);
      case "NORMAL" -> Duration.ofDays(3);
      case "LOW" -> Duration.ofDays(7);
      default -> throw ApiException.badRequest("invalid_value", "Choose a valid priority.");
    };
  }

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  FacilityService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static boolean manager() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("facilities:manage"));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  // ------------------------------------------------------------------ tickets

  private List<Ticket> tickets(String where, Map<String, Object> params) {
    Instant now = Instant.now();
    return jdbc
        .sql(
            "select t.id, t.number, t.title, t.detail, t.location, t.category, t.priority, t.status, t.due_at, t.assignee,"
                + " t.vendor_id, v.name, t.cost_paise, u.display_name, t.raised_at, t.resolved_at"
                + " from fac_ticket t left join inv_vendor v on v.id = t.vendor_id left join app_user u on u.id = t.raised_by"
                + where
                + " order by (t.status in ('RESOLVED', 'CANCELLED')), t.due_at limit 200")
        .params(params)
        .query((rs, i) -> {
          Instant due = rs.getTimestamp(9).toInstant();
          String status = rs.getString(8);
          Timestamp resolved = rs.getTimestamp(16);
          return new Ticket(
              rs.getObject(1, UUID.class),
              String.format("FIX-%04d", rs.getInt(2)),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              rs.getString(7),
              status,
              due,
              !status.equals("RESOLVED") && !status.equals("CANCELLED") && now.isAfter(due),
              rs.getString(10),
              rs.getObject(11, UUID.class),
              rs.getString(12),
              rs.getLong(13),
              rs.getString(14),
              rs.getTimestamp(15).toInstant(),
              resolved == null ? null : resolved.toInstant(),
              List.of());
        })
        .list()
        .stream()
        .map(t ->
            new Ticket(
                t.id(),
                t.number(),
                t.title(),
                t.detail(),
                t.location(),
                t.category(),
                t.priority(),
                t.status(),
                t.dueAt(),
                t.overdue(),
                t.assignee(),
                t.vendorId(),
                t.vendor(),
                t.costPaise(),
                t.raisedBy(),
                t.raisedAt(),
                t.resolvedAt(),
                notes(t.id())))
        .toList();
  }

  private List<Note> notes(UUID ticket) {
    return jdbc.sql(
            "select n.body, u.display_name, n.written_at from fac_ticket_note n left join app_user u on u.id = n.author_id where n.ticket_id = ? order by n.written_at")
        .param(ticket)
        .query(
            (rs, i) -> new Note(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
        .list();
  }

  public Home home() {
    require();
    UUID me = me();
    return new Home(
        manager(),
        me == null ? List.of() : tickets(" where t.raised_by = :me", Map.of("me", me)),
        spaces(),
        bookings(
            " where b.ends_at > now() - interval '1 day' and b.status in ('REQUESTED', 'APPROVED') order by b.starts_at limit 100",
            Map.of()));
  }

  public Home report(TicketInput in) {
    require();
    String priority = in.priority() == null ? "NORMAL" : in.priority();
    Instant due = Instant.now().plus(responseTime(priority));
    Object[] values = {
      Inputs.req(in.title(), 120, "What is wrong"),
      Inputs.opt(in.detail(), 1000, "Detail"),
      Inputs.req(in.location(), 120, "Where"),
      Inputs.oneOf(in.category(), CATEGORIES, "category"),
      priority,
      Timestamp.from(due)
    };
    tx.executeWithoutResult(t -> {
      jdbc.sql("select pg_advisory_xact_lock(hashtext('fix' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      jdbc.sql(
              "insert into fac_ticket (title, detail, location, category, priority, due_at, organization_id, number, raised_by)"
                  + " values (?, ?, ?, ?, ?, ?, ?, (select coalesce(max(number), 0) + 1 from fac_ticket), ?)")
          .params(values)
          .params(TenantContext.requireOrganizationId(), me())
          .update();
      audit.record("facilities.reported", "fac_ticket", String.valueOf(values[0]), null, null);
    });
    return home();
  }

  public Work work() {
    require();
    List<Vendor> vendors =
        entitlements.hasModule("INVENTORY")
            ? jdbc.sql("select id, name from inv_vendor where active order by name")
                .query((rs, i) -> new Vendor(rs.getObject(1, UUID.class), rs.getString(2)))
                .list()
            : List.of();
    return new Work(tickets("", Map.of()), checks(), vendors);
  }

  public Work update(UUID id, TicketUpdate in) {
    require();
    String status = in.status() == null ? null : Inputs.oneOf(in.status(), STATUSES, "status");
    String priority = in.priority();
    String note = Inputs.opt(in.note(), 500, "Note");
    if (("RESOLVED".equals(status) || "CANCELLED".equals(status)) && note == null) {
      throw ApiException.badRequest("missing_field", "Say what was done, or why it is cancelled.");
    }
    tx.executeWithoutResult(t -> {
      var old =
          jdbc.sql("select status, priority, raised_at from fac_ticket where id = ? for update")
              .param(id)
              .query((rs, i) ->
                  new Object[] {rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()})
              .optional()
              .orElseThrow(() -> ApiException.notFound("Request"));
      if (old[0].equals("RESOLVED") || old[0].equals("CANCELLED")) {
        throw ApiException.conflict("closed", "This request is closed.");
      }
      String p = priority == null ? (String) old[1] : priority;
      // The due time follows from when it was raised, so changing priority cannot hide delay.
      Instant due = ((Instant) old[2]).plus(responseTime(p));
      jdbc.sql(
              "update fac_ticket set status = coalesce(:status, status), priority = :priority, due_at = :due,"
                  + " assignee = coalesce(:assignee, assignee), vendor_id = coalesce(:vendor, vendor_id),"
                  + " cost_paise = coalesce(:cost, cost_paise), resolved_at = case when :status = 'RESOLVED' then now() else resolved_at end where id = :id")
          .param("status", status, java.sql.Types.VARCHAR)
          .param("priority", p)
          .param("due", Timestamp.from(due))
          .param("assignee", Inputs.opt(in.assignee(), 120, "Assigned to"), java.sql.Types.VARCHAR)
          .param("vendor", in.vendorId(), java.sql.Types.OTHER)
          .param(
              "cost",
              in.costPaise() == null ? null : Inputs.paise(in.costPaise(), "the cost"),
              java.sql.Types.BIGINT)
          .param("id", id)
          .update();
      if (note != null) {
        jdbc.sql(
                "insert into fac_ticket_note (organization_id, ticket_id, body, author_id) values (?, ?, ?, ?)")
            .params(TenantContext.requireOrganizationId(), id, note, me())
            .update();
      }
      audit.record("facilities.updated", "fac_ticket", id.toString(), null, null);
    });
    return work();
  }

  // ------------------------------------------------------------------ spaces and bookings

  private List<Space> spaces() {
    return jdbc.sql(
            "select id, name, kind, capacity, needs_approval, active from fac_space order by active desc, name")
        .query((rs, i) ->
            new Space(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                (Integer) rs.getObject(4),
                rs.getBoolean(5),
                rs.getBoolean(6)))
        .list();
  }

  public Home saveSpace(UUID id, SpaceInput in) {
    require();
    Object[] values = {
      Inputs.req(in.name(), 80, "Name"),
      Inputs.oneOf(in.kind(), SPACE_KINDS, "kind"),
      in.capacity() == null ? null : Inputs.between(in.capacity(), 1, 100000, "Capacity"),
      in.needsApproval(),
      in.active() == null || in.active()
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into fac_space (name, kind, capacity, needs_approval, active, organization_id) values (?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update fac_space set name = ?, kind = ?, capacity = ?, needs_approval = ?, active = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Space");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a space with this name.");
    }
    audit.record("facilities.space_saved", "fac_space", String.valueOf(values[0]), null, null);
    return home();
  }

  private List<Booking> bookings(String tail, Map<String, Object> params) {
    UUID me = me();
    return jdbc.sql(
            "select b.id, s.id, s.name, b.starts_at, b.ends_at, b.purpose, b.attendees, b.status, b.reply, u.display_name, b.requested_by"
                + " from fac_booking b join fac_space s on s.id = b.space_id left join app_user u on u.id = b.requested_by"
                + tail)
        .params(params)
        .query((rs, i) ->
            new Booking(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getTimestamp(4).toInstant(),
                rs.getTimestamp(5).toInstant(),
                rs.getString(6),
                (Integer) rs.getObject(7),
                rs.getString(8),
                rs.getString(9),
                rs.getString(10),
                me != null && me.equals(rs.getObject(11, UUID.class))))
        .list();
  }

  public Home book(BookingInput in) {
    require();
    UUID spaceId = Inputs.need(in.spaceId(), "Space");
    Instant starts = Inputs.need(in.startsAt(), "Start").atZone(Inputs.IST).toInstant();
    Instant ends = Inputs.need(in.endsAt(), "End").atZone(Inputs.IST).toInstant();
    if (!ends.isAfter(starts) || starts.isBefore(Instant.now().minusSeconds(300))) {
      throw ApiException.badRequest(
          "invalid_value", "Choose a time to come, ending after it starts.");
    }
    if (Duration.between(starts, ends).toDays() > 7) {
      throw ApiException.badRequest("invalid_value", "Book at most seven days at a time.");
    }
    String purpose = Inputs.req(in.purpose(), 200, "Purpose");
    tx.executeWithoutResult(t -> {
      jdbc.sql("select id from fac_space where id = ? for update")
          .param(spaceId)
          .query(UUID.class)
          .optional()
          .orElseThrow(() -> ApiException.notFound("Space"));
      Space space = spaces().stream().filter(s -> s.id().equals(spaceId)).findFirst().orElseThrow();
      if (!space.active()) {
        throw ApiException.conflict("closed", "This space cannot be booked.");
      }
      Integer attendees =
          in.attendees() == null
              ? null
              : Inputs.between(in.attendees(), 1, 100000, "People expected");
      if (attendees != null && space.capacity() != null && attendees > space.capacity()) {
        throw ApiException.conflict(
            "too_many", space.name() + " holds " + space.capacity() + " people.");
      }
      clash(spaceId, starts, ends, null);
      jdbc.sql(
              "insert into fac_booking (organization_id, space_id, starts_at, ends_at, purpose, attendees, status, requested_by) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              spaceId,
              Timestamp.from(starts),
              Timestamp.from(ends),
              purpose,
              attendees,
              space.needsApproval() && !manager() ? "REQUESTED" : "APPROVED",
              me())
          .update();
      audit.record("facilities.booked", "fac_space", spaceId.toString(), null, null);
    });
    return home();
  }

  /** Refuses a time that is already taken (a waiting request also holds the time). */
  private void clash(UUID space, Instant starts, Instant ends, UUID except) {
    var other =
        jdbc.sql(
                "select purpose from fac_booking where space_id = ? and status in ('REQUESTED', 'APPROVED') and starts_at < ? and ends_at > ? and id is distinct from ? limit 1")
            .params(space, Timestamp.from(ends), Timestamp.from(starts), except)
            .query(String.class)
            .optional();
    if (other.isPresent()) {
      throw ApiException.conflict("taken", "Already booked at that time: " + other.get() + ".");
    }
  }

  /** approve, reject (managers) or cancel (the person who asked, or a manager). */
  public Home decide(UUID bookingId, String step, String reply) {
    require();
    String text = Inputs.opt(reply, 300, "Note");
    int n;
    switch (step) {
      case "approve", "reject" -> {
        if (!manager()) {
          throw new ApiException(
              org.springframework.http.HttpStatus.FORBIDDEN,
              "not_allowed",
              "Only the facilities manager decides bookings.");
        }
        if (step.equals("reject")) {
          Inputs.need(text, "Reason");
        }
        n =
            jdbc.sql(
                    "update fac_booking set status = ?, reply = ? where id = ? and status = 'REQUESTED'")
                .params(step.equals("approve") ? "APPROVED" : "REJECTED", text, bookingId)
                .update();
      }
      case "cancel" ->
          n =
              jdbc.sql(
                      "update fac_booking set status = 'CANCELLED', reply = ? where id = ? and status in ('REQUESTED', 'APPROVED') and (? or requested_by = ?)")
                  .params(text, bookingId, manager(), me())
                  .update();
      default -> throw ApiException.notFound("Action");
    }
    if (n == 0) {
      throw ApiException.conflict("wrong_step", "This booking cannot be changed like that.");
    }
    audit.record("facilities.booking_" + step, "fac_booking", bookingId.toString(), null, null);
    return home();
  }

  // ------------------------------------------------------------------ inspections

  private List<Check> checks() {
    LocalDate soon = Inputs.today().plusDays(30);
    return jdbc.sql(
            "select id, title, kind, statutory, every_days, next_due, responsible, certificate_no, certificate_expires, active from fac_check order by active desc, next_due")
        .query((rs, i) -> {
          LocalDate due = rs.getDate(6).toLocalDate();
          var expires = rs.getDate(9);
          boolean active = rs.getBoolean(10);
          return new Check(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getBoolean(4),
              rs.getInt(5),
              due,
              rs.getString(7),
              rs.getString(8),
              expires == null ? null : expires.toLocalDate(),
              active,
              active && !due.isAfter(soon),
              active && expires != null && !expires.toLocalDate().isAfter(soon));
        })
        .list();
  }

  public CheckDetail check(UUID id) {
    require();
    Check c =
        checks().stream()
            .filter(x -> x.id().equals(id))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Inspection"));
    List<Inspection> history =
        jdbc.sql(
                "select l.done_on, l.result, l.note, l.certificate_no, l.certificate_expires, u.display_name from fac_check_log l left join app_user u on u.id = l.recorded_by where l.check_id = ? order by l.done_on desc, l.recorded_at desc")
            .param(id)
            .query((rs, i) -> {
              var expires = rs.getDate(5);
              return new Inspection(
                  rs.getDate(1).toLocalDate(),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  expires == null ? null : expires.toLocalDate(),
                  rs.getString(6));
            })
            .list();
    return new CheckDetail(c, history);
  }

  public Work saveCheck(UUID id, CheckInput in) {
    require();
    int every = Inputs.between(in.everyDays(), 1, 3650, "Every how many days");
    Object[] values = {
      Inputs.req(in.title(), 120, "Title"),
      Inputs.oneOf(in.kind(), CHECK_KINDS, "kind"),
      in.statutory(),
      every,
      in.nextDue() == null ? Inputs.today().plusDays(every) : in.nextDue(),
      Inputs.opt(in.responsible(), 120, "Responsible"),
      in.active() == null || in.active()
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into fac_check (title, kind, statutory, every_days, next_due, responsible, active, organization_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update fac_check set title = ?, kind = ?, statutory = ?, every_days = ?, next_due = ?, responsible = ?, active = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Inspection");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already an inspection with this title.");
    }
    audit.record("facilities.check_saved", "fac_check", String.valueOf(values[0]), null, null);
    return work();
  }

  public CheckDetail inspect(UUID id, Inspection in) {
    Check c = check(id).check();
    LocalDate on = in.doneOn() == null ? Inputs.today() : in.doneOn();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    String result = Inputs.oneOf(in.result(), RESULTS, "result");
    String note = Inputs.req(in.note(), 500, "What was found");
    String certificate = Inputs.opt(in.certificateNo(), 80, "Certificate number");
    tx.executeWithoutResult(t -> {
      jdbc.sql(
              "insert into fac_check_log (organization_id, check_id, done_on, result, note, certificate_no, certificate_expires, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              id,
              on,
              result,
              note,
              certificate,
              in.certificateExpires(),
              me())
          .update();
      // A failed inspection stays due until it passes.
      if (!result.equals("FAIL")) {
        jdbc.sql(
                "update fac_check set next_due = ?, certificate_no = coalesce(?, certificate_no), certificate_expires = coalesce(?, certificate_expires) where id = ?")
            .params(on.plusDays(c.everyDays()), certificate, in.certificateExpires(), id)
            .update();
      }
      audit.record(
          "facilities.inspected", "fac_check", id.toString(), null, Map.of("result", result));
    });
    return check(id);
  }
}
