package com.shikshablox.modules.hostel;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Boarding houses, beds, roll calls, outings, visitors, messages and charges. */
@Service
public class HostelService {

  static final String MODULE = "HOSTEL";

  public record Room(UUID id, String name, int beds, int taken) {}

  public record House(
      UUID id,
      String name,
      String kind,
      UUID wardenUserId,
      String warden,
      String phone,
      List<Room> rooms) {}

  public record HouseInput(String name, String kind, UUID wardenUserId, String phone) {}

  public record RoomInput(String name, Integer beds) {}

  public record Boarder(
      UUID studentId,
      String name,
      String classLabel,
      UUID hostelId,
      String hostel,
      String room,
      int bed,
      LocalDate fromDate,
      long monthlyPaise,
      String mess,
      boolean away) {}

  public record StayInput(
      UUID studentId, UUID roomId, Integer bed, Long monthlyPaise, String mess) {}

  public record Outing(
      UUID id,
      UUID studentId,
      String studentName,
      Instant leavesAt,
      Instant returnsAt,
      String reason,
      String goingWith,
      String status,
      String reply,
      Instant wentAt,
      Instant backAt,
      boolean overdue) {}

  public record OutingInput(
      UUID studentId,
      LocalDateTime leavesAt,
      LocalDateTime returnsAt,
      String reason,
      String goingWith) {}

  public record Mark(UUID studentId, String name, String room, String status) {}

  public record RollCall(
      UUID hostelId, LocalDate day, String slot, Instant takenAt, List<Mark> marks) {}

  public record MarkInput(UUID studentId, String status) {}

  public record Visitor(
      UUID id,
      UUID studentId,
      String studentName,
      String visitor,
      String relation,
      Instant arrivedAt,
      Instant leftAt,
      String note) {}

  public record Message(UUID id, boolean fromSchool, String author, String body, Instant sentAt) {}

  public record Warden(UUID id, String name) {}

  public record Home(
      boolean manager,
      boolean billing,
      List<House> houses,
      List<Boarder> boarders,
      List<Outing> outings,
      List<Visitor> visitors,
      List<Warden> wardens) {}

  public record Due(UUID studentId, String name, long amountPaise, boolean billed) {}

  private static final Set<String> KINDS = Set.of("BOYS", "GIRLS", "MIXED");
  private static final Set<String> MESS = Set.of("VEGETARIAN", "NON_VEGETARIAN", "NONE");
  private static final Set<String> SLOTS = Set.of("MORNING", "EVENING", "NIGHT");
  private static final Set<String> MARKS = Set.of("PRESENT", "ABSENT", "OUT", "SICK");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final FeeService fees;

