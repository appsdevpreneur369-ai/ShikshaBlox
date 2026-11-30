package com.shikshablox.modules.transport;

import static com.shikshablox.modules.transport.TransportSupport.oneOf;
import static com.shikshablox.modules.transport.TransportSupport.opt;

import com.shikshablox.modules.comms.BroadcastService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Trips run from the attendant's phone. A trip cannot end until every child on it is accounted for:
 * boarded and got off, or not travelling, and the vehicle has been checked empty.
 */
@Service
public class TripService {

  private static final Logger log = LoggerFactory.getLogger(TripService.class);
  private static final Set<String> LEGS = Set.of("PICKUP", "DROP");
  private static final Set<String> ACTIONS = Set.of("BOARD", "ALIGHT", "ABSENT", "UNDO");
  static final String TEMPLATE = "transport_update";
  static final String DEFAULT_BODY = "Dear {{name}}, {{title}}. {{details}} {{link}}";
  private static final DateTimeFormatter CLOCK =
      DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

  public record TripState(
      UUID id, String direction, String status, Instant startedAt, Integer delayMinutes) {}

  public record MyRoute(
      UUID id,
      String code,
      String name,
      String vehicle,
      int pickupRiders,
      int dropRiders,
      List<String> problems,
      List<TripState> today) {}

  public record Rider(
      UUID studentId,
      String name,
      String classLabel,
      String stop,
      boolean extra,
      String state,
      Instant boardedAt,
      Instant alightedAt,
      String guardian,
      String guardianPhone,
      String medicalAlerts) {}

  public record Trip(
      UUID id,
      UUID routeId,
      String route,
      LocalDate date,
      String direction,
      String vehicle,
      String status,
      Instant startedAt,
      Instant endedAt,
      Integer delayMinutes,
      List<Rider> riders,
      List<String> rejected) {}

  public record Mark(UUID studentId, String action, Instant at) {}

  public record Found(UUID id, String name, String classLabel) {}

  public record Summary(
      UUID id,
      String route,
      LocalDate date,
      String direction,
      String status,
      Instant startedAt,
      Instant endedAt,
      int riders,
      int travelled,
      int absent,
      int open,
      int extras,
      Integer delayMinutes,
      String overrideReason) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final TransportSupport support;
  private final BroadcastService broadcasts;

