package com.shikshablox.modules.aftercare;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.security.SecureRandom;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Programmes, places, the daily register and charges. */
@Service
public class AftercareService {

  static final String MODULE = "AFTERCARE";

  public record Program(
      UUID id,
      String name,
      String kind,
      String description,
      String provider,
      String term,
      String meets,
      String venue,
      int capacity,
      String grades,
      LocalDate bookingOpens,
      LocalDate bookingCloses,
      String allocation,
      boolean drawn,
      long feePaise,
      String feeBasis,
      boolean active,
      long booked,
      long waiting,
      long requested) {}

  public record ProgramInput(
      String name,
      String kind,
      String description,
      String provider,
      String term,
      String meets,
      String venue,
      Integer capacity,
      String grades,
      LocalDate bookingOpens,
      LocalDate bookingCloses,
      String allocation,
      Long feePaise,
      String feeBasis,
      Boolean active) {}

  public record Place(
      UUID studentId,
      String name,
      String classLabel,
      String status,
      Integer position,
      boolean byFamily,
      LocalTime arrived,
      LocalTime left,
      String collectedBy) {}

  public record Due(UUID studentId, String name, long amountPaise, boolean billed) {}

  public record Detail(Program program, boolean manager, LocalDate day, List<Place> places) {}

  public record Overview(boolean manager, boolean billing, List<Program> programs) {}

  private static final Set<String> KINDS = Set.of("ACTIVITY", "DAYCARE");
  private static final Set<String> ALLOCATIONS = Set.of("FIRST_COME", "LOTTERY");
  private static final Set<String> BASES = Set.of("TERM", "MONTH", "HOUR");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final FeeService fees;
  private final SecureRandom random = new SecureRandom();

  AftercareService(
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

  private static boolean manager() {
    var auth =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("aftercare:manage"));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private List<Program> programs(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select p.id, p.name, p.kind, p.description, p.provider, p.term, p.meets, p.venue, p.capacity, p.grades,"
                + " p.booking_opens, p.booking_closes, p.allocation, p.drawn_at is not null, p.fee_paise, p.fee_basis, p.active,"
                + " (select count(*) from care_booking b where b.program_id = p.id and b.status = 'BOOKED'),"
                + " (select count(*) from care_booking b where b.program_id = p.id and b.status = 'WAITING'),"
                + " (select count(*) from care_booking b where b.program_id = p.id and b.status = 'REQUESTED')"
                + " from care_program p"
                + where
                + " order by p.active desc, p.name")
        .params(params)
        .query((rs, i) ->
            new Program(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getInt(9),
                rs.getString(10),
                rs.getDate(11).toLocalDate(),
                rs.getDate(12).toLocalDate(),
                rs.getString(13),
                rs.getBoolean(14),
                rs.getLong(15),
                rs.getString(16),
                rs.getBoolean(17),
                rs.getLong(18),
                rs.getLong(19),
                rs.getLong(20)))
        .list();
  }

