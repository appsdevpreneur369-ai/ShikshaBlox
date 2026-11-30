package com.shikshablox.seed;

import com.shikshablox.modules.transport.FleetService;
import com.shikshablox.modules.transport.SeatService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Sample transport for the fictional Greenfield Demo School: two vehicles (one with insurance about
 * to lapse), drivers and an attendant who can sign in, two routes with stops and fees, and seats
 * for some children including the demo parent's. Runs once. Demo data only.
 */
@Component
@Order(51)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoTransportSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoTransportSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final FleetService fleet;
  private final SeatService seats;
  private final JdbcClient jdbc;

  DemoTransportSeeder(
      OrganizationService organizations, FleetService fleet, SeatService seats, JdbcClient jdbc) {
    this.organizations = organizations;
    this.fleet = fleet;
    this.seats = seats;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from transport_vehicle").query(Long.class).single() > 0
                || jdbc.sql("select count(*) from student").query(Long.class).single() == 0) {
              return null;
            }
            seed();
            log.info("Seeded sample transport for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo transport seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    LocalDate today = LocalDate.now(IST);
    fleet.saveSettings(new FleetService.SettingsView(true, 60));
    UUID bus = vehicle("TS09 DEMO 1001", "Yellow bus", "BUS", 40, today.plusMonths(8));
    UUID van = vehicle("TS09 DEMO 1002", "Small van", "MINIBUS", 18, today.plusDays(18));
    UUID attendantUser =
        jdbc.sql("select id from app_user where email::text = 'attendant@greenfield.test'")
            .query(UUID.class)
            .optional()
            .orElse(null);
    UUID driver1 =
        crew(
            "DRIVER",
            "Ramesh Yadav",
            "+91 90000 70901",
            null,
            today.plusMonths(14),
            today.plusMonths(9));
    UUID driver2 =
        crew("DRIVER", "Suresh Naidu", "+91 90000 70903", null, today.plusDays(25), null);
    UUID attendant =
        crew(
            "ATTENDANT",
            "Lakshmi Bai",
            "+91 90000 70902",
            attendantUser,
            null,
            today.plusMonths(7));
    UUID r1 = route("R1", "Lake View to school", bus, driver1, attendant);
    UUID r2 = route("R2", "Hill Colony to school", van, driver2, null);
    stop(r1, 1, "Lake View Gate", "07:10", "15:55", 450_000);
    stop(r1, 2, "Market Circle", "07:20", "15:45", 400_000);
    stop(r1, 3, "Temple Road", "07:30", "15:35", 350_000);
    stop(r2, 1, "Hill Colony", "07:15", "15:50", 420_000);
    stop(r2, 2, "Green Park", "07:28", "15:38", 360_000);

    List<String> first = List.of("Aarav Sharma", "Tara Sharma");
    record Pupil(UUID id, String name) {}
    List<Pupil> pupils =
        jdbc.sql("select id, name from student where status = 'ENROLLED' order by admission_no")
            .query((rs, i) -> new Pupil(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    FleetService.Overview o = fleet.overview();
    int n = 0;
    for (Pupil p : pupils) {
      boolean family = first.contains(p.name());
      if (!family && n >= 9) {
        continue;
      }
      UUID routeId = family || n % 3 != 2 ? r1 : r2;
      var stops =
          o.routes().stream().filter(r -> r.id().equals(routeId)).findFirst().orElseThrow().stops();
      var stop = family ? stops.get(0) : stops.get(n % stops.size());
      seats.assign(
          new SeatService.SeatInput(
              p.id(), routeId, stop.id(), !family && n == 4 ? "PICKUP" : "BOTH", null));
      if (!family) {
        n++;
      }
    }
  }

  private UUID vehicle(String reg, String name, String kind, int seats_, LocalDate insurance) {
    LocalDate today = LocalDate.now(IST);
    return fleet
        .saveVehicle(
            null,
            new FleetService.VehicleInput(
                reg,
                name,
                kind,
                seats_,
                null,
                today.plusMonths(10),
                today.plusMonths(20),
                insurance,
                today.plusMonths(3),
                today.plusMonths(11),
                null,
                true))
        .vehicles()
        .stream()
        .filter(v -> v.registration().equals(reg))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private UUID crew(
      String kind, String name, String phone, UUID user, LocalDate licence, LocalDate police) {
    return fleet
        .saveCrew(
            null,
            new FleetService.CrewInput(
                kind,
                name,
                phone,
                user,
                licence == null ? null : "TS-DEMO-" + phone.substring(phone.length() - 4),
                licence,
                police,
                true))
        .crew()
        .stream()
        .filter(c -> c.name().equals(name))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private UUID route(String code, String name, UUID vehicle, UUID driver, UUID attendant) {
    return fleet
        .saveRoute(null, new FleetService.RouteInput(code, name, vehicle, driver, attendant, true))
        .routes()
        .stream()
        .filter(r -> r.code().equals(code))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private void stop(UUID route, int position, String name, String pickup, String drop, long fee) {
    fleet.saveStop(
        route,
        null,
        new FleetService.StopInput(
            position, name, LocalTime.parse(pickup), LocalTime.parse(drop), fee));
  }
}
