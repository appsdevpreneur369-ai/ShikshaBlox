package com.shikshablox.seed;

import com.shikshablox.modules.idcards.CardService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.ArrayList;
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
 * Sample ID cards (without photographs) for the fictional Greenfield Demo School: a batch for a few
 * students, including the demo parent's child, and one for staff. Runs once. Demo data only.
 */
@Component
@Order(55)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoIdCardSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoIdCardSeeder.class);

  private final OrganizationService organizations;
  private final CardService cards;
  private final JdbcClient jdbc;

  DemoIdCardSeeder(OrganizationService organizations, CardService cards, JdbcClient jdbc) {
    this.organizations = organizations;
    this.cards = cards;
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
            if (jdbc.sql("select count(*) from idcard_card").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample ID cards for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo ID card seed skipped: {}", e.getMessage());
    }
  }

  private void seed() {
    List<UUID> pupils =
        jdbc.sql(
                "select id from student where status = 'ENROLLED' order by (name = 'Aarav Sharma') desc, admission_no limit 8")
            .query(UUID.class)
            .list();
    if (!pupils.isEmpty()) {
      cards.issue(new CardService.IssueInput("STUDENT", pupils, "Sample student cards", true));
    }
    // Includes the demo teacher, so that "My ID card" has something to show.
    List<UUID> staff =
        new ArrayList<>(
            jdbc.sql(
                    "select s.id from staff s left join app_user u on u.id = s.user_id where s.status = 'ACTIVE'"
                        + " order by (u.email = 'teacher@greenfield.test') desc nulls last, s.employee_code limit 6")
                .query(UUID.class)
                .list());
    if (!staff.isEmpty()) {
      cards.issue(new CardService.IssueInput("STAFF", staff, "Sample staff cards", true));
    }
  }
}