  private Program program(UUID id) {
    return programs(" where p.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Programme"));
  }

  public Overview overview() {
    require();
    return new Overview(
        manager(), manager() && entitlements.hasModule("FEES"), programs("", Map.of()));
  }

  public Detail detail(UUID id, LocalDate day) {
    require();
    Program p = program(id);
    LocalDate on = day == null ? Inputs.today() : day;
    List<Place> places =
        jdbc.sql(
                "select st.id, st.name, "
                    + Inputs.CLASS_LABEL
                    + ", b.status, b.position, b.by_family, v.arrived, v.left_at, v.collected_by"
                    + " from care_booking b join student st on st.id = b.student_id"
                    + " left join care_visit v on v.program_id = b.program_id and v.student_id = st.id and v.day = :day"
                    + Inputs.CURRENT_CLASS
                    + " where b.program_id = :program order by case b.status when 'BOOKED' then 0 when 'WAITING' then 1 else 2 end, b.position, st.name")
            .param("day", on)
            .param("program", id)
            .query((rs, i) -> {
              Time in = rs.getTime(7);
              Time out = rs.getTime(8);
              return new Place(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  (Integer) rs.getObject(5),
                  rs.getBoolean(6),
                  in == null ? null : in.toLocalTime(),
                  out == null ? null : out.toLocalTime(),
                  rs.getString(9));
            })
            .list();
    return new Detail(p, manager(), on, places);
  }

  public Detail save(UUID id, ProgramInput in) {
    require();
    if (id != null) {
      program(id);
    }
    LocalDate opens = in.bookingOpens() == null ? Inputs.today() : in.bookingOpens();
    LocalDate closes = Inputs.need(in.bookingCloses(), "Last day for booking");
    if (closes.isBefore(opens)) {
      throw ApiException.badRequest("invalid_value", "Booking closes after it opens.");
    }
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind");
    String basis = Inputs.oneOf(in.feeBasis(), BASES, "way of charging");
    if (basis.equals("HOUR") && !kind.equals("DAYCARE")) {
      throw ApiException.badRequest("invalid_value", "Hourly charging is for day-care.");
    }
    UUID saved = id == null ? UUID.randomUUID() : id;
    try {
      jdbc.sql(
              "insert into care_program (id, organization_id, name, kind, description, provider, term, meets, venue, capacity, grades, booking_opens, booking_closes, allocation, fee_paise, fee_basis, active)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do update set name = excluded.name, kind = excluded.kind,"
                  + " description = excluded.description, provider = excluded.provider, term = excluded.term, meets = excluded.meets, venue = excluded.venue,"
                  + " capacity = excluded.capacity, grades = excluded.grades, booking_opens = excluded.booking_opens, booking_closes = excluded.booking_closes,"
                  + " allocation = excluded.allocation, fee_paise = excluded.fee_paise, fee_basis = excluded.fee_basis, active = excluded.active")
          .params(
              saved,
              TenantContext.requireOrganizationId(),
              Inputs.req(in.name(), 80, "Name"),
              kind,
              Inputs.opt(in.description(), 500, "Description"),
              Inputs.opt(in.provider(), 120, "Provider"),
              Inputs.opt(in.term(), 40, "Term"),
              Inputs.opt(in.meets(), 120, "Meets"),
              Inputs.opt(in.venue(), 80, "Venue"),
              Inputs.between(in.capacity(), 1, 500, "Places"),
              Inputs.opt(in.grades(), 300, "Classes"),
              opens,
              closes,
              Inputs.oneOf(in.allocation(), ALLOCATIONS, "way of giving places"),
              Inputs.paise(in.feePaise(), "the charge"),
              basis,
              in.active() == null || in.active())
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a programme with this name.");
    }
    tx.executeWithoutResult(t -> promote(saved));
    audit.record("care.program_saved", "care_program", saved.toString(), null, null);
    return detail(saved, null);
  }

  /** Whether the student's class is among those named; every class when none are. */
  private boolean eligible(Program p, UUID student) {
    if (p.grades() == null) {
      return true;
    }
    List<String> allowed =
        Arrays.stream(p.grades().split(","))
            .map(g -> g.trim().toLowerCase())
            .filter(g -> !g.isEmpty())
            .toList();
    return jdbc.sql(
            "select lower(c.grade) from student st" + Inputs.CURRENT_CLASS + " where st.id = ?")
        .param(student)
        .query((rs, i) -> rs.getString(1) == null ? "" : rs.getString(1))
        .optional()
        .map(allowed::contains)
        .orElse(false);
  }

  private void lock(UUID program) {
    jdbc.sql("select id from care_program where id = ? for update")
        .param(program)
        .query(UUID.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Programme"));
  }

  private long count(UUID program, String status) {
    return jdbc.sql("select count(*) from care_booking where program_id = ? and status = ?")
        .params(program, status)
        .query(Long.class)
        .single();
  }

  void book(UUID programId, UUID studentId, boolean byFamily) {
    tx.executeWithoutResult(t -> {
      lock(programId);
      Program p = program(programId);
      if (jdbc.sql("select count(*) from student where id = ? and status = 'ENROLLED'")
              .param(studentId)
              .query(Long.class)
              .single()
          == 0) {
        throw ApiException.notFound("Student");
      }
      LocalDate today = Inputs.today();
      if (!p.active()
          || byFamily && (today.isBefore(p.bookingOpens()) || today.isAfter(p.bookingCloses()))) {
        throw ApiException.conflict("closed", "Booking for this programme is closed.");
      }
      if (!eligible(p, studentId)) {
        throw ApiException.conflict("not_eligible", "This programme is for " + p.grades() + ".");
      }
      boolean lottery = p.allocation().equals("LOTTERY") && !p.drawn();
      String status =
          lottery ? "REQUESTED" : count(programId, "BOOKED") < p.capacity() ? "BOOKED" : "WAITING";
      Integer position =
          status.equals("WAITING")
              ? jdbc.sql(
                      "select coalesce(max(position), 0) + 1 from care_booking where program_id = ?")
                  .param(programId)
                  .query(Integer.class)
                  .single()
              : null;
      int n =
          jdbc.sql(
                  "insert into care_booking (organization_id, program_id, student_id, status, position, by_family) values (?, ?, ?, ?, ?, ?) on conflict do nothing")
              .params(
                  TenantContext.requireOrganizationId(),
                  programId,
                  studentId,
                  status,
                  position,
                  byFamily)
              .update();
      if (n == 0) {
        throw ApiException.conflict("duplicate", "This student is already on the list.");
      }
      audit.record(
          "care.booked",
          "care_program",
          programId.toString(),
          null,
          Map.of("student", studentId.toString(), "status", status));
    });
  }

  void cancel(UUID programId, UUID studentId) {
    tx.executeWithoutResult(t -> {
      lock(programId);
      if (jdbc.sql("delete from care_booking where program_id = ? and student_id = ?")
              .params(programId, studentId)
              .update()
          == 0) {
        throw ApiException.notFound("Booking");
      }
      promote(programId);
      audit.record(
          "care.cancelled",
          "care_program",
          programId.toString(),
          null,
          Map.of("student", studentId.toString()));
    });
  }

  /** Gives free places to the head of the waiting list. */
  private void promote(UUID programId) {
    Program p = program(programId);
    long free = p.capacity() - p.booked();
    if (free > 0) {
      jdbc.sql(
              "update care_booking set status = 'BOOKED', position = null where program_id = :p and student_id in"
                  + " (select student_id from care_booking where program_id = :p and status = 'WAITING' order by position limit :n)")
          .param("p", programId)
          .param("n", free)
          .update();
    }
  }

  public Detail add(UUID programId, UUID studentId) {
    require();
    book(programId, Inputs.need(studentId, "Student"), false);
    return detail(programId, null);
  }

  public Detail remove(UUID programId, UUID studentId) {
    require();
    cancel(programId, studentId);
    return detail(programId, null);
  }

  /** Draws places by lot, once, after booking has closed. */
  public Detail draw(UUID programId) {
    require();
    tx.executeWithoutResult(t -> {
      lock(programId);
      Program p = program(programId);
      if (!p.allocation().equals("LOTTERY") || p.drawn()) {
        throw ApiException.conflict("no_draw", "There is no draw to make.");
      }
      if (!Inputs.today().isAfter(p.bookingCloses())) {
        throw ApiException.conflict("still_open", "Draw after the last day for booking.");
      }
      List<UUID> asked =
          new ArrayList<>(
              jdbc.sql(
                      "select student_id from care_booking where program_id = ? and status = 'REQUESTED' order by requested_at")
                  .param(programId)
                  .query(UUID.class)
                  .list());
      Collections.shuffle(asked, random);
      long free = p.capacity() - p.booked();
      for (int i = 0; i < asked.size(); i++) {
        boolean in = i < free;
        jdbc.sql(
                "update care_booking set status = ?, position = ? where program_id = ? and student_id = ?")
            .params(
                in ? "BOOKED" : "WAITING",
                in ? null : (int) (i - free + 1),
                programId,
                asked.get(i))
            .update();
      }
      jdbc.sql("update care_program set drawn_at = now() where id = ?").param(programId).update();
      audit.record(
          "care.drawn",
          "care_program",
          programId.toString(),
          null,
          Map.of("requests", asked.size()));
    });
    return detail(programId, null);
  }

  // ------------------------------------------------------------------ daily register

  private static LocalTime now() {
    return LocalTime.now(Inputs.IST).truncatedTo(ChronoUnit.MINUTES);
  }

  public Detail arrive(UUID programId, UUID studentId, LocalTime at) {
    require();
    if (detail(programId, null).places().stream()
        .noneMatch(x -> x.studentId().equals(studentId) && x.status().equals("BOOKED"))) {
      throw ApiException.conflict("not_booked", "This student has no place in the programme.");
    }
    try {
      jdbc.sql(
              "insert into care_visit (organization_id, program_id, student_id, day, arrived, recorded_by) values (?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              programId,
              studentId,
              Inputs.today(),
              Time.valueOf(at == null ? now() : at),
              me())
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "Already checked in today.");
    }
    return detail(programId, null);
  }

  public Detail leave(UUID programId, UUID studentId, LocalTime at, String collectedBy) {
    require();
    String who = Inputs.req(collectedBy, 120, "Who collected the child");
    LocalTime time = at == null ? now() : at;
    int n =
        jdbc.sql(
                "update care_visit set left_at = ?, collected_by = ? where program_id = ? and student_id = ? and day = ? and left_at is null and arrived <= ?")
            .params(
                Time.valueOf(time), who, programId, studentId, Inputs.today(), Time.valueOf(time))
            .update();
    if (n == 0) {
      throw ApiException.conflict(
          "not_here", "Check the child in first, and give a time after the arrival.");
    }
    audit.record(
        "care.collected",
        "care_program",
        programId.toString(),
        null,
        Map.of("student", studentId.toString()));
    return detail(programId, null);
  }

  // ------------------------------------------------------------------ charges

  private static YearMonth month(String period) {
    try {
      return YearMonth.parse(Inputs.need(period, "Month"));
    } catch (DateTimeParseException e) {
      throw ApiException.badRequest("invalid_value", "Choose a month.");
    }
  }

  /** What each student owes for a period: the term, or a month as {@code 2026-12}. */
  public List<Due> dues(UUID programId, String period) {
    require();
    Program p = program(programId);
    String key = p.feeBasis().equals("TERM") ? "TERM" : month(period).toString();
    Map<UUID, Due> out = new LinkedHashMap<>();
    if (p.feePaise() == 0) {
      return List.of();
    }
    if (p.feeBasis().equals("HOUR")) {
      YearMonth m = month(period);
      record Row(UUID student, String name, CareRules.Stay stay) {}
      Map<UUID, List<Row>> stays = new LinkedHashMap<>();
      jdbc.sql(
              "select st.id, st.name, v.arrived, v.left_at from care_visit v join student st on st.id = v.student_id"
                  + " where v.program_id = ? and v.left_at is not null and v.day between ? and ? order by st.name, v.day")
          .params(programId, m.atDay(1), m.atEndOfMonth())
          .query((rs, i) ->
              new Row(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  new CareRules.Stay(rs.getTime(3).toLocalTime(), rs.getTime(4).toLocalTime())))
          .list()
          .forEach(r -> stays.computeIfAbsent(r.student(), x -> new ArrayList<>()).add(r));
      stays.forEach((id, rows) ->
          out.put(
              id,
              new Due(
                  id,
                  rows.get(0).name(),
                  CareRules.hourly(rows.stream().map(Row::stay).toList(), p.feePaise()),
                  false)));
    } else {
      jdbc.sql(
              "select st.id, st.name from care_booking b join student st on st.id = b.student_id where b.program_id = ? and b.status = 'BOOKED' order by st.name")
          .param(programId)
          .query(
              (rs, i) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), p.feePaise(), false))
          .list()
          .forEach(d -> out.put(d.studentId(), d));
    }
    jdbc.sql(
            "select c.student_id, st.name, c.amount_paise from care_charge c join student st on st.id = c.student_id where c.program_id = ? and c.period = ?")
        .params(programId, key)
        .query(
            (rs, i) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), true))
        .list()
        .forEach(d -> out.put(d.studentId(), d));
    return List.copyOf(out.values());
  }

  public List<Due> bill(UUID programId, UUID headId, String period) {
    require();
    if (!entitlements.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    Inputs.need(headId, "Fee head");
    Program p = program(programId);
    String key = p.feeBasis().equals("TERM") ? "TERM" : month(period).toString();
    if (p.feeBasis().equals("HOUR") && !month(period).atEndOfMonth().isBefore(Inputs.today())) {
      throw ApiException.conflict("month_open", "Charge hours after the month has ended.");
    }
    tx.executeWithoutResult(t -> {
      lock(programId);
      int n = 0;
      for (Due d : dues(programId, period)) {
        if (d.billed()) {
          continue;
        }
        jdbc.sql(
                "insert into care_charge (organization_id, program_id, student_id, period, amount_paise) values (?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                programId,
                d.studentId(),
                key,
                d.amountPaise())
            .update();
        fees.addCharge(
            d.studentId(),
            new FeeService.AdhocInput(
                null,
                headId,
                p.name() + (key.equals("TERM") ? "" : " " + key),
                d.amountPaise(),
                Inputs.today().plusDays(7)));
        n++;
      }
      audit.record(
          "care.billed",
          "care_program",
          programId.toString(),
          null,
          Map.of("period", key, "students", n));
    });
    return dues(programId, period);
  }

  // ------------------------------------------------------------------ for families

  record FamilyProgram(
      UUID id,
      String name,
      String description,
      String meets,
      String venue,
      String provider,
      long feePaise,
      String feeBasis,
      String allocation,
      LocalDate bookingCloses,
      boolean open,
      String status,
      Integer position,
      LocalTime arrived,
      LocalTime left,
      String collectedBy) {}

  List<FamilyProgram> forFamily(UUID studentId) {
    LocalDate today = Inputs.today();
    List<FamilyProgram> out = new ArrayList<>();
    for (Program p : programs(" where p.active", Map.of())) {
      var mine =
          jdbc.sql(
                  "select b.status, b.position, v.arrived, v.left_at, v.collected_by from care_booking b"
                      + " left join care_visit v on v.program_id = b.program_id and v.student_id = b.student_id and v.day = ?"
                      + " where b.program_id = ? and b.student_id = ?")
              .params(today, p.id(), studentId)
              .query((rs, i) ->
                  new Object[] {
                    rs.getString(1), rs.getObject(2), rs.getTime(3), rs.getTime(4), rs.getString(5)
                  })
              .optional()
              .orElse(null);
      boolean open = !today.isBefore(p.bookingOpens()) && !today.isAfter(p.bookingCloses());
      if (mine == null && !(open && eligible(p, studentId))) {
        continue;
      }
      out.add(
          new FamilyProgram(
              p.id(),
              p.name(),
              p.description(),
              p.meets(),
              p.venue(),
              p.provider(),
              p.feePaise(),
              p.feeBasis(),
              p.allocation(),
              p.bookingCloses(),
              open,
              mine == null ? null : (String) mine[0],
              mine == null ? null : (Integer) mine[1],
              mine == null || mine[2] == null ? null : ((Time) mine[2]).toLocalTime(),
              mine == null || mine[3] == null ? null : ((Time) mine[3]).toLocalTime(),
              mine == null ? null : (String) mine[4]));
    }
    return out;
  }
}
