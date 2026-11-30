package com.shikshablox.modules.transport;

import static com.shikshablox.modules.transport.TransportSupport.oneOf;
import static com.shikshablox.modules.transport.TransportSupport.req;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Which child sits on which route, within the seats available, and the route fees. */
@Service
public class SeatService {

  private static final Set<String> DIRECTIONS = Set.of("BOTH", "PICKUP", "DROP");

  public record Seat(
      UUID id,
      UUID studentId,
      String studentName,
      String admissionNo,
      String classLabel,
      UUID routeId,
      String route,
      UUID stopId,
      String stop,
      String direction,
      LocalDate startsOn,
      LocalDate endsOn) {}

  public record Pupil(UUID id, String name, String admissionNo, String classLabel, String route) {}

  public record SeatInput(
      UUID studentId, UUID routeId, UUID stopId, String direction, LocalDate startsOn) {}

  public record BillLine(
      UUID studentId,
      String studentName,
      String classLabel,
      String route,
      String stop,
      String direction,
      long amountPaise,
      boolean raised) {}

  public record Billing(String period, List<BillLine> lines, long pendingPaise, int pending) {}

  public record Raised(int charges, long amountPaise, List<String> failed, Billing billing) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final TransportSupport support;
  private final FeeService fees;

  SeatService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      TransportSupport support,
      FeeService fees) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.fees = fees;
  }

  /** A student's class this year, joined as {@code c}. */
  static final String CLASS =
      " left join sis_settings y on y.organization_id = st.organization_id"
          + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
          + " left join class_section c on c.id = e.class_section_id";

  private static final String SEATS =
      "select a.*, st.name student_name, st.admission_no, c.grade || ' ' || c.section class_label, r.code route_code, s.name stop_name"
          + " from transport_allocation a join student st on st.id = a.student_id join transport_route r on r.id = a.route_id"
          + " join transport_stop s on s.id = a.stop_id"
          + CLASS;

  public List<Seat> seats(UUID routeId) {
    support.require("seat_allocation");
    String sql = SEATS + " where (a.ends_on is null or a.ends_on >= ?)";
    List<Object> params = new ArrayList<>();
    params.add(TransportSupport.today());
    if (routeId != null) {
      sql += " and a.route_id = ?";
      params.add(routeId);
    }
    return jdbc.sql(sql + " order by r.code, s.position, st.name")
        .params(params)
        .query((rs, i) ->
            new Seat(
                rs.getObject("id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getString("student_name"),
                rs.getString("admission_no"),
                rs.getString("class_label"),
                rs.getObject("route_id", UUID.class),
                rs.getString("route_code"),
                rs.getObject("stop_id", UUID.class),
                rs.getString("stop_name"),
                rs.getString("direction"),
                rs.getObject("starts_on", LocalDate.class),
                rs.getObject("ends_on", LocalDate.class)))
        .list();
  }

  public List<Pupil> search(String q) {
    support.require("seat_allocation");
    String term = q == null ? "" : q.trim();
    if (term.length() < 2) {
      return List.of();
    }
    String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    return jdbc.sql(
            "select st.id, st.name, st.admission_no, c.grade || ' ' || c.section, r.code from student st"
                + CLASS
                + " left join transport_allocation a on a.student_id = st.id and a.ends_on is null"
                + " left join transport_route r on r.id = a.route_id"
                + " where st.status = 'ENROLLED' and (st.name ilike ? or st.admission_no ilike ?) order by st.name limit 20")
        .params(like, like)
        .query((rs, i) ->
            new Pupil(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5)))
        .list();
  }

  /** Gives a child a seat, ending any seat they already have. */
  public List<Seat> assign(SeatInput in) {
    support.require("seat_allocation");
    String direction =
        in.direction() == null ? "BOTH" : oneOf(in.direction(), DIRECTIONS, "direction");
    LocalDate today = TransportSupport.today();
    LocalDate from = in.startsOn() == null ? today : in.startsOn();
    if (from.isBefore(today.minusDays(60)) || from.isAfter(today.plusDays(180))) {
      throw ApiException.badRequest("invalid_date", "Choose a start date near today.");
    }
    tx.executeWithoutResult(t -> {
      record Route(boolean active, Integer capacity) {}
      // The route is locked so that two people cannot take the last seat at once.
      jdbc.sql("select id from transport_route where id = ? for update")
          .param(in.routeId())
          .query(UUID.class)
          .optional()
          .orElseThrow(() -> ApiException.notFound("Route"));
      Route route =
          jdbc.sql(
                  "select r.active, v.capacity from transport_route r left join transport_vehicle v on v.id = r.vehicle_id where r.id = ?")
              .param(in.routeId())
              .query((rs, i) -> new Route(rs.getBoolean(1), (Integer) rs.getObject(2)))
              .single();
      if (!route.active()) {
        throw ApiException.conflict("route_off", "This route is switched off.");
      }
      if (jdbc.sql("select count(*) from transport_stop where id = ? and route_id = ?")
              .params(in.stopId(), in.routeId())
              .query(Long.class)
              .single()
          == 0) {
        throw ApiException.badRequest("invalid_value", "Choose a stop on this route.");
      }
      if (jdbc.sql("select count(*) from student where id = ? and status = 'ENROLLED'")
              .param(in.studentId())
              .query(Long.class)
              .single()
          == 0) {
        throw ApiException.notFound("Student");
      }
      if (route.capacity() != null) {
        List<String> others =
            new ArrayList<>(
                jdbc.sql(
                        "select direction from transport_allocation where route_id = ? and student_id <> ? and (ends_on is null or ends_on >= ?)")
                    .params(in.routeId(), in.studentId(), from)
                    .query(String.class)
                    .list());
        others.add(direction);
        Map<String, Integer> taken = TransportRules.seatsTaken(others);
        boolean full =
            (!direction.equals("DROP") && taken.get("PICKUP") > route.capacity())
                || (!direction.equals("PICKUP") && taken.get("DROP") > route.capacity());
        if (full) {
          throw ApiException.conflict(
              "route_full", "All " + route.capacity() + " seats on this route are taken.");
        }
      }
      // A seat that has not started yet is replaced; one in use ends the day before.
      jdbc.sql(
              "delete from transport_allocation where student_id = ? and ends_on is null and starts_on >= ?")
          .params(in.studentId(), from)
          .update();
      jdbc.sql(
              "update transport_allocation set ends_on = ? where student_id = ? and ends_on is null")
          .params(from.minusDays(1), in.studentId())
          .update();
      jdbc.sql(
              "insert into transport_allocation (organization_id, student_id, route_id, stop_id, direction, starts_on, created_by) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              in.studentId(),
              in.routeId(),
              in.stopId(),
              direction,
              from,
              TenantContext.userId().orElse(null))
          .update();
      audit.record(
          "transport.seat_given",
          "student",
          in.studentId().toString(),
          null,
          Map.of("from", from.toString()));
    });
    return seats(in.routeId());
  }

  /** Ends a seat on a date; a seat that never started is removed. */
  public List<Seat> end(UUID allocationId, LocalDate on) {
    support.require("seat_allocation");
    LocalDate last = on == null ? TransportSupport.today() : on;
    UUID route =
        tx.execute(t -> {
          record Row(UUID route, UUID student, LocalDate starts) {}
          Row r =
              jdbc.sql(
                      "select route_id, student_id, starts_on from transport_allocation where id = ? for update")
                  .param(allocationId)
                  .query((rs, i) ->
                      new Row(
                          rs.getObject(1, UUID.class),
                          rs.getObject(2, UUID.class),
                          rs.getObject(3, LocalDate.class)))
                  .optional()
                  .orElseThrow(() -> ApiException.notFound("Seat"));
          if (last.isBefore(r.starts())) {
            jdbc.sql("delete from transport_allocation where id = ?").param(allocationId).update();
          } else {
            jdbc.sql("update transport_allocation set ends_on = ? where id = ?")
                .params(last, allocationId)
                .update();
          }
          audit.record(
              "transport.seat_ended",
              "student",
              r.student().toString(),
              null,
              Map.of("on", last.toString()));
          return r.route();
        });
    return seats(route);
  }

  // ------------------------------------------------------------------ route fees

  /** What each child with a seat would be charged for a period, and what has been raised. */
  public Billing billing(String period, UUID routeId) {
    support.require("route_billing");
    String label = req(period, 40, "Period");
    int oneWay = support.settings().oneWayPercent();
    List<BillLine> lines =
        jdbc.sql(
                "select a.student_id, st.name, c.grade || ' ' || c.section, r.code, s.name, a.direction, s.fee_paise,"
                    + " (select x.amount_paise from transport_charge x where x.student_id = a.student_id and x.period = ?)"
                    + " from transport_allocation a join student st on st.id = a.student_id join transport_route r on r.id = a.route_id"
                    + " join transport_stop s on s.id = a.stop_id"
                    + CLASS
                    + " where st.status = 'ENROLLED' and a.starts_on <= ? and (a.ends_on is null or a.ends_on >= ?) and (?::uuid is null or a.route_id = ?::uuid) order by r.code, st.name")
            .params(label, TransportSupport.today(), TransportSupport.today(), routeId, routeId)
            .query((rs, i) -> {
              Long raised = (Long) rs.getObject(8);
              return new BillLine(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  rs.getString(5),
                  rs.getString(6),
                  raised != null
                      ? raised
                      : TransportRules.fee(rs.getLong(7), rs.getString(6), oneWay),
                  raised != null);
            })
            .list();
    return new Billing(
        label,
        lines,
        lines.stream().filter(l -> !l.raised()).mapToLong(BillLine::amountPaise).sum(),
        (int) lines.stream().filter(l -> !l.raised() && l.amountPaise() > 0).count());
  }

  /** Raises the charges in Fees. A child is charged once for a period, however often this runs. */
  public Raised raise(String period, UUID headId, LocalDate dueDate, UUID routeId) {
    Billing preview = billing(period, routeId);
    if (!support.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    if (headId == null) {
      throw ApiException.badRequest("missing_field", "Choose the fee head.");
    }
    LocalDate today = TransportSupport.today();
    if (dueDate == null
        || dueDate.isBefore(today.minusDays(30))
        || dueDate.isAfter(today.plusYears(1))) {
      throw ApiException.badRequest("invalid_date", "Choose the due date.");
    }
    int charges = 0;
    long total = 0;
    List<String> failed = new ArrayList<>();
    for (BillLine l : preview.lines()) {
      if (l.raised() || l.amountPaise() <= 0) {
        continue;
      }
      try {
        Boolean done =
            tx.execute(t -> {
              int n =
                  jdbc.sql(
                          "insert into transport_charge (organization_id, student_id, period, amount_paise, created_by) values (?, ?, ?, ?, ?) on conflict do nothing")
                      .params(
                          TenantContext.requireOrganizationId(),
                          l.studentId(),
                          preview.period(),
                          l.amountPaise(),
                          TenantContext.userId().orElse(null))
                      .update();
              if (n == 0) {
                return false;
              }
              fees.addCharge(
                  l.studentId(),
                  new FeeService.AdhocInput(
                      null, headId, "Transport: " + preview.period(), l.amountPaise(), dueDate));
              return true;
            });
        if (Boolean.TRUE.equals(done)) {
          charges++;
          total += l.amountPaise();
        }
      } catch (ApiException e) {
        failed.add(l.studentName() + ": " + e.getMessage());
      }
    }
    audit.record(
        "transport.fees_raised",
        "transport_charge",
        preview.period(),
        null,
        Map.of("charges", charges, "amountPaise", total));
    return new Raised(charges, total, failed, billing(preview.period(), routeId));
  }

  /** The fee heads to choose from when raising route fees. */
  public List<FeeService.Head> feeHeads() {
    support.require("route_billing");
    return support.hasModule("FEES")
        ? fees.overview().heads().stream().filter(FeeService.Head::active).toList()
        : List.of();
  }
}
