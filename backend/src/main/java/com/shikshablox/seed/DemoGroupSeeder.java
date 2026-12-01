package com.shikshablox.seed;

import com.shikshablox.modules.campusgroup.GroupService;
import com.shikshablox.modules.sis.SisService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.identity.Role;
import com.shikshablox.platform.identity.UserService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A second fictional campus, joined to the Greenfield Demo School in a sample group, so that M30
 * can be tried. Greenfield takes M30 as an add-on. Runs once. Demo data only.
 */
@Component
@Order(70)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoGroupSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoGroupSeeder.class);
  private static final String NORTH = "greenfield-north";

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final UserService users;
  private final SisService sis;
  private final GroupService group;
  private final JdbcClient jdbc;
  private final String password;

  DemoGroupSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      UserService users,
      SisService sis,
      GroupService group,
      JdbcClient jdbc,
      @Value("${shikshablox.seed.password:}") String password) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.users = users;
    this.sis = sis;
    this.group = group;
    this.jdbc = jdbc;
    this.password = password;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization lead = organizations.findBySlug("greenfield").orElse(null);
    if (lead == null || password == null || password.length() < 10) {
      return;
    }
    try {
      Organization north =
          organizations
              .findBySlug(NORTH)
              .orElseGet(() -> organizations.create(NORTH, "Greenfield North Campus (demo)"));
      String plan =
          TenantContext.callInTenant(north.id(), () -> entitlements.currentPlan().orElse(null));
      if (!"STANDARD".equals(plan)) {
        entitlements.applyPlan(north.id(), "STANDARD");
      }
      UUID admin = users.ensureUser("admin@" + NORTH + ".test", "North Administrator", password);
      users.grantRole(admin, north.id(), Role.SCHOOL_ADMIN);
      TenantContext.callInTenant(
          north.id(),
          () -> {
            String year = sis.settings().currentYear();
            if (sis.sections(year).isEmpty()) {
              sis.saveSettings("GNC/", 1);
              sis.addSections(
                  year,
                  List.of(
                      new SisService.GradeInput("Class 1", List.of("A")),
                      new SisService.GradeInput("Class 2", List.of("A")),
                      new SisService.GradeInput("Class 3", List.of("A"))));
            }
            return null;
          });
      entitlements.grantAddOn(lead.id(), "MULTI_CAMPUS");
      boolean empty =
          TenantContext.callInTenant(
              lead.id(),
              () -> jdbc.sql("select count(*) from grp_group").query(Long.class).single() == 0);
      if (empty) {
        TenantContext.callInTenant(
            lead.id(),
            () -> {
              group.create("Greenfield Group (demo)");
              group.invite(NORTH);
              return null;
            });
        TenantContext.callInTenant(
            north.id(),
            () -> {
              UUID membership = group.home().memberships().get(0).id();
              group.answer(membership, true, true, true, false);
              return null;
            });
        log.info("Seeded sample school group for greenfield");
      }
    } catch (RuntimeException e) {
      log.warn("Demo school group seed skipped: {}", e.getMessage());
    }
  }
}
