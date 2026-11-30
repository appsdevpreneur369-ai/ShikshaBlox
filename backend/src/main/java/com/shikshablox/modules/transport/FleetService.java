package com.shikshablox.modules.transport;

import static com.shikshablox.modules.transport.TransportSupport.oneOf;
import static com.shikshablox.modules.transport.TransportSupport.opt;
import static com.shikshablox.modules.transport.TransportSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Vehicles, drivers and attendants, routes and stops, and what is about to lapse. */
@Service
public class FleetService {

  private static final Set<String> VEHICLES = Set.of("BUS", "MINIBUS", "VAN", "CAR", "OTHER");
  private static final Set<String> CREW = Set.of("DRIVER", "ATTENDANT");

  public record Vehicle(
      UUID id,
      String registration,
      String name,
      String kind,
      int capacity,
      String contractor,
      LocalDate fitnessUntil,
      LocalDate permitUntil,
      LocalDate insuranceUntil,
      LocalDate pollutionUntil,
      LocalDate taxUntil,
      String trackingUrl,
      boolean active) {}

  public record VehicleInput(
      String registration,
      String name,
      String kind,
      Integer capacity,
      String contractor,
      LocalDate fitnessUntil,
      LocalDate permitUntil,
      LocalDate insuranceUntil,
      LocalDate pollutionUntil,
      LocalDate taxUntil,
      String trackingUrl,
      Boolean active) {}

  public record Crew(
      UUID id,
      String kind,
      String name,
      String phone,
      UUID userId,
      String login,
      String licenceNo,
      LocalDate licenceUntil,
      LocalDate policeCheckedUntil,
      boolean active) {}

  public record CrewInput(
      String kind,
      String name,
      String phone,
      UUID userId,
      String licenceNo,
      LocalDate licenceUntil,
      LocalDate policeCheckedUntil,
      Boolean active) {}

  public record Stop(
      UUID id,
      int position,
      String name,
      LocalTime pickupTime,
      LocalTime dropTime,
      long feePaise,
      int riders) {}

  public record Route(
      UUID id,
      String code,
      String name,
      UUID vehicleId,
      String vehicle,
      Integer capacity,
      UUID driverId,
      String driver,
      UUID attendantId,
      String attendant,
      boolean active,
      int pickupRiders,
      int dropRiders,
      List<Stop> stops) {}

  public record RouteInput(
      String code, String name, UUID vehicleId, UUID driverId, UUID attendantId, Boolean active) {}

  public record StopInput(
      Integer position, String name, LocalTime pickupTime, LocalTime dropTime, Long feePaise) {}

  public record Alert(String subject, String what, LocalDate until, boolean expired) {}

  public record Login(UUID userId, String name) {}

  public record SettingsView(boolean boardingAlerts, int oneWayPercent) {}

  public record Overview(
      SettingsView settings,
      List<Vehicle> vehicles,
      List<Crew> crew,
      List<Route> routes,
      List<Alert> alerts,
      List<Login> logins,
      List<String> features) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final TransportSupport support;

