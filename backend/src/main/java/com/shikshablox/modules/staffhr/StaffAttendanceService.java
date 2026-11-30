package com.shikshablox.modules.staffhr;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Staff attendance: marked by HR or by self check-in near the school, and the monthly register that
 * payroll uses.
 */
@Service
public class StaffAttendanceService {

  static final int EDIT_DAYS = 60;
  private static final Set<String> MARKS = Set.of("P", "A", "H", "LV", "OD");

  public record Mark(
      UUID staffId,
      String name,
      String employeeCode,
      String department,
      String status,
      boolean late,
      Instant checkIn,
      Instant checkOut,
      String source,
      Integer distanceM,
      String note) {}

  public record DaySheet(LocalDate date, boolean workingDay, String holiday, List<Mark> staff) {}

  public record MarkInput(UUID staffId, String status, Boolean late, String note) {}

  public record Location(BigDecimal latitude, BigDecimal longitude) {}

  public record Today(
      LocalDate date,
      boolean selfCheckin,
      boolean workingDay,
      String status,
      Instant checkIn,
      Instant checkOut,
      boolean late) {}

  public record DayMark(LocalDate date, String status, boolean late) {}

  public record RegisterRow(
      UUID staffId,
      String employeeCode,
      String name,
      String department,
      int workingDays,
      BigDecimal present,
      BigDecimal paidLeave,
      BigDecimal unpaidLeave,
      BigDecimal absent,
      int unmarked,
      int lateDays,
      BigDecimal lossOfPay) {}

  public record Register(String month, int workingDays, List<RegisterRow> rows) {}

  /** A person's month as payroll needs it: days employed and loss of pay from the register. */
  public record PayrollDays(
      UUID staffId,
      String employeeCode,
      String name,
      String designation,
      int employedDays,
      int workingDays,
      int employedWorkingDays,
      BigDecimal lossOfPay,
      int unmarked) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final HrSupport support;

  StaffAttendanceService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, HrSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  public DaySheet day(LocalDate date) {
    support.require("staff_attendance");
    LocalDate d = date == null ? HrSupport.today() : date;
    String holiday =
        jdbc.sql("select name from hr_holiday where date = ?")
            .param(d)
            .query(String.class)
            .optional()
            .orElse(null);
    boolean working =
        holiday == null && !support.settings().weeklyOffs().contains(d.getDayOfWeek().getValue());
    List<Mark> marks =
        jdbc.sql(
                "select s.id, s.name, s.employee_code, s.department, a.status, coalesce(a.late, false), a.check_in, a.check_out, a.source, a.distance_m, a.note"
                    + " from staff s left join staff_attendance a on a.staff_id = s.id and a.date = ?"
                    + " where (s.join_date is null or s.join_date <= ?) and (s.exit_date is null or s.exit_date >= ?) order by s.name")
            .params(d, d, d)
            .query((rs, i) ->
                new Mark(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getBoolean(6),
                    instant(rs, 7),
                    instant(rs, 8),
                    rs.getString(9),
                    (Integer) rs.getObject(10),
                    rs.getString(11)))
            .list();
    return new DaySheet(d, working, holiday, marks);
  }

  private static Instant instant(ResultSet rs, int i) throws SQLException {
    Timestamp t = rs.getTimestamp(i);
    return t == null ? null : t.toInstant();
  }

