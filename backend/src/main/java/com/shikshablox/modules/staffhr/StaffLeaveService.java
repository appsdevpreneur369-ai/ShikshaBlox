package com.shikshablox.modules.staffhr;

import com.shikshablox.modules.timetable.TimetableService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Staff leave: balances per leave year, applications, approval. Approved leave is written into
 * staff attendance and, for teachers, raises a substitution need in the timetable.
 */
@Service
public class StaffLeaveService {

  static final int PAST_DAYS = 60;
  static final int LONGEST_DAYS = 180;

  public record Balance(
      UUID typeId,
      String code,
      String name,
      boolean paid,
      BigDecimal annualDays,
      BigDecimal adjusted,
      BigDecimal used,
      BigDecimal pending,
      BigDecimal available) {}

  public record LeaveInput(
      UUID typeId, LocalDate from, LocalDate to, Boolean halfDay, String reason) {}

  public record Application(
      UUID id,
      UUID staffId,
      String staffName,
      String type,
      boolean paid,
      LocalDate from,
      LocalDate to,
      boolean halfDay,
      BigDecimal days,
      String reason,
      String status,
      String decidedBy,
      String decisionNote) {}

  private record Row(
      UUID staffId,
      UUID typeId,
      int year,
      LocalDate from,
      LocalDate to,
      boolean half,
      BigDecimal days,
      String status) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final HrSupport support;
  private final TimetableService timetable;