  TripService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      TransportSupport support,
      @Lazy BroadcastService broadcasts) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.broadcasts = broadcasts;
  }

  private UUID me() {
    return TenantContext.userId().orElseThrow(ApiException::forbidden);
  }

  /** The routes a person may run: their own as driver or attendant, or all for the manager. */
  private static final String MINE =
      " (exists (select 1 from transport_crew c where c.id in (r.driver_id, r.attendant_id) and c.user_id = ? and c.active))";

  private void checkRoute(UUID routeId, boolean manager) {
    long ok =
        manager
            ? jdbc.sql("select count(*) from transport_route where id = ?")
                .param(routeId)
                .query(Long.class)
                .single()
            : jdbc.sql("select count(*) from transport_route r where r.id = ? and" + MINE)
                .params(routeId, me())
                .query(Long.class)
                .single();
    if (ok == 0) {
      throw ApiException.notFound("Route");
    }
  }

  /** Lapsed documents that stop a route from running. */
  private List<String> blocking(UUID routeId) {
    LocalDate today = TransportSupport.today();
    return jdbc.sql(
            "select v.id is null no_vehicle, v.fitness_until, v.permit_until, v.insurance_until, d.id is null no_driver, d.licence_until"
                + " from transport_route r left join transport_vehicle v on v.id = r.vehicle_id left join transport_crew d on d.id = r.driver_id where r.id = ?")
        .param(routeId)
        .query((rs, i) -> {
          List<String> out = new ArrayList<>();
          if (rs.getBoolean("no_vehicle")) {
            out.add("No vehicle is assigned");
          }
          if (rs.getBoolean("no_driver")) {
            out.add("No driver is assigned");
          }
          lapsed(rs, "fitness_until", "The fitness certificate has expired", today, out);
          lapsed(rs, "permit_until", "The permit has expired", today, out);
          lapsed(rs, "insurance_until", "The insurance has expired", today, out);
          lapsed(rs, "licence_until", "The driver's licence has expired", today, out);
          return out;
        })
        .single();
  }

  private static void lapsed(
      ResultSet rs, String column, String message, LocalDate today, List<String> out)
      throws SQLException {
    LocalDate until = rs.getObject(column, LocalDate.class);
    if (until != null && until.isBefore(today)) {
      out.add(message);
    }
  }

  public List<MyRoute> myRoutes(boolean manager) {
    support.require("boarding");
    LocalDate today = TransportSupport.today();
    String sql =
        "select r.id, r.code, r.name, v.registration,"
            + " (select count(*) from transport_allocation a where a.route_id = r.id and a.direction <> 'DROP' and a.starts_on <= ? and (a.ends_on is null or a.ends_on >= ?)) pickups,"
            + " (select count(*) from transport_allocation a where a.route_id = r.id and a.direction <> 'PICKUP' and a.starts_on <= ? and (a.ends_on is null or a.ends_on >= ?)) drops"
            + " from transport_route r left join transport_vehicle v on v.id = r.vehicle_id where r.active";
    List<Object> params = new ArrayList<>(List.of(today, today, today, today));
    if (!manager) {
      sql += " and" + MINE;
      params.add(me());
    }
    record Head(UUID id, String code, String name, String vehicle, int pickups, int drops) {}
    return jdbc
        .sql(sql + " order by r.code")
        .params(params)
        .query((rs, i) ->
            new Head(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getInt(5),
                rs.getInt(6)))
        .list()
        .stream()
        .map(h ->
            new MyRoute(
                h.id(),
                h.code(),
                h.name(),
                h.vehicle(),
                h.pickups(),
                h.drops(),
                blocking(h.id()),
                jdbc.sql(
                        "select id, direction, status, started_at, delay_minutes from transport_trip where route_id = ? and date = ? order by started_at")
                    .params(h.id(), today)
                    .query((rs, i) ->
                        new TripState(
                            rs.getObject(1, UUID.class),
                            rs.getString(2),
                            rs.getString(3),
                            rs.getTimestamp(4).toInstant(),
                            (Integer) rs.getObject(5)))
                    .list()))
        .toList();
  }

  public Trip start(UUID routeId, String direction, String overrideReason, boolean manager) {
    support.require("boarding");
    String leg = oneOf(direction, LEGS, "trip");
    checkRoute(routeId, manager);
    LocalDate today = TransportSupport.today();
    String reason = opt(overrideReason, 200, "Reason");
    List<String> problems = blocking(routeId);
    boolean hardStop = problems.stream().anyMatch(p -> p.startsWith("No "));
    if (hardStop || !problems.isEmpty() && (!manager || reason == null)) {
      throw ApiException.conflict(
          "not_roadworthy",
          String.join(". ", problems)
              + (hardStop ? "." : ". The transport manager can allow the trip with a reason."));
    }
    UUID id =
        tx.execute(t -> {
          UUID trip;
          try {
            trip =
                jdbc.sql(
                        "insert into transport_trip (organization_id, route_id, date, direction, vehicle, started_by, override_reason)"
                            + " select ?, r.id, ?, ?, v.registration, ?, ? from transport_route r left join transport_vehicle v on v.id = r.vehicle_id"
                            + " where r.id = ? and r.active returning id")
                    .params(
                        TenantContext.requireOrganizationId(),
                        today,
                        leg,
                        me(),
                        problems.isEmpty() ? null : reason,
                        routeId)
                    .query(UUID.class)
                    .optional()
                    .orElseThrow(
                        () -> ApiException.conflict("route_off", "This route is switched off."));
          } catch (DuplicateKeyException e) {
            throw ApiException.conflict(
                "already_started", "That trip has already been started today.");
          }
          int riders =
              jdbc.sql(
                      "insert into transport_rider (organization_id, trip_id, student_id, stop_name, position)"
                          + " select a.organization_id, ?, a.student_id, s.name, s.position from transport_allocation a"
                          + " join transport_stop s on s.id = a.stop_id join student st on st.id = a.student_id"
                          + " where a.route_id = ? and st.status = 'ENROLLED' and a.starts_on <= ? and (a.ends_on is null or a.ends_on >= ?)"
                          + " and a.direction in ('BOTH', ?)")
                  .params(trip, routeId, today, today, leg)
                  .update();
          audit.record(
              "transport.trip_started",
              "transport_trip",
              trip.toString(),
              null,
              problems.isEmpty()
                  ? Map.of("riders", riders)
                  : Map.of("riders", riders, "override", problems));
          return trip;
        });
    return view(id, List.of());
  }

  private record Head(UUID id, UUID route, String direction, String status, Instant started) {}

  /** Locks the trip and checks that the caller may work on it. */
  private Head head(UUID tripId, boolean manager) {
    Head h =
        jdbc.sql(
                "select id, route_id, direction, status, started_at from transport_trip where id = ? for update")
            .param(tripId)
            .query((rs, i) ->
                new Head(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getTimestamp(5).toInstant()))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Trip"));
    checkRoute(h.route(), manager);
    return h;
  }

  private static void requireRunning(Head h) {
    if (!h.status().equals("RUNNING")) {
      throw ApiException.conflict("ended", "This trip has ended.");
    }
  }

  public Trip get(UUID tripId, boolean manager) {
    support.require("boarding");
    head(tripId, manager);
    return view(tripId, List.of());
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }

  private Trip view(UUID tripId, List<String> rejected) {
    List<Rider> riders =
        jdbc.sql(
                "select x.*, st.name, st.medical_alerts, c.grade || ' ' || c.section class_label, g.name guardian, g.phone"
                    + " from transport_rider x join student st on st.id = x.student_id"
                    + SeatService.CLASS
                    + " left join lateral (select g.name, g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id"
                    + " where sg.student_id = st.id and g.phone is not null order by sg.is_primary desc, g.name limit 1) g on true"
                    + " where x.trip_id = ? order by x.position, st.name")
            .param(tripId)
            .query((rs, i) ->
                new Rider(
                    rs.getObject("student_id", UUID.class),
                    rs.getString("name"),
                    rs.getString("class_label"),
                    rs.getString("stop_name"),
                    rs.getBoolean("extra"),
                    rs.getString("state"),
                    instant(rs, "boarded_at"),
                    instant(rs, "alighted_at"),
                    rs.getString("guardian"),
                    rs.getString("phone"),
                    rs.getString("medical_alerts")))
            .list();
    return jdbc.sql(
            "select t.*, r.code || ' · ' || r.name route from transport_trip t join transport_route r on r.id = t.route_id where t.id = ?")
        .param(tripId)
        .query((rs, i) ->
            new Trip(
                tripId,
                rs.getObject("route_id", UUID.class),
                rs.getString("route"),
                rs.getObject("date", LocalDate.class),
                rs.getString("direction"),
                rs.getString("vehicle"),
                rs.getString("status"),
                instant(rs, "started_at"),
                instant(rs, "ended_at"),
                (Integer) rs.getObject("delay_minutes"),
                riders,
                rejected))
        .single();
  }

  /**
   * Applies marks in the order sent. A mark that makes no sense is reported back and the rest are
   * still saved, so that one problem does not lose a phone's queued work.
   */
  public Trip mark(UUID tripId, List<Mark> marks, boolean manager) {
    support.require("boarding");
    if (marks == null || marks.isEmpty() || marks.size() > 500) {
      throw ApiException.badRequest("missing_field", "Nothing to save.");
    }
    List<String> rejected = new ArrayList<>();
    record Told(UUID student, String state, Instant at, String direction) {}
    List<Told> tell = new ArrayList<>();
    tx.executeWithoutResult(t -> {
      Head h = head(tripId, manager);
      requireRunning(h);
      Instant now = Instant.now();
      for (Mark m : marks) {
        String action = oneOf(m.action(), ACTIONS, "mark");
        record State(String state, String name) {}
        State s =
            jdbc.sql(
                    "select x.state, st.name from transport_rider x join student st on st.id = x.student_id where x.trip_id = ? and x.student_id = ?")
                .params(tripId, m.studentId())
                .query((rs, i) -> new State(rs.getString(1), rs.getString(2)))
                .optional()
                .orElse(null);
        if (s == null) {
          rejected.add("A child who is not on this trip was left out.");
          continue;
        }
        String to = TransportRules.next(s.state(), action);
        if (to == null) {
          rejected.add(
              s.name()
                  + ": could not mark "
                  + action.toLowerCase(Locale.ROOT)
                  + " after "
                  + s.state().toLowerCase(Locale.ROOT)
                  + ".");
          continue;
        }
        if (to.equals(s.state())) {
          continue;
        }
        Instant at = TransportRules.markTime(m.at(), h.started(), now);
        Timestamp stamp = Timestamp.from(at);
        jdbc.sql(
                "update transport_rider set state = ?,"
                    + " boarded_at = case when ? = 'BOARDED' then coalesce(boarded_at, ?::timestamptz) when ? = 'ALIGHTED' then boarded_at end,"
                    + " alighted_at = case when ? = 'ALIGHTED' then ?::timestamptz end, marked_by = ? where trip_id = ? and student_id = ?")
            .params(to, to, stamp, to, to, stamp, me(), tripId, m.studentId())
            .update();
        if (!action.equals("UNDO")) {
          tell.add(new Told(m.studentId(), to, at, h.direction()));
        }
      }
    });
    for (Told x : tell) {
      tellParents(tripId, x.student(), x.state(), x.at(), x.direction());
    }
    return view(tripId, rejected);
  }

  /**
   * Tells parents what matters to them: boarding or not boarding in the morning, and getting off on
   * the way home. Old marks sent late are not announced.
   */
  private void tellParents(
      UUID tripId, UUID studentId, String state, Instant at, String direction) {
    boolean worth =
        direction.equals("PICKUP")
            ? state.equals("BOARDED") || state.equals("ABSENT")
            : state.equals("ALIGHTED");
    if (!worth
        || Duration.between(at, Instant.now()).toMinutes() > 60
        || !support.settings().boardingAlerts()
        || !support.has("boarding_alerts")
        || !support.hasModule("COMMS")) {
      return;
    }
    try {
      tx.executeWithoutResult(t -> {
        record Info(String name, String stop, String route, String told) {}
        Info info =
            jdbc.sql(
                    "select st.name, x.stop_name, r.code, x.alerted_state from transport_rider x join student st on st.id = x.student_id"
                        + " join transport_trip tr on tr.id = x.trip_id join transport_route r on r.id = tr.route_id where x.trip_id = ? and x.student_id = ? for update of x")
                .params(tripId, studentId)
                .query((rs, i) ->
                    new Info(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
                .single();
        if (state.equals(info.told())) {
          return;
        }
        String time = at.atZone(TransportSupport.IST).format(CLOCK);
        String title =
            switch (state) {
              case "BOARDED" -> info.name() + " boarded bus route " + info.route() + " at " + time;
              case "ABSENT" ->
                  info.name() + " did not board bus route " + info.route() + " this morning";
              default ->
                  info.name()
                      + " got off the bus at "
                      + (info.stop() == null ? "the stop" : info.stop())
                      + " at "
                      + time;
            };
        broadcasts.alert(
            title,
            state.equals("ABSENT")
                ? "If your child was expected on the bus, please contact the school now."
                : "Sent by the school transport team.",
            TEMPLATE,
            DEFAULT_BODY,
            phones(studentId));
        jdbc.sql(
                "update transport_rider set alerted_state = ? where trip_id = ? and student_id = ?")
            .params(state, tripId, studentId)
            .update();
      });
    } catch (RuntimeException e) {
      log.warn("Transport alert could not be queued: {}", e.getMessage());
    }
  }

  private List<String> phones(UUID studentId) {
    return jdbc.sql(
            "select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = ? and g.phone is not null")
        .param(studentId)
        .query(String.class)
        .list();
  }

  public List<Found> search(UUID tripId, String q, boolean manager) {
    support.require("boarding");
    requireRunning(head(tripId, manager));
    String term = q == null ? "" : q.trim();
    // Enough of a name to find one child, not to browse the school roll.
    if (term.length() < 3) {
      return List.of();
    }
    String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    return jdbc.sql(
            "select st.id, st.name, c.grade || ' ' || c.section from student st"
                + SeatService.CLASS
                + " where st.status = 'ENROLLED' and (st.name ilike ? or st.admission_no ilike ?)"
                + " and not exists (select 1 from transport_rider x where x.trip_id = ? and x.student_id = st.id) order by st.name limit 8")
        .params(like, like, tripId)
        .query((rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list();
  }

  /** Records a child who is on the vehicle but not on its list, and marks them as boarded. */
  public Trip addRider(UUID tripId, UUID studentId, boolean manager) {
    support.require("boarding");
    tx.executeWithoutResult(t -> {
      requireRunning(head(tripId, manager));
      int n =
          jdbc.sql(
                  "insert into transport_rider (organization_id, trip_id, student_id, extra, state, boarded_at, marked_by)"
                      + " select ?, ?, id, true, 'BOARDED', now(), ? from student where id = ? and status = 'ENROLLED' on conflict do nothing")
              .params(TenantContext.requireOrganizationId(), tripId, me(), studentId)
              .update();
      if (n == 0) {
        throw ApiException.conflict("already_listed", "That child is already on this trip.");
      }
      audit.record(
          "transport.unlisted_child",
          "transport_trip",
          tripId.toString(),
          null,
          Map.of("student", studentId.toString()));
    });
    return view(tripId, List.of());
  }

  /** Tells the families of children still expecting the bus that it is running late. */
  public Trip delay(UUID tripId, Integer minutes, boolean manager) {
    support.require("boarding");
    if (minutes == null || minutes < 5 || minutes > 240) {
      throw ApiException.badRequest("invalid_value", "A delay runs from 5 to 240 minutes.");
    }
    tx.executeWithoutResult(t -> {
      Head h = head(tripId, manager);
      requireRunning(h);
      int n =
          jdbc.sql(
                  "update transport_trip set delay_minutes = ?, delay_at = now() where id = ? and (delay_at is null or delay_at < now() - interval '10 minutes')")
              .params(minutes, tripId)
              .update();
      if (n == 0) {
        throw ApiException.conflict("just_sent", "A delay was reported in the last ten minutes.");
      }
      audit.record(
          "transport.delay", "transport_trip", tripId.toString(), null, Map.of("minutes", minutes));
      if (support.has("boarding_alerts") && support.hasModule("COMMS")) {
        String code =
            jdbc.sql(
                    "select r.code from transport_trip tr join transport_route r on r.id = tr.route_id where tr.id = ?")
                .param(tripId)
                .query(String.class)
                .single();
        // Morning: those not yet on board. Going home: everyone still on the way.
        String waiting =
            h.direction().equals("PICKUP") ? "('EXPECTED')" : "('EXPECTED', 'BOARDED')";
        List<String> phones =
            jdbc.sql(
                    "select g.phone from transport_rider x join student_guardian sg on sg.student_id = x.student_id join guardian g on g.id = sg.guardian_id"
                        + " where x.trip_id = ? and g.phone is not null and x.state in "
                        + waiting)
                .param(tripId)
                .query(String.class)
                .list();
        if (!phones.isEmpty()) {
          broadcasts.alert(
              "Bus route " + code + " is running about " + minutes + " minutes late",
              "Sent by the school transport team.",
              TEMPLATE,
              DEFAULT_BODY,
              phones);
        }
      }
    });
    return view(tripId, List.of());
  }

  public Trip end(UUID tripId, boolean checkedEmpty, boolean manager) {
    support.require("boarding");
    tx.executeWithoutResult(t -> {
      requireRunning(head(tripId, manager));
      List<String> onBoard = names(tripId, "BOARDED");
      if (!onBoard.isEmpty()) {
        throw ApiException.conflict(
            "still_on_board", "Still marked on board: " + String.join(", ", onBoard) + ".");
      }
      List<String> unknown = names(tripId, "EXPECTED");
      if (!unknown.isEmpty()) {
        throw ApiException.conflict(
            "not_accounted",
            "Mark each child as travelled or not travelling: " + String.join(", ", unknown) + ".");
      }
      if (!checkedEmpty) {
        throw ApiException.badRequest(
            "check_vehicle", "Walk through the vehicle and confirm that it is empty.");
      }
      jdbc.sql(
              "update transport_trip set status = 'ENDED', ended_at = now(), ended_by = ?, checked_empty = true where id = ?")
          .params(me(), tripId)
          .update();
      audit.record("transport.trip_ended", "transport_trip", tripId.toString(), null, null);
    });
    return view(tripId, List.of());
  }

  private List<String> names(UUID tripId, String state) {
    return jdbc.sql(
            "select st.name from transport_rider x join student st on st.id = x.student_id where x.trip_id = ? and x.state = ? order by st.name")
        .params(tripId, state)
        .query(String.class)
        .list();
  }

  /** The day's trips for the transport office. */
  public List<Summary> day(LocalDate date) {
    support.require("boarding");
    LocalDate d = date == null ? TransportSupport.today() : date;
    return jdbc.sql(
            "select t.*, r.code route, count(x.student_id) riders, count(*) filter (where x.state = 'ALIGHTED') travelled,"
                + " count(*) filter (where x.state = 'ABSENT') absent, count(*) filter (where x.state in ('EXPECTED', 'BOARDED')) open_count,"
                + " count(*) filter (where x.extra) extras from transport_trip t join transport_route r on r.id = t.route_id"
                + " left join transport_rider x on x.trip_id = t.id where t.date = ? group by t.id, r.code order by t.started_at")
        .param(d)
        .query((rs, i) ->
            new Summary(
                rs.getObject("id", UUID.class),
                rs.getString("route"),
                d,
                rs.getString("direction"),
                rs.getString("status"),
                instant(rs, "started_at"),
                instant(rs, "ended_at"),
                rs.getInt("riders"),
                rs.getInt("travelled"),
                rs.getInt("absent"),
                rs.getInt("open_count"),
                rs.getInt("extras"),
                (Integer) rs.getObject("delay_minutes"),
                rs.getString("override_reason")))
        .list();
  }

  /** Removes a trip started by mistake, before anyone was marked. */
  public void cancel(UUID tripId, boolean manager) {
    support.require("boarding");
    tx.executeWithoutResult(t -> {
      requireRunning(head(tripId, manager));
      long marked =
          jdbc.sql(
                  "select count(*) from transport_rider where trip_id = ? and (state <> 'EXPECTED' or extra)")
              .param(tripId)
              .query(Long.class)
              .single();
      if (marked > 0) {
        throw ApiException.conflict(
            "has_marks", "Children have been marked on this trip. End it instead.");
      }
      jdbc.sql("delete from transport_trip where id = ?").param(tripId).update();
      audit.record("transport.trip_cancelled", "transport_trip", tripId.toString(), null, null);
    });
  }

  // ------------------------------------------------------------------ what a family sees

  public record Today(
      String direction,
      String tripStatus,
      String state,
      Instant boardedAt,
      Instant alightedAt,
      Integer delayMinutes,
      String trackingUrl) {}

  public record FamilyView(
      String route,
      String stop,
      LocalTime pickupTime,
      LocalTime dropTime,
      String direction,
      String vehicle,
      String driver,
      String driverPhone,
      String attendant,
      String attendantPhone,
      List<Today> today) {}

  /** A child's seat and today's trips; null when the child has no seat. */
  public FamilyView forStudent(UUID studentId) {
    if (!support.has("routes")) {
      return null;
    }
    LocalDate today = TransportSupport.today();
    boolean tracking = support.has("tracking_link");
    List<Today> trips =
        jdbc.sql(
                "select t.direction, t.status, x.state, x.boarded_at, x.alighted_at, t.delay_minutes, v.tracking_url from transport_rider x"
                    + " join transport_trip t on t.id = x.trip_id join transport_route r on r.id = t.route_id left join transport_vehicle v on v.id = r.vehicle_id"
                    + " where x.student_id = ? and t.date = ? order by t.started_at")
            .params(studentId, today)
            .query((rs, i) -> {
              // Delay and position matter only while the child is waiting for or on the bus; after
              // that they would show where other children are.
              String state = rs.getString("state");
              boolean travelling =
                  rs.getString("status").equals("RUNNING")
                      && (state.equals("EXPECTED") || state.equals("BOARDED"));
              return new Today(
                  rs.getString("direction"),
                  rs.getString("status"),
                  state,
                  instant(rs, "boarded_at"),
                  instant(rs, "alighted_at"),
                  travelling ? (Integer) rs.getObject("delay_minutes") : null,
                  travelling && tracking ? rs.getString("tracking_url") : null);
            })
            .list();
    return jdbc.sql(
            "select r.code, r.name, s.name stop_name, s.pickup_time, s.drop_time, a.direction, v.registration,"
                + " d.name driver, d.phone driver_phone, m.name attendant, m.phone attendant_phone from transport_allocation a"
                + " join transport_route r on r.id = a.route_id join transport_stop s on s.id = a.stop_id"
                + " left join transport_vehicle v on v.id = r.vehicle_id left join transport_crew d on d.id = r.driver_id"
                + " left join transport_crew m on m.id = r.attendant_id where a.student_id = ? and (a.ends_on is null or a.ends_on >= ?)"
                + " and a.starts_on <= ? order by a.starts_on desc limit 1")
        .params(studentId, today, today)
        .query((rs, i) ->
            new FamilyView(
                rs.getString("code") + " · " + rs.getString("name"),
                rs.getString("stop_name"),
                rs.getObject("pickup_time", LocalTime.class),
                rs.getObject("drop_time", LocalTime.class),
                rs.getString("direction"),
                rs.getString("registration"),
                rs.getString("driver"),
                rs.getString("driver_phone"),
                rs.getString("attendant"),
                rs.getString("attendant_phone"),
                new ArrayList<>(trips)))
        .optional()
        .orElse(null);
  }
}