  /** Saves HR's marks for a day. People on approved leave keep it until the leave is withdrawn. */
  public DaySheet mark(LocalDate date, List<MarkInput> marks) {
    support.require("staff_attendance");
    if (date == null
        || date.isAfter(HrSupport.today())
        || date.isBefore(HrSupport.today().minusDays(EDIT_DAYS))) {
      throw ApiException.badRequest(
          "invalid_date", "Attendance can be marked for the last " + EDIT_DAYS + " days.");
    }
    if (marks == null || marks.isEmpty() || marks.size() > 1000) {
      throw ApiException.badRequest("missing_field", "Nothing to save.");
    }
    tx.executeWithoutResult(t -> {
      for (MarkInput m : marks) {
        HrSupport.Person p = support.person(m.staffId());
        if (!p.employedOn(date)) {
          throw ApiException.badRequest(
              "not_employed", p.name() + " was not employed on this date.");
        }
        if (m.status() == null || m.status().isBlank()) {
          // Clearing a wrong mark; leave days are changed by withdrawing the leave.
          jdbc.sql(
                  "delete from staff_attendance where staff_id = ? and date = ? and source <> 'LEAVE'")
              .params(m.staffId(), date)
              .update();
          continue;
        }
        String status = HrSupport.oneOf(m.status(), MARKS, "attendance mark");
        boolean onLeave =
            jdbc.sql(
                        "select count(*) from staff_attendance where staff_id = ? and date = ? and source = 'LEAVE' and status <> ?")
                    .params(m.staffId(), date, status)
                    .query(Long.class)
                    .single()
                > 0;
        if (onLeave) {
          throw ApiException.conflict(
              "on_leave",
              p.name() + " has approved leave on this date. Withdraw the leave to change it.");
        }
        jdbc.sql(
                "insert into staff_attendance (organization_id, staff_id, date, status, late, note, marked_by) values (?, ?, ?, ?, ?, ?, ?)"
                    + " on conflict (staff_id, date) do update set status = excluded.status, late = excluded.late, note = excluded.note,"
                    + " marked_by = excluded.marked_by, source = case when staff_attendance.source = 'LEAVE' then 'LEAVE'"
                    + " when staff_attendance.status = excluded.status then staff_attendance.source else 'MANUAL' end")
            .params(
                TenantContext.requireOrganizationId(),
                m.staffId(),
                date,
                status,
                Boolean.TRUE.equals(m.late()),
                HrSupport.opt(m.note(), 200, "Note"),
                TenantContext.userId().orElse(null))
            .update();
      }
      audit.record(
          "hr.attendance_marked",
          "staff_attendance",
          date.toString(),
          null,
          Map.of("count", marks.size()));
    });
    return day(date);
  }

  // ------------------------------------------------------------------ self service

  Today today(HrSupport.Person me) {
    LocalDate d = HrSupport.today();
    HrSupport.Settings s = support.settings();
    boolean working =
        !s.weeklyOffs().contains(d.getDayOfWeek().getValue()) && support.holidays(d, d).isEmpty();
    boolean self = s.selfCheckin() && support.has("self_checkin");
    return jdbc.sql(
            "select status, check_in, check_out, late from staff_attendance where staff_id = ? and date = ?")
        .params(me.id(), d)
        .query((rs, i) ->
            new Today(
                d,
                self,
                working,
                rs.getString(1),
                instant(rs, 2),
                instant(rs, 3),
                rs.getBoolean(4)))
        .optional()
        .orElse(new Today(d, self, working, null, null, null, false));
  }

  private int distanceFromSchool(Location at) {
    HrSupport.Settings s = support.settings();
    if (!s.selfCheckin() || s.latitude() == null || s.longitude() == null) {
      throw ApiException.conflict("self_off", "The school has not turned on self check-in.");
    }
    if (at == null
        || at.latitude() == null
        || at.longitude() == null
        || at.latitude().abs().compareTo(BigDecimal.valueOf(90)) > 0
        || at.longitude().abs().compareTo(BigDecimal.valueOf(180)) > 0) {
      throw ApiException.badRequest(
          "no_location", "Allow location access so that we can see you are at school.");
    }
    int distance =
        HrRules.distanceMetres(
            s.latitude().doubleValue(),
            s.longitude().doubleValue(),
            at.latitude().doubleValue(),
            at.longitude().doubleValue());
    if (distance > s.radiusM()) {
      throw ApiException.conflict(
          "too_far",
          "You seem to be " + distance + " m from the school (allowed: " + s.radiusM() + " m).");
    }
    return distance;
  }