  StaffLeaveService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      HrSupport support,
      @Lazy TimetableService timetable) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.timetable = timetable;
  }

  /** Balances of one person for the leave year containing today (or the given year). */
  public List<Balance> balances(UUID staffId, Integer year) {
    support.require("staff_leave");
    support.person(staffId);
    int y =
        year != null
            ? year
            : HrRules.leaveYear(HrSupport.today(), support.settings().leaveYearStart());
    return jdbc
        .sql(
            "select t.id, t.code, t.name, t.paid, t.annual_days, t.active,"
                + " coalesce((select sum(days) from leave_adjustment a where a.leave_type_id = t.id and a.staff_id = ? and a.leave_year = ?), 0),"
                + " coalesce((select sum(days) from staff_leave l where l.leave_type_id = t.id and l.staff_id = ? and l.leave_year = ? and l.status = 'APPROVED'), 0),"
                + " coalesce((select sum(days) from staff_leave l where l.leave_type_id = t.id and l.staff_id = ? and l.leave_year = ? and l.status = 'PENDING'), 0)"
                + " from leave_type t order by t.sort_order, t.name")
        .params(staffId, y, staffId, y, staffId, y)
        .query((rs, i) -> {
          BigDecimal annual = rs.getBigDecimal(5);
          BigDecimal adjusted = rs.getBigDecimal(7);
          BigDecimal used = rs.getBigDecimal(8);
          BigDecimal pending = rs.getBigDecimal(9);
          boolean show = rs.getBoolean(6) || used.signum() != 0 || pending.signum() != 0;
          return show
              ? new Balance(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getBoolean(4),
                  annual,
                  adjusted,
                  used,
                  pending,
                  annual.add(adjusted).subtract(used))
              : null;
        })
        .list()
        .stream()
        .filter(java.util.Objects::nonNull)
        .toList();
  }

  /** Adds or removes days from a balance (carried forward, comp-off, correction). */
  public List<Balance> adjust(UUID staffId, UUID typeId, BigDecimal days, String reason) {
    support.require("staff_leave");
    support.person(staffId);
    if (days == null
        || days.signum() == 0
        || days.abs().compareTo(BigDecimal.valueOf(365)) > 0
        || days.remainder(new BigDecimal("0.5")).signum() != 0) {
      throw ApiException.badRequest(
          "invalid_days", "Give the days to add or remove, in half days.");
    }
    requireType(typeId);
    jdbc.sql(
            "insert into leave_adjustment (organization_id, staff_id, leave_type_id, leave_year, days, reason, created_by) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            staffId,
            typeId,
            HrRules.leaveYear(HrSupport.today(), support.settings().leaveYearStart()),
            days,
            HrSupport.req(reason, 200, "Reason"),
            TenantContext.userId().orElse(null))
        .update();
    audit.record(
        "hr.leave_adjusted", "staff", staffId.toString(), null, Map.of("days", days.toString()));
    return balances(staffId, null);
  }

  private record Type(boolean paid, boolean active, BigDecimal annual) {}

  private Type requireType(UUID typeId) {
    return jdbc.sql("select paid, active, annual_days from leave_type where id = ?")
        .param(typeId)
        .query((rs, i) -> new Type(rs.getBoolean(1), rs.getBoolean(2), rs.getBigDecimal(3)))
        .optional()
        .orElseThrow(() -> ApiException.badRequest("invalid_type", "Choose a type of leave."));
  }

  /**
   * Applies for leave for a person. Paid leave can't exceed what is left after pending requests.
   */
  UUID apply(UUID staffId, LeaveInput in) {
    support.require("staff_leave");
    if (in.from() == null || in.typeId() == null) {
      throw ApiException.badRequest("missing_field", "Choose the type of leave and the dates.");
    }
    LocalDate to = in.to() == null ? in.from() : in.to();
    boolean half = Boolean.TRUE.equals(in.halfDay());
    LocalDate today = HrSupport.today();
    if (to.isBefore(in.from()) || (half && !to.equals(in.from()))) {
      throw ApiException.badRequest(
          "invalid_dates", half ? "A half day is a single date." : "Check the dates.");
    }
    if (in.from().isBefore(today.minusDays(PAST_DAYS))
        || to.isAfter(today.plusDays(366))
        || in.from().plusDays(LONGEST_DAYS).isBefore(to)) {
      throw ApiException.badRequest("invalid_dates", "Check the dates.");
    }
    String reason = HrSupport.req(in.reason(), 300, "Reason");
    HrSupport.Settings s = support.settings();
    int year = HrRules.leaveYear(in.from(), s.leaveYearStart());
    if (HrRules.leaveYear(to, s.leaveYearStart()) != year) {
      throw ApiException.badRequest(
          "two_years", "This crosses into the next leave year. Apply for each part separately.");
    }
    return tx.execute(t -> {
      // One application at a time per person, so two requests can't both use the same balance.
      jdbc.sql("select id from staff where id = ? for update")
          .param(staffId)
          .query(UUID.class)
          .list();
      HrSupport.Person p = support.person(staffId);
      if (!"ACTIVE".equals(p.status()) || !p.employedOn(in.from())) {
        throw ApiException.badRequest(
            "not_employed", "This person is not employed on these dates.");
      }
      Type type = requireType(in.typeId());
      if (!type.active()) {
        throw ApiException.badRequest("invalid_type", "This type of leave is no longer offered.");
      }
      List<LocalDate> working =
          HrRules.workingDays(in.from(), to, s.weeklyOffs(), support.holidays(in.from(), to));
      if (working.isEmpty()) {
        throw ApiException.badRequest(
            "no_working_days", "These dates are all holidays or weekly offs.");
      }
      BigDecimal days = half ? new BigDecimal("0.5") : BigDecimal.valueOf(working.size());
      long overlap =
          jdbc.sql(
                  "select count(*) from staff_leave where staff_id = ? and status in ('PENDING', 'APPROVED') and from_date <= ? and to_date >= ?")
              .params(staffId, to, in.from())
              .query(Long.class)
              .single();
      if (overlap > 0) {
        throw ApiException.conflict("overlap", "There is already leave on these dates.");
      }
      if (type.paid()) {
        Balance b =
            balances(staffId, year).stream()
                .filter(x -> x.typeId().equals(in.typeId()))
                .findFirst()
                .orElseThrow();
        BigDecimal left = b.available().subtract(b.pending());
        if (days.compareTo(left) > 0) {
          throw ApiException.conflict(
              "no_balance",
              "Only "
                  + left.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                  + " day(s) of this leave are left.");
        }
      }
      UUID id =
          jdbc.sql(
                  "insert into staff_leave (organization_id, staff_id, leave_type_id, leave_year, from_date, to_date, half_day, days, reason, applied_by)"
                      + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  staffId,
                  in.typeId(),
                  year,
                  in.from(),
                  to,
                  half,
                  days,
                  reason,
                  TenantContext.userId().orElse(null))
              .query(UUID.class)
              .single();
      audit.record(
          "hr.leave_applied", "staff_leave", id.toString(), null, Map.of("days", days.toString()));
      return id;
    });
  }

  public List<Application> applyFor(UUID staffId, LeaveInput in) {
    apply(staffId, in);
    return list(null, staffId);
  }

  public List<Application> list(String status, UUID staffId) {
    support.require("staff_leave");
    String st =
        status == null || status.isBlank() ? null : status.toUpperCase(java.util.Locale.ROOT);
    return jdbc.sql(
            "select l.*, s.name staff_name, t.name type_name, t.paid, u.display_name decider from staff_leave l"
                + " join staff s on s.id = l.staff_id join leave_type t on t.id = l.leave_type_id left join app_user u on u.id = l.decided_by"
                + " where (?::text is null or l.status = ?) and (?::uuid is null or l.staff_id = ?)"
                + " order by l.from_date desc, s.name limit 300")
        .params(st, st, staffId, staffId)
        .query((rs, i) ->
            new Application(
                rs.getObject("id", UUID.class),
                rs.getObject("staff_id", UUID.class),
                rs.getString("staff_name"),
                rs.getString("type_name"),
                rs.getBoolean("paid"),
                rs.getObject("from_date", LocalDate.class),
                rs.getObject("to_date", LocalDate.class),
                rs.getBoolean("half_day"),
                rs.getBigDecimal("days"),
                rs.getString("reason"),
                rs.getString("status"),
                rs.getString("decider"),
                rs.getString("decision_note")))
        .list();
  }

  private Row lock(UUID id) {
    return jdbc.sql(
            "select staff_id, leave_type_id, leave_year, from_date, to_date, half_day, days, status from staff_leave where id = ? for update")
        .param(id)
        .query((rs, i) ->
            new Row(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getInt(3),
                rs.getObject(4, LocalDate.class),
                rs.getObject(5, LocalDate.class),
                rs.getBoolean(6),
                rs.getBigDecimal(7),
                rs.getString(8)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Leave application"));
  }

  public List<Application> decide(UUID id, String decision, String note) {
    support.require("staff_leave");
    String d = HrSupport.oneOf(decision, java.util.Set.of("APPROVED", "REJECTED"), "decision");
    String n = HrSupport.opt(note, 200, "Note");
    UUID staffId =
        tx.execute(t -> {
          Row r = lock(id);
          if (!"PENDING".equals(r.status())) {
            throw ApiException.conflict("already_decided", "This leave was already decided.");
          }
          jdbc.sql("select id from staff where id = ? for update")
              .param(r.staffId())
              .query(UUID.class)
              .list();
          HrSupport.Person p = support.person(r.staffId());
          if (p.userId() != null && p.userId().equals(TenantContext.userId().orElse(null))) {
            throw ApiException.conflict("own_leave", "Someone else must decide your own leave.");
          }
          if ("APPROVED".equals(d)) {
            Type type = requireType(r.typeId());
            if (type.paid()) {
              Balance b =
                  balances(r.staffId(), r.year()).stream()
                      .filter(x -> x.typeId().equals(r.typeId()))
                      .findFirst()
                      .orElseThrow();
              if (r.days().compareTo(b.available()) > 0) {
                throw ApiException.conflict(
                    "no_balance", "There is no longer enough balance for this leave.");
              }
            }
          }
          jdbc.sql(
                  "update staff_leave set status = ?, decided_by = ?, decided_at = now(), decision_note = ? where id = ?")
              .params(d, TenantContext.userId().orElse(null), n, id)
              .update();
          if ("APPROVED".equals(d)) {
            applyToCalendar(p, r, true);
          }
          audit.record(
              "hr.leave_" + d.toLowerCase(java.util.Locale.ROOT),
              "staff_leave",
              id.toString(),
              null,
              null);
          return r.staffId();
        });
    return list(null, staffId);
  }

  /**
   * Withdraws an application. The person may withdraw their own while it is pending, or approved
   * leave that has not started; HR may withdraw any.
   */
  void cancel(UUID id, UUID onlyForStaff) {
    support.require("staff_leave");
    tx.executeWithoutResult(t -> {
      Row r = lock(id);
      if (onlyForStaff != null && !onlyForStaff.equals(r.staffId())) {
        throw ApiException.notFound("Leave application");
      }
      if (!"PENDING".equals(r.status()) && !"APPROVED".equals(r.status())) {
        throw ApiException.conflict("closed", "This leave is already closed.");
      }
      boolean approved = "APPROVED".equals(r.status());
      if (onlyForStaff != null && approved && !r.from().isAfter(HrSupport.today())) {
        throw ApiException.conflict(
            "started", "This leave has started. Ask the HR office to change it.");
      }
      jdbc.sql("update staff_leave set status = 'CANCELLED' where id = ?").param(id).update();
      if (approved) {
        applyToCalendar(support.person(r.staffId()), r, false);
      }
      audit.record("hr.leave_cancelled", "staff_leave", id.toString(), null, null);
    });
  }

  public List<Application> withdraw(UUID id) {
    UUID staffId =
        jdbc.sql("select staff_id from staff_leave where id = ?")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Leave application"));
    cancel(id, null);
    return list(null, staffId);
  }

  /** Writes approved leave into attendance and the timetable, or takes it out again. */
  private void applyToCalendar(HrSupport.Person p, Row r, boolean on) {
    HrSupport.Settings s = support.settings();
    List<LocalDate> days =
        new ArrayList<>(
            HrRules.workingDays(
                r.from(), r.to(), s.weeklyOffs(), support.holidays(r.from(), r.to())));
    for (LocalDate d : days) {
      if (on) {
        jdbc.sql(
                "insert into staff_attendance (organization_id, staff_id, date, status, source, marked_by) values (?, ?, ?, ?, 'LEAVE', ?)"
                    + " on conflict (staff_id, date) do update set status = excluded.status, source = 'LEAVE', late = false, marked_by = excluded.marked_by")
            .params(
                TenantContext.requireOrganizationId(),
                p.id(),
                d,
                r.half() ? "H" : "LV",
                TenantContext.userId().orElse(null))
            .update();
      } else {
        // A day the person also checked in on keeps that record as a normal working day.
        jdbc.sql(
                "update staff_attendance set status = 'P', source = 'SELF' where staff_id = ? and date = ? and source = 'LEAVE' and check_in is not null")
            .params(p.id(), d)
            .update();
        jdbc.sql(
                "delete from staff_attendance where staff_id = ? and date = ? and source = 'LEAVE'")
            .params(p.id(), d)
            .update();
      }
    }
    if (p.userId() != null && !r.half() && support.has("leave_substitutions")) {
      timetable.leaveAway(
          p.userId(), days.stream().filter(d -> !d.isBefore(HrSupport.today())).toList(), on);
    }
  }
}