  HostelService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      FeeService fees) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.fees = fees;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static boolean holds(String authority) {
    var auth =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(authority));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private static Instant instant(Timestamp t) {
    return t == null ? null : t.toInstant();
  }

  public Home home() {
    require();
    List<Warden> wardens =
        jdbc.sql(
                "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                    + " where r.organization_id = ? and r.role in ('WARDEN', 'SCHOOL_ADMIN') order by u.display_name")
            .param(TenantContext.requireOrganizationId())
            .query((rs, i) -> new Warden(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    return new Home(
        holds("hostel:manage"),
        entitlements.hasModule("FEES") && holds("fees:manage"),
        houses(),
        boarders("", Map.of()),
        outings(
            " where o.status in ('REQUESTED', 'APPROVED', 'OUT') order by o.leaves_at", Map.of()),
        visitors(" where v.left_at is null or v.arrived_at > now() - interval '2 days'", Map.of()),
        wardens);
  }

  // ------------------------------------------------------------------ houses and beds

  private List<House> houses() {
    return jdbc
        .sql(
            "select h.id, h.name, h.kind, h.warden_user_id, u.display_name, h.phone from hostel h left join app_user u on u.id = h.warden_user_id order by h.name")
        .query((rs, i) ->
            new House(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, UUID.class),
                rs.getString(5),
                rs.getString(6),
                List.of()))
        .list()
        .stream()
        .map(h ->
            new House(
                h.id(),
                h.name(),
                h.kind(),
                h.wardenUserId(),
                h.warden(),
                h.phone(),
                jdbc.sql(
                        "select r.id, r.name, r.beds, (select count(*) from hostel_stay s where s.room_id = r.id and s.to_date is null) from hostel_room r where r.hostel_id = ? order by length(r.name), r.name")
                    .param(h.id())
                    .query((rs, i) ->
                        new Room(
                            rs.getObject(1, UUID.class),
                            rs.getString(2),
                            rs.getInt(3),
                            rs.getInt(4)))
                    .list()))
        .toList();
  }

  public Home saveHouse(UUID id, HouseInput in) {
    require();
    Object[] values = {
      Inputs.req(in.name(), 80, "Name"),
      Inputs.oneOf(in.kind(), KINDS, "kind"),
      in.wardenUserId(),
      Inputs.opt(in.phone(), 20, "Phone")
    };
    if (in.wardenUserId() != null
        && home().wardens().stream().noneMatch(w -> w.id().equals(in.wardenUserId()))) {
      throw ApiException.badRequest("invalid_value", "Choose a warden from the list.");
    }
    try {
      if (id == null) {
        jdbc.sql(
                "insert into hostel (name, kind, warden_user_id, phone, organization_id) values (?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update hostel set name = ?, kind = ?, warden_user_id = ?, phone = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Hostel");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a hostel with this name.");
    }
    audit.record("hostel.house_saved", "hostel", String.valueOf(values[0]), null, null);
    return home();
  }

  public Home addRoom(UUID hostelId, RoomInput in) {
    require();
    if (houses().stream().noneMatch(h -> h.id().equals(hostelId))) {
      throw ApiException.notFound("Hostel");
    }
    try {
      jdbc.sql(
              "insert into hostel_room (organization_id, hostel_id, name, beds) values (?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              hostelId,
              Inputs.req(in.name(), 20, "Room"),
              Inputs.between(in.beds(), 1, 60, "Beds"))
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a room with this name.");
    }
    return home();
  }

  private List<Boarder> boarders(String and, Map<String, Object> params) {
    return jdbc.sql(
            "select st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", h.id, h.name, r.name, s.bed, s.from_date, s.monthly_paise, s.mess,"
                + " exists (select 1 from hostel_outing o where o.student_id = st.id and o.status = 'OUT')"
                + " from hostel_stay s join student st on st.id = s.student_id join hostel_room r on r.id = s.room_id"
                + " join hostel h on h.id = r.hostel_id"
                + Inputs.CURRENT_CLASS
                + " where s.to_date is null"
                + and
                + " order by h.name, length(r.name), r.name, s.bed")
        .params(params)
        .query((rs, i) ->
            new Boarder(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, UUID.class),
                rs.getString(5),
                rs.getString(6),
                rs.getInt(7),
                rs.getDate(8).toLocalDate(),
                rs.getLong(9),
                rs.getString(10),
                rs.getBoolean(11)))
        .list();
  }

  private Boarder boarder(UUID student) {
    return boarders(" and st.id = :student", Map.of("student", student)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.conflict("not_boarding", "This student is not a boarder."));
  }

  public Home admit(StayInput in) {
    require();
    UUID student = Inputs.need(in.studentId(), "Student");
    UUID room = Inputs.need(in.roomId(), "Room");
    tx.executeWithoutResult(t -> {
      var facts =
          jdbc.sql(
                  "select r.beds, h.kind from hostel_room r join hostel h on h.id = r.hostel_id where r.id = ? for update of r")
              .param(room)
              .query((rs, i) -> new Object[] {rs.getInt(1), rs.getString(2)})
              .optional()
              .orElseThrow(() -> ApiException.notFound("Room"));
      String gender =
          jdbc.sql("select coalesce(gender, '') from student where id = ? and status = 'ENROLLED'")
              .param(student)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Student"));
      if (facts[1].equals("BOYS") && gender.equals("FEMALE")
          || facts[1].equals("GIRLS") && gender.equals("MALE")) {
        throw ApiException.conflict("wrong_hostel", "This hostel is not for this student.");
      }
      int bed = Inputs.between(in.bed(), 1, (Integer) facts[0], "Bed");
      try {
        jdbc.sql(
                "insert into hostel_stay (organization_id, student_id, room_id, bed, from_date, monthly_paise, mess) values (?, ?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                student,
                room,
                bed,
                Inputs.today(),
                Inputs.paise(in.monthlyPaise(), "the monthly charge"),
                in.mess() == null ? "VEGETARIAN" : Inputs.oneOf(in.mess(), MESS, "mess"))
            .update();
      } catch (DuplicateKeyException e) {
        throw ApiException.conflict(
            "taken", "That bed is taken, or the student already has a bed.");
      }
      audit.record("hostel.admitted", "student", student.toString(), null, null);
    });
    return home();
  }

  public Home leave(UUID student) {
    require();
    Boarder b = boarder(student);
    if (b.away()) {
      throw ApiException.conflict("away", "Record the student's return first.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql("update hostel_stay set to_date = ? where student_id = ? and to_date is null")
          .params(Inputs.today(), student)
          .update();
      jdbc.sql(
              "update hostel_outing set status = 'CANCELLED' where student_id = ? and status in ('REQUESTED', 'APPROVED')")
          .param(student)
          .update();
      audit.record("hostel.left", "student", student.toString(), null, null);
    });
    return home();
  }

  // ------------------------------------------------------------------ roll calls

  public RollCall rollCall(UUID hostelId, LocalDate day, String slot) {
    require();
    LocalDate on = day == null ? Inputs.today() : day;
    String when = Inputs.oneOf(slot, SLOTS, "roll call");
    var taken =
        jdbc.sql(
                "select id, taken_at from hostel_rollcall where hostel_id = ? and day = ? and slot = ?")
            .params(hostelId, on, when)
            .query((rs, i) ->
                new Object[] {rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant()})
            .optional()
            .orElse(null);
    List<Mark> marks;
    if (taken == null) {
      // Whoever is signed out on an outing starts as out; nobody starts as present.
      marks =
          boarders(" and h.id = :hostel", Map.of("hostel", hostelId)).stream()
              .map(b -> new Mark(b.studentId(), b.name(), b.room(), b.away() ? "OUT" : null))
              .toList();
    } else {
      marks =
          jdbc.sql(
                  "select st.id, st.name, coalesce((select r.name from hostel_stay s join hostel_room r on r.id = s.room_id where s.student_id = st.id order by s.from_date desc limit 1), ''), m.status"
                      + " from hostel_rollmark m join student st on st.id = m.student_id where m.rollcall_id = ? order by 3, 2")
              .param(taken[0])
              .query((rs, i) ->
                  new Mark(
                      rs.getObject(1, UUID.class),
                      rs.getString(2),
                      rs.getString(3),
                      rs.getString(4)))
              .list();
    }
    return new RollCall(hostelId, on, when, taken == null ? null : (Instant) taken[1], marks);
  }

  /** Saves a roll call. Every boarder must be accounted for. */
  public RollCall saveRollCall(UUID hostelId, LocalDate day, String slot, List<MarkInput> marks) {
    RollCall current = rollCall(hostelId, day, slot);
    if (current.day().isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "A roll call cannot be taken in advance.");
    }
    Map<UUID, String> given = new java.util.HashMap<>();
    for (MarkInput m : marks == null ? List.<MarkInput>of() : marks) {
      given.put(m.studentId(), Inputs.oneOf(m.status(), MARKS, "mark"));
    }
    List<String> unmarked =
        current.marks().stream()
            .filter(m -> !given.containsKey(m.studentId()))
            .map(Mark::name)
            .toList();
    if (current.marks().isEmpty() || !unmarked.isEmpty()) {
      throw ApiException.badRequest(
          "missing_field",
          unmarked.isEmpty()
              ? "There are no boarders in this hostel."
              : "Mark every boarder: " + String.join(", ", unmarked) + ".");
    }
    tx.executeWithoutResult(t -> {
      UUID id =
          jdbc.sql(
                  "insert into hostel_rollcall (organization_id, hostel_id, day, slot, taken_by) values (?, ?, ?, ?, ?)"
                      + " on conflict (hostel_id, day, slot) do update set taken_by = excluded.taken_by, taken_at = clock_timestamp() returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  hostelId,
                  current.day(),
                  current.slot(),
                  me())
              .query(UUID.class)
              .single();
      for (Mark m : current.marks()) {
        jdbc.sql(
                "insert into hostel_rollmark (organization_id, rollcall_id, student_id, status) values (?, ?, ?, ?)"
                    + " on conflict (rollcall_id, student_id) do update set status = excluded.status")
            .params(
                TenantContext.requireOrganizationId(), id, m.studentId(), given.get(m.studentId()))
            .update();
      }
      audit.record("hostel.roll_call", "hostel", hostelId.toString(), null, null);
    });
    return rollCall(hostelId, day, slot);
  }

  // ------------------------------------------------------------------ outings

  private List<Outing> outings(String tail, Map<String, Object> params) {
    Instant now = Instant.now();
    return jdbc.sql(
            "select o.id, st.id, st.name, o.leaves_at, o.returns_at, o.reason, o.going_with, o.status, o.reply, o.went_at, o.back_at"
                + " from hostel_outing o join student st on st.id = o.student_id"
                + tail)
        .params(params)
        .query((rs, i) -> {
          Instant returns = rs.getTimestamp(5).toInstant();
          String status = rs.getString(8);
          return new Outing(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getTimestamp(4).toInstant(),
              returns,
              rs.getString(6),
              rs.getString(7),
              status,
              rs.getString(9),
              instant(rs.getTimestamp(10)),
              instant(rs.getTimestamp(11)),
              status.equals("OUT") && now.isAfter(returns));
        })
        .list();
  }

  void request(OutingInput in, UUID guardian) {
    UUID student = Inputs.need(in.studentId(), "Student");
    boarder(student);
    Instant leaves = Inputs.need(in.leavesAt(), "Leaving").atZone(Inputs.IST).toInstant();
    Instant returns = Inputs.need(in.returnsAt(), "Returning").atZone(Inputs.IST).toInstant();
    if (!returns.isAfter(leaves) || returns.isBefore(Instant.now())) {
      throw ApiException.badRequest("invalid_value", "Check the times of leaving and return.");
    }
    boolean clash =
        jdbc.sql(
                    "select count(*) from hostel_outing where student_id = ? and status in ('REQUESTED', 'APPROVED', 'OUT') and leaves_at < ? and returns_at > ?")
                .params(student, Timestamp.from(returns), Timestamp.from(leaves))
                .query(Long.class)
                .single()
            > 0;
    if (clash) {
      throw ApiException.conflict("overlap", "There is already an outing for that time.");
    }
    jdbc.sql(
            "insert into hostel_outing (organization_id, student_id, leaves_at, returns_at, reason, going_with, guardian_id) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            Timestamp.from(leaves),
            Timestamp.from(returns),
            Inputs.req(in.reason(), 300, "Reason"),
            Inputs.req(in.goingWith(), 120, "Who the child goes with"),
            guardian)
        .update();
    audit.record("hostel.outing_requested", "student", student.toString(), null, null);
  }

  public Home addOuting(OutingInput in) {
    require();
    request(in, null);
    return home();
  }

  /** approve, reject, out (leaving now) or back (returned now). */
  public Home move(UUID outingId, String step, String reply) {
    require();
    String text = Inputs.opt(reply, 300, "Note");
    String sql =
        switch (step) {
          case "approve" ->
              "update hostel_outing set status = 'APPROVED', reply = :reply, decided_by = :me where id = :id and status = 'REQUESTED'";
          case "reject" -> {
            Inputs.need(text, "Reason");
            yield "update hostel_outing set status = 'REJECTED', reply = :reply, decided_by = :me where id = :id and status = 'REQUESTED'";
          }
          case "out" ->
              "update hostel_outing set status = 'OUT', went_at = now(), reply = coalesce(:reply, reply), decided_by = coalesce(decided_by, :me)"
                  + " where id = :id and status = 'APPROVED' and leaves_at < now() + interval '2 hours' and returns_at > now()";
          case "back" ->
              "update hostel_outing set status = 'BACK', back_at = now(), reply = coalesce(:reply, reply), decided_by = coalesce(decided_by, :me)"
                  + " where id = :id and status = 'OUT'";
          default -> throw ApiException.notFound("Action");
        };
    int n =
        jdbc.sql(sql)
            .param("reply", text, java.sql.Types.VARCHAR)
            .param("me", me(), java.sql.Types.OTHER)
            .param("id", outingId)
            .update();
    if (n == 0) {
      throw ApiException.conflict(
          "wrong_step",
          step.equals("out")
              ? "Only an approved outing can start, close to its time."
              : "This outing is not at that step.");
    }
    audit.record("hostel.outing_" + step, "hostel_outing", outingId.toString(), null, null);
    return home();
  }

  // ------------------------------------------------------------------ visitors and messages

  private List<Visitor> visitors(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select v.id, st.id, st.name, v.visitor, v.relation, v.arrived_at, v.left_at, v.note from hostel_visitor v join student st on st.id = v.student_id"
                + where
                + " order by v.arrived_at desc limit 100")
        .params(params)
        .query((rs, i) ->
            new Visitor(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getTimestamp(6).toInstant(),
                instant(rs.getTimestamp(7)),
                rs.getString(8)))
        .list();
  }

  public Home visit(UUID student, String visitor, String relation, String note) {
    require();
    boarder(Inputs.need(student, "Student"));
    jdbc.sql(
            "insert into hostel_visitor (organization_id, student_id, visitor, relation, note, recorded_by) values (?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            Inputs.req(visitor, 120, "Visitor"),
            Inputs.req(relation, 60, "Relation"),
            Inputs.opt(note, 300, "Note"),
            me())
        .update();
    audit.record("hostel.visitor", "student", student.toString(), null, null);
    return home();
  }

  public Home visitorLeft(UUID visitorId) {
    require();
    if (jdbc.sql("update hostel_visitor set left_at = now() where id = ? and left_at is null")
            .param(visitorId)
            .update()
        == 0) {
      throw ApiException.conflict("already_left", "This visitor has already left.");
    }
    return home();
  }

  public List<Message> messages(UUID student) {
    require();
    return thread(student);
  }

  private List<Message> thread(UUID student) {
    return jdbc.sql(
            "select id, from_school, author, body, sent_at from hostel_message where student_id = ? order by sent_at desc limit 50")
        .param(student)
        .query((rs, i) ->
            new Message(
                rs.getObject(1, UUID.class),
                rs.getBoolean(2),
                rs.getString(3),
                rs.getString(4),
                rs.getTimestamp(5).toInstant()))
        .list();
  }

  private void write(UUID student, boolean fromSchool, String author, String body) {
    jdbc.sql(
            "insert into hostel_message (organization_id, student_id, from_school, author, body) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            fromSchool,
            author,
            Inputs.req(body, 1000, "Message"))
        .update();
  }

  public List<Message> send(UUID student, String body) {
    require();
    boarder(student);
    String name =
        jdbc.sql("select display_name from app_user where id = ?")
            .param(me())
            .query(String.class)
            .optional()
            .orElse("The hostel");
    write(student, true, name, body);
    audit.record("hostel.message", "student", student.toString(), null, null);
    return thread(student);
  }

  // ------------------------------------------------------------------ charges

  public List<Due> dues(String period) {
    require();
    YearMonth month;
    try {
      month = YearMonth.parse(Inputs.need(period, "Month"));
    } catch (DateTimeParseException e) {
      throw ApiException.badRequest("invalid_value", "Choose a month.");
    }
    return jdbc.sql(
            "select st.id, st.name, coalesce(c.amount_paise, s.monthly_paise), c.amount_paise is not null"
                + " from hostel_stay s join student st on st.id = s.student_id left join hostel_charge c on c.stay_id = s.id and c.period = :period"
                + " where s.monthly_paise > 0 and s.from_date <= :end and (s.to_date is null or s.to_date >= :start) order by st.name")
        .param("period", month.toString())
        .param("start", month.atDay(1))
        .param("end", month.atEndOfMonth())
        .query((rs, i) ->
            new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getBoolean(4)))
        .list();
  }

  /** Adds the month's boarding charge to the fee account of everyone not yet charged. */
  public List<Due> bill(String period, UUID headId) {
    require();
    if (!entitlements.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    Inputs.need(headId, "Fee head");
    tx.executeWithoutResult(t -> {
      jdbc.sql("select pg_advisory_xact_lock(hashtext('hostelbill' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      YearMonth month = YearMonth.parse(period);
      int n = 0;
      for (Due d : dues(period)) {
        if (d.billed()) {
          continue;
        }
        jdbc.sql(
                "insert into hostel_charge (organization_id, stay_id, period, amount_paise)"
                    + " select ?, s.id, ?, ? from hostel_stay s where s.student_id = ? and s.from_date <= ? and (s.to_date is null or s.to_date >= ?)"
                    + " order by s.from_date desc limit 1")
            .params(
                TenantContext.requireOrganizationId(),
                month.toString(),
                d.amountPaise(),
                d.studentId(),
                month.atEndOfMonth(),
                month.atDay(1))
            .update();
        fees.addCharge(
            d.studentId(),
            new FeeService.AdhocInput(
                null, headId, "Boarding " + month, d.amountPaise(), Inputs.today().plusDays(7)));
        n++;
      }
      audit.record("hostel.billed", "hostel_charge", month.toString(), null, Map.of("students", n));
    });
    return dues(period);
  }

  // ------------------------------------------------------------------ for families

  record FamilyBoarder(
      UUID studentId,
      String name,
      String hostel,
      String room,
      int bed,
      String warden,
      String phone,
      List<Outing> outings,
      List<Message> messages) {}

  FamilyBoarder forFamily(UUID studentId) {
    return boarders(" and st.id = :student", Map.of("student", studentId)).stream()
        .findFirst()
        .map(b -> {
          House h =
              houses().stream().filter(x -> x.id().equals(b.hostelId())).findFirst().orElseThrow();
          return new FamilyBoarder(
              studentId,
              b.name(),
              h.name(),
              b.room(),
              b.bed(),
              h.warden(),
              h.phone(),
              outings(
                  " where o.student_id = :student and o.returns_at > now() - interval '30 days' order by o.leaves_at desc",
                  Map.of("student", studentId)),
              thread(studentId));
        })
        .orElse(null);
  }

  void familyCancel(UUID student, UUID outingId) {
    if (jdbc.sql(
                "update hostel_outing set status = 'CANCELLED' where id = ? and student_id = ? and status in ('REQUESTED', 'APPROVED')")
            .params(outingId, student)
            .update()
        == 0) {
      throw ApiException.conflict("closed", "This outing can no longer be cancelled.");
    }
    audit.record("hostel.outing_cancelled", "hostel_outing", outingId.toString(), null, null);
  }

  void familyMessage(UUID student, UUID guardian, String body) {
    boarder(student);
    String name =
        jdbc.sql("select name from guardian where id = ?")
            .param(guardian)
            .query(String.class)
            .single();
    write(student, false, name, body);
  }
}