  void checkIn(HrSupport.Person me, Location at) {
    support.require("self_checkin");
    int distance = distanceFromSchool(at);
    HrSupport.Settings s = support.settings();
    LocalDate d = HrSupport.today();
    boolean late =
        HrRules.isLate(LocalTime.now(HrSupport.IST), s.dayStarts(), s.lateAfterMinutes());
    int n =
        jdbc.sql(
                "insert into staff_attendance (organization_id, staff_id, date, status, late, check_in, source, distance_m, marked_by)"
                    + " values (?, ?, ?, 'P', ?, now(), 'SELF', ?, ?) on conflict (staff_id, date) do nothing")
            .params(
                TenantContext.requireOrganizationId(),
                me.id(),
                d,
                late,
                distance,
                TenantContext.userId().orElse(null))
            .update();
    if (n == 0) {
      throw ApiException.conflict("already_marked", "Your attendance for today is already marked.");
    }
    audit.record("hr.checked_in", "staff", me.id().toString(), null, Map.of("distance", distance));
  }

  void checkOut(HrSupport.Person me, Location at) {
    support.require("self_checkin");
    distanceFromSchool(at);
    int n =
        jdbc.sql(
                "update staff_attendance set check_out = now() where staff_id = ? and date = ? and check_in is not null and check_out is null")
            .params(me.id(), HrSupport.today())
            .update();
    if (n == 0) {
      throw ApiException.conflict(
          "not_checked_in", "Check in first, or you have already checked out.");
    }
    audit.record("hr.checked_out", "staff", me.id().toString(), null, null);
  }

  List<DayMark> recent(UUID staffId) {
    return jdbc.sql(
            "select date, status, late from staff_attendance where staff_id = ? and date >= ? order by date desc")
        .params(staffId, HrSupport.today().minusDays(30))
        .query((rs, i) ->
            new DayMark(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getBoolean(3)))
        .list();
  }

  // ------------------------------------------------------------------ register

