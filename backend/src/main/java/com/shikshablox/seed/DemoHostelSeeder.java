package com.shikshablox.seed;

import com.shikshablox.modules.hostel.HostelService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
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
 * A sample boarding house for the fictional Greenfield Demo School, which takes M20 as an add-on.
 * Runs once. Demo data only.
 */
@Component
@Order(65)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoHostelSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoHostelSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final HostelService hostel;
  private final JdbcClient jdbc;

  DemoHostelSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      HostelService hostel,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.hostel = hostel;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "HOSTEL");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from hostel").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample hostel for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo hostel seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    UUID warden =
        jdbc.sql("select id from app_user where email = 'warden@greenfield.test'")
            .query(UUID.class)
            .optional()
            .orElse(null);
    HostelService.Home home =
        hostel.saveHouse(
            null,
            new HostelService.HouseInput(
                "Sample Boarding House", "MIXED", null, "+91 90000 00301"));
    UUID house = home.houses().get(0).id();
    if (warden != null) {
      jdbc.sql("update hostel set warden_user_id = ? where id = ?").params(warden, house).update();
    }
    hostel.addRoom(house, new HostelService.RoomInput("101", 4));
    home = hostel.addRoom(house, new HostelService.RoomInput("102", 4));
    UUID room = home.houses().get(0).rooms().get(0).id();
    List<UUID> students =
        jdbc.sql(
                "select id from student where status = 'ENROLLED' order by name desc limit 3 offset 2")
            .query(UUID.class)
            .list();
    for (int i = 0; i < students.size(); i++) {
      hostel.admit(
          new HostelService.StayInput(students.get(i), room, i + 1, 600_000L, "VEGETARIAN"));
    }
  }
}