  FleetService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, TransportSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  public Overview overview() {
    support.requireModule();
    TransportSupport.Settings s = support.settings();
    List<Vehicle> vehicles = vehicles();
    List<Crew> crew = crew();
    List<Route> routes = routes();
    return new Overview(
        new SettingsView(s.boardingAlerts(), s.oneWayPercent()),
        vehicles,
        crew,
        routes,
        support.has("vehicle_compliance") ? alerts(vehicles, crew, routes) : List.of(),
        jdbc.sql(
                "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                    + " where r.organization_id = ? and r.role in ('TRANSPORT_STAFF', 'TRANSPORT_MANAGER') and u.status = 'ACTIVE' order by u.display_name")
            .param(TenantContext.requireOrganizationId())
            .query((rs, i) -> new Login(rs.getObject(1, UUID.class), rs.getString(2)))
            .list(),
        java.util.stream.Stream.of(
                "routes",
                "seat_allocation",
                "vehicle_compliance",
                "boarding",
                "boarding_alerts",
                "tracking_link",
                "route_billing")
            .filter(support::has)
            .toList());
  }

  public Overview saveSettings(SettingsView in) {
    support.require("routes");
    if (in.oneWayPercent() < 0 || in.oneWayPercent() > 100) {
      throw ApiException.badRequest("invalid_value", "The one-way share runs from 0 to 100%.");
    }
    boolean alerts = in.boardingAlerts() && support.has("boarding_alerts");
    jdbc.sql(
            "insert into transport_settings (organization_id, boarding_alerts, one_way_percent) values (?, ?, ?)"
                + " on conflict (organization_id) do update set boarding_alerts = excluded.boarding_alerts, one_way_percent = excluded.one_way_percent, updated_at = now()")
        .params(TenantContext.requireOrganizationId(), alerts, in.oneWayPercent())
        .update();
    audit.record(
        "transport.settings_saved",
        "transport_settings",
        "settings",
        null,
        Map.of("boardingAlerts", alerts));
    return overview();
  }

  // ------------------------------------------------------------------ vehicles and crew

  private List<Vehicle> vehicles() {
    return jdbc.sql("select * from transport_vehicle order by active desc, registration")
        .query((rs, i) ->
            new Vehicle(
                rs.getObject("id", UUID.class),
                rs.getString("registration"),
                rs.getString("name"),
                rs.getString("kind"),
                rs.getInt("capacity"),
                rs.getString("contractor"),
                rs.getObject("fitness_until", LocalDate.class),
                rs.getObject("permit_until", LocalDate.class),
                rs.getObject("insurance_until", LocalDate.class),
                rs.getObject("pollution_until", LocalDate.class),
                rs.getObject("tax_until", LocalDate.class),
                rs.getString("tracking_url"),
                rs.getBoolean("active")))
        .list();
  }

  public Overview saveVehicle(UUID id, VehicleInput in) {
    support.require("routes");
    String registration =
        req(in.registration(), 20, "Registration number").toUpperCase(Locale.ROOT);
    if (registration.length() < 3) {
      throw ApiException.badRequest("invalid_value", "Check the registration number.");
    }
    String kind = in.kind() == null ? "BUS" : oneOf(in.kind(), VEHICLES, "vehicle type");
    if (in.capacity() == null || in.capacity() < 1 || in.capacity() > 120) {
      throw ApiException.badRequest("invalid_value", "Seats for children run from 1 to 120.");
    }
    String url = opt(in.trackingUrl(), 300, "Tracking link");
    if (url != null && !url.matches("https://[^\\s<>\"']+")) {
      throw ApiException.badRequest("invalid_value", "The tracking link must start with https://.");
    }
    Object[] values = {
      registration,
      opt(in.name(), 60, "Name"),
      kind,
      in.capacity(),
      opt(in.contractor(), 120, "Contractor"),
      in.fitnessUntil(),
      in.permitUntil(),
      in.insuranceUntil(),
      in.pollutionUntil(),
      in.taxUntil(),
      url,
      !Boolean.FALSE.equals(in.active())
    };
    if (id != null) {
      // Fewer seats than a route already has children would overfill it.
      int most =
          jdbc.sql(
                  "select coalesce(max(n), 0) from (select count(*) filter (where a.direction <> 'DROP') up,"
                      + " count(*) filter (where a.direction <> 'PICKUP') down from transport_allocation a join transport_route r on r.id = a.route_id"
                      + " where r.vehicle_id = ? and (a.ends_on is null or a.ends_on >= ?) group by r.id) x cross join lateral (values (x.up), (x.down)) v(n)")
              .params(id, TransportSupport.today())
              .query(Integer.class)
              .single();
      if (most > in.capacity()) {
        throw ApiException.conflict(
            "too_small", "A route using this vehicle has " + most + " children.");
      }
    }
    try {
      if (id == null) {
        var q =
            jdbc.sql(
                    "insert into transport_vehicle (organization_id, registration, name, kind, capacity, contractor, fitness_until, permit_until,"
                        + " insurance_until, pollution_until, tax_until, tracking_url, active) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
                .param(TenantContext.requireOrganizationId());
        for (Object v : values) {
          q = q.param(v);
        }
        q.update();
      } else {
        var q =
            jdbc.sql(
                "update transport_vehicle set registration = ?, name = ?, kind = ?, capacity = ?, contractor = ?, fitness_until = ?, permit_until = ?,"
                    + " insurance_until = ?, pollution_until = ?, tax_until = ?, tracking_url = ?, active = ? where id = ?");
        for (Object v : values) {
          q = q.param(v);
        }
        if (q.param(id).update() == 0) {
          throw ApiException.notFound("Vehicle");
        }
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "That registration number is already listed.");
    }
    audit.record("transport.vehicle_saved", "transport_vehicle", registration, null, null);
    return overview();
  }

  private List<Crew> crew() {
    return jdbc.sql(
            "select c.*, u.display_name from transport_crew c left join app_user u on u.id = c.user_id order by c.active desc, c.kind desc, c.name")
        .query((rs, i) ->
            new Crew(
                rs.getObject("id", UUID.class),
                rs.getString("kind"),
                rs.getString("name"),
                rs.getString("phone"),
                rs.getObject("user_id", UUID.class),
                rs.getString("display_name"),
                rs.getString("licence_no"),
                rs.getObject("licence_until", LocalDate.class),
                rs.getObject("police_checked_until", LocalDate.class),
                rs.getBoolean("active")))
        .list();
  }

  public Overview saveCrew(UUID id, CrewInput in) {
    support.require("routes");
    String kind = oneOf(in.kind(), CREW, "role");
    String name = req(in.name(), 120, "Name");
    String phone = req(in.phone(), 20, "Mobile number");
    if (!phone.matches("[+0-9 -]{8,20}")) {
      throw ApiException.badRequest("invalid_phone", "Check the mobile number.");
    }
    if (in.userId() != null
        && jdbc.sql(
                    "select count(*) from role_assignment where user_id = ? and organization_id = ?")
                .params(in.userId(), TenantContext.requireOrganizationId())
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.badRequest("invalid_login", "Choose a sign-in of this school.");
    }
    String licence = opt(in.licenceNo(), 30, "Licence number");
    boolean active = !Boolean.FALSE.equals(in.active());
    if (id == null) {
      jdbc.sql(
              "insert into transport_crew (organization_id, kind, name, phone, user_id, licence_no, licence_until, police_checked_until, active)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              kind,
              name,
              phone,
              in.userId(),
              licence,
              in.licenceUntil(),
              in.policeCheckedUntil(),
              active)
          .update();
    } else if (jdbc.sql(
                "update transport_crew set kind = ?, name = ?, phone = ?, user_id = ?, licence_no = ?, licence_until = ?, police_checked_until = ?, active = ? where id = ?")
            .params(
                kind,
                name,
                phone,
                in.userId(),
                licence,
                in.licenceUntil(),
                in.policeCheckedUntil(),
                active,
                id)
            .update()
        == 0) {
      throw ApiException.notFound("Driver or attendant");
    }
    audit.record("transport.crew_saved", "transport_crew", name, null, null);
    return overview();
  }

  public Overview deleteCrew(UUID id) {
    support.require("routes");
    if (jdbc.sql("delete from transport_crew where id = ?").param(id).update() == 0) {
      throw ApiException.notFound("Driver or attendant");
    }
    audit.record("transport.crew_deleted", "transport_crew", id.toString(), null, null);
    return overview();
  }

  public Overview deleteVehicle(UUID id) {
    support.require("routes");
    if (jdbc.sql("delete from transport_vehicle where id = ?").param(id).update() == 0) {
      throw ApiException.notFound("Vehicle");
    }
    audit.record("transport.vehicle_deleted", "transport_vehicle", id.toString(), null, null);
    return overview();
  }

  // ------------------------------------------------------------------ routes and stops

  private List<Route> routes() {
    LocalDate today = TransportSupport.today();
    Map<UUID, List<Stop>> stops = new HashMap<>();
    jdbc.sql(
            "select s.*, (select count(*) from transport_allocation a where a.stop_id = s.id and (a.ends_on is null or a.ends_on >= ?)) riders"
                + " from transport_stop s order by s.position, s.name")
        .param(today)
        .query((rs, i) -> {
          stops
              .computeIfAbsent(rs.getObject("route_id", UUID.class), k -> new ArrayList<>())
              .add(
                  new Stop(
                      rs.getObject("id", UUID.class),
                      rs.getInt("position"),
                      rs.getString("name"),
                      rs.getObject("pickup_time", LocalTime.class),
                      rs.getObject("drop_time", LocalTime.class),
                      rs.getLong("fee_paise"),
                      rs.getInt("riders")));
          return null;
        })
        .list();
    return jdbc.sql(
            "select r.*, v.registration, v.capacity, d.name driver, t.name attendant,"
                + " (select count(*) from transport_allocation a where a.route_id = r.id and a.direction <> 'DROP' and (a.ends_on is null or a.ends_on >= ?)) pickups,"
                + " (select count(*) from transport_allocation a where a.route_id = r.id and a.direction <> 'PICKUP' and (a.ends_on is null or a.ends_on >= ?)) drops"
                + " from transport_route r left join transport_vehicle v on v.id = r.vehicle_id left join transport_crew d on d.id = r.driver_id"
                + " left join transport_crew t on t.id = r.attendant_id order by r.active desc, r.code")
        .params(today, today)
        .query((rs, i) -> route(rs, stops))
        .list();
  }

  private static Route route(ResultSet rs, Map<UUID, List<Stop>> stops) throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    return new Route(
        id,
        rs.getString("code"),
        rs.getString("name"),
        rs.getObject("vehicle_id", UUID.class),
        rs.getString("registration"),
        (Integer) rs.getObject("capacity"),
        rs.getObject("driver_id", UUID.class),
        rs.getString("driver"),
        rs.getObject("attendant_id", UUID.class),
        rs.getString("attendant"),
        rs.getBoolean("active"),
        rs.getInt("pickups"),
        rs.getInt("drops"),
        stops.getOrDefault(id, List.of()));
  }

  private void checkCrew(UUID id, String kind) {
    if (id != null
        && jdbc.sql("select count(*) from transport_crew where id = ? and kind = ? and active")
                .params(id, kind)
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.badRequest(
          "invalid_value", "Choose an active " + kind.toLowerCase(Locale.ROOT) + ".");
    }
  }

  public Overview saveRoute(UUID id, RouteInput in) {
    support.require("routes");
    String code = req(in.code(), 12, "Route number").toUpperCase(Locale.ROOT);
    String name = req(in.name(), 80, "Route name");
    checkCrew(in.driverId(), "DRIVER");
    checkCrew(in.attendantId(), "ATTENDANT");
    boolean active = !Boolean.FALSE.equals(in.active());
    tx.executeWithoutResult(t -> {
      if (in.vehicleId() != null) {
        Integer capacity =
            jdbc.sql("select capacity from transport_vehicle where id = ? and active")
                .param(in.vehicleId())
                .query(Integer.class)
                .optional()
                .orElseThrow(
                    () -> ApiException.badRequest("invalid_value", "Choose an active vehicle."));
        if (id != null) {
          // A smaller vehicle cannot be put on a route that already has more children.
          Map<String, Integer> taken = TransportRules.seatsTaken(directions(id));
          if (taken.values().stream().anyMatch(n -> n > capacity)) {
            throw ApiException.conflict(
                "too_small",
                "This route has more children than the vehicle's " + capacity + " seats.");
          }
        }
      }
      try {
        if (id == null) {
          jdbc.sql(
                  "insert into transport_route (organization_id, code, name, vehicle_id, driver_id, attendant_id, active) values (?, ?, ?, ?, ?, ?, ?)")
              .params(
                  TenantContext.requireOrganizationId(),
                  code,
                  name,
                  in.vehicleId(),
                  in.driverId(),
                  in.attendantId(),
                  active)
              .update();
        } else if (jdbc.sql(
                    "update transport_route set code = ?, name = ?, vehicle_id = ?, driver_id = ?, attendant_id = ?, active = ? where id = ?")
                .params(code, name, in.vehicleId(), in.driverId(), in.attendantId(), active, id)
                .update()
            == 0) {
          throw ApiException.notFound("Route");
        }
      } catch (DuplicateKeyException e) {
        throw ApiException.conflict("duplicate", "That route number is already used.");
      }
      audit.record("transport.route_saved", "transport_route", code, null, null);
    });
    return overview();
  }

  List<String> directions(UUID routeId) {
    return jdbc.sql(
            "select direction from transport_allocation where route_id = ? and (ends_on is null or ends_on >= ?)")
        .params(routeId, TransportSupport.today())
        .query(String.class)
        .list();
  }

  /**
   * Deletes an unused route. One with seats or trips holds boarding records, so only a school
   * administrator may delete it, by typing its number.
   */
  public Overview deleteRoute(UUID id, String confirm, boolean administrator) {
    support.require("routes");
    tx.executeWithoutResult(t -> {
      String code =
          jdbc.sql("select code from transport_route where id = ? for update")
              .param(id)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Route"));
      long history =
          jdbc.sql(
                  "select (select count(*) from transport_allocation where route_id = ?) + (select count(*) from transport_trip where route_id = ?)")
              .params(id, id)
              .query(Long.class)
              .single();
      if (history > 0) {
        if (confirm == null || !confirm.trim().equalsIgnoreCase(code)) {
          throw ApiException.conflict(
              "has_history",
              "This route has children or trips. Switch it off, or ask the school administrator to delete it.");
        }
        if (!administrator) {
          throw ApiException.forbidden();
        }
        jdbc.sql("delete from transport_allocation where route_id = ?").param(id).update();
      }
      jdbc.sql("delete from transport_route where id = ?").param(id).update();
      audit.record(
          "transport.route_deleted",
          "transport_route",
          id.toString(),
          Map.of("code", code, "records", history),
          null);
    });
    return overview();
  }

  public Overview saveStop(UUID routeId, UUID stopId, StopInput in) {
    support.require("routes");
    String name = req(in.name(), 100, "Stop name");
    int position = in.position() == null ? 1 : in.position();
    if (position < 1 || position > 200) {
      throw ApiException.badRequest("invalid_value", "The order runs from 1 to 200.");
    }
    long fee = in.feePaise() == null ? 0 : in.feePaise();
    if (fee < 0 || fee > 100_000_000) {
      throw ApiException.badRequest("invalid_amount", "Check the fee.");
    }
    try {
      if (stopId == null) {
        if (jdbc.sql("select count(*) from transport_route where id = ?")
                .param(routeId)
                .query(Long.class)
                .single()
            == 0) {
          throw ApiException.notFound("Route");
        }
        jdbc.sql(
                "insert into transport_stop (organization_id, route_id, position, name, pickup_time, drop_time, fee_paise) values (?, ?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                routeId,
                position,
                name,
                in.pickupTime(),
                in.dropTime(),
                fee)
            .update();
      } else if (jdbc.sql(
                  "update transport_stop set position = ?, name = ?, pickup_time = ?, drop_time = ?, fee_paise = ? where id = ? and route_id = ?")
              .params(position, name, in.pickupTime(), in.dropTime(), fee, stopId, routeId)
              .update()
          == 0) {
        throw ApiException.notFound("Stop");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "This route already has a stop with that name.");
    }
    audit.record("transport.stop_saved", "transport_route", routeId.toString(), null, null);
    return overview();
  }

  public Overview deleteStop(UUID stopId) {
    support.require("routes");
    try {
      if (jdbc.sql("delete from transport_stop where id = ?").param(stopId).update() == 0) {
        throw ApiException.notFound("Stop");
      }
    } catch (DataIntegrityViolationException e) {
      throw ApiException.conflict(
          "in_use", "Children use or have used this stop. Move them to another stop instead.");
    }
    audit.record("transport.stop_deleted", "transport_stop", stopId.toString(), null, null);
    return overview();
  }

  // ------------------------------------------------------------------ compliance

  private static List<Alert> alerts(List<Vehicle> vehicles, List<Crew> crew, List<Route> routes) {
    LocalDate today = TransportSupport.today();
    List<Alert> out = new ArrayList<>();
    for (Vehicle v : vehicles) {
      if (v.active()) {
        TransportRules.problems(
                List.of(
                    new TransportRules.Dated("Fitness certificate", v.fitnessUntil()),
                    new TransportRules.Dated("Permit", v.permitUntil()),
                    new TransportRules.Dated("Insurance", v.insuranceUntil()),
                    new TransportRules.Dated("Pollution certificate", v.pollutionUntil()),
                    new TransportRules.Dated("Road tax", v.taxUntil())),
                today)
            .forEach(p -> out.add(new Alert(v.registration(), p.what(), p.until(), p.expired())));
      }
    }
    for (Crew c : crew) {
      if (c.active()) {
        TransportRules.problems(
                List.of(
                    new TransportRules.Dated("Driving licence", c.licenceUntil()),
                    new TransportRules.Dated("Police verification", c.policeCheckedUntil())),
                today)
            .forEach(p -> out.add(new Alert(c.name(), p.what(), p.until(), p.expired())));
        if (c.policeCheckedUntil() == null) {
          out.add(new Alert(c.name(), "No police verification recorded", null, true));
        }
      }
    }
    for (Route r : routes) {
      if (r.active() && (r.vehicleId() == null || r.driverId() == null)) {
        out.add(new Alert("Route " + r.code(), "No vehicle or driver assigned", null, true));
      }
    }
    return out;
  }
}