  /** The month per person, counting working days up to today for the current month. */
  public Register register(String month) {
    support.require("staff_attendance");
    YearMonth ym;
    try {
      ym =
          month == null || month.isBlank()
              ? YearMonth.from(HrSupport.today())
              : YearMonth.parse(month);
    } catch (java.time.format.DateTimeParseException e) {
      throw ApiException.badRequest("invalid_month", "Choose a month.");
    }
    LocalDate from = ym.atDay(1);
    if (from.isAfter(HrSupport.today())) {
      throw ApiException.badRequest("invalid_month", "That month has not started.");
    }
    LocalDate to =
        ym.atEndOfMonth().isAfter(HrSupport.today()) ? HrSupport.today() : ym.atEndOfMonth();
    HrSupport.Settings s = support.settings();
    List<LocalDate> working =
        HrRules.workingDays(from, to, s.weeklyOffs(), support.holidays(from, to));
    Map<UUID, Map<LocalDate, HrRules.Day>> marks = new HashMap<>();
    jdbc.sql("select staff_id, date, status, late from staff_attendance where date between ? and ?")
        .params(from, to)
        .query((rs, i) -> {
          marks
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>())
              .put(
                  rs.getObject(2, LocalDate.class),
                  new HrRules.Day(rs.getString(3), rs.getBoolean(4)));
          return null;
        })
        .list();
    Map<UUID, Map<LocalDate, HrRules.Leave>> leave = new HashMap<>();
    jdbc.sql(
            "select l.staff_id, l.from_date, l.to_date, l.half_day, t.paid from staff_leave l join leave_type t on t.id = l.leave_type_id"
                + " where l.status = 'APPROVED' and l.from_date <= ? and l.to_date >= ?")
        .params(to, from)
        .query((rs, i) -> {
          UUID staff = rs.getObject(1, UUID.class);
          LocalDate a = rs.getObject(2, LocalDate.class);
          LocalDate b = rs.getObject(3, LocalDate.class);
          HrRules.Leave l = new HrRules.Leave(rs.getBoolean(5), rs.getBoolean(4));
          for (LocalDate d = a; !d.isAfter(b); d = d.plusDays(1)) {
            leave.computeIfAbsent(staff, k -> new HashMap<>()).put(d, l);
          }
          return null;
        })
        .list();
    record Who(UUID id, String code, String name, String department, HrSupport.Person person) {}
    List<RegisterRow> rows = new ArrayList<>();
    jdbc.sql(
            "select id, user_id, name, status, join_date, exit_date, employee_code, department from staff"
                + " where (join_date is null or join_date <= ?) and (exit_date is null or exit_date >= ?) order by name")
        .params(to, from)
        .query((rs, i) ->
            new Who(
                rs.getObject(1, UUID.class),
                rs.getString(7),
                rs.getString(3),
                rs.getString(8),
                HrSupport.person(rs, i)))
        .list()
        .forEach(w -> {
          HrRules.Month m =
              HrRules.month(
                  working.stream().filter(w.person()::employedOn).toList(),
                  marks.getOrDefault(w.id(), Map.of()),
                  leave.getOrDefault(w.id(), Map.of()));
          rows.add(
              new RegisterRow(
                  w.id(),
                  w.code(),
                  w.name(),
                  w.department(),
                  m.workingDays(),
                  m.present(),
                  m.paidLeave(),
                  m.unpaidLeave(),
                  m.absent(),
                  m.unmarked(),
                  m.lateDays(),
                  m.lossOfPay()));
        });
    return new Register(ym.toString(), working.size(), rows);
  }

  /**
   * Everyone employed at any time in a month. Loss of pay and unmarked days count up to today; the
   * days employed and the working days cover the whole month.
   */
  public List<PayrollDays> payrollDays(YearMonth month) {
    Map<UUID, RegisterRow> marked = new HashMap<>();
    register(month.toString()).rows().forEach(r -> marked.put(r.staffId(), r));
    LocalDate from = month.atDay(1);
    LocalDate to = month.atEndOfMonth();
    List<LocalDate> working =
        HrRules.workingDays(from, to, support.settings().weeklyOffs(), support.holidays(from, to));
    return jdbc.sql(
            "select id, employee_code, name, designation, join_date, exit_date from staff"
                + " where (join_date is null or join_date <= ?) and (exit_date is null or exit_date >= ?) order by name")
        .params(to, from)
        .query((rs, i) -> {
          UUID id = rs.getObject(1, UUID.class);
          LocalDate joined = rs.getObject(5, LocalDate.class);
          LocalDate left = rs.getObject(6, LocalDate.class);
          LocalDate first = joined == null || joined.isBefore(from) ? from : joined;
          LocalDate last = left == null || left.isAfter(to) ? to : left;
          RegisterRow row = marked.get(id);
          return new PayrollDays(
              id,
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              (int) java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1,
              working.size(),
              (int) working.stream().filter(d -> !d.isBefore(first) && !d.isAfter(last)).count(),
              row == null ? BigDecimal.ZERO : row.lossOfPay(),
              row == null ? 0 : row.unmarked());
        })
        .list();
  }

  /** The register as a spreadsheet: the attendance and leave inputs for payroll. */
  public String registerCsv(String month) {
    support.require("payroll_inputs");
    Register r = register(month);
    StringBuilder out =
        new StringBuilder(
            "Month,Employee code,Name,Department,Working days,Present,Paid leave,Unpaid leave,Absent,Unmarked,Late days,Loss of pay days\n");
    for (RegisterRow x : r.rows()) {
      out.append(
              String.join(
                  ",",
                  r.month(),
                  cell(x.employeeCode()),
                  cell(x.name()),
                  cell(x.department()),
                  Integer.toString(x.workingDays()),
                  x.present().toPlainString(),
                  x.paidLeave().toPlainString(),
                  x.unpaidLeave().toPlainString(),
                  x.absent().toPlainString(),
                  Integer.toString(x.unmarked()),
                  Integer.toString(x.lateDays()),
                  x.lossOfPay().toPlainString()))
          .append('\n');
    }
    audit.record("hr.register_exported", "staff_attendance", r.month(), null, null);
    return out.toString();
  }

  static String cell(String v) {
    if (v == null) {
      return "";
    }
    // A leading formula character would run in a spreadsheet; line breaks must stay inside quotes.
    String t = !v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    boolean quote = t.chars().anyMatch(ch -> ",\"\r\n".indexOf(ch) >= 0);
    return quote ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
  }
}
