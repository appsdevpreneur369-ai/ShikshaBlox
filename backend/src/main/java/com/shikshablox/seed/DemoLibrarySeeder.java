package com.shikshablox.seed;

import com.shikshablox.modules.library.CatalogueService;
import com.shikshablox.modules.library.CirculationService;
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
 * A small sample library for the fictional Greenfield Demo School: invented titles, a few loans
 * (one overdue) and an online resource. Runs once. Demo data only.
 */
@Component
@Order(54)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoLibrarySeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoLibrarySeeder.class);

  private final OrganizationService organizations;
  private final CatalogueService catalogue;
  private final CirculationService circulation;
  private final JdbcClient jdbc;

  DemoLibrarySeeder(
      OrganizationService organizations,
      CatalogueService catalogue,
      CirculationService circulation,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.catalogue = catalogue;
    this.circulation = circulation;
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
            if (jdbc.sql("select count(*) from library_title").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample library for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo library seed skipped: {}", e.getMessage());
    }
  }

  private CatalogueService.Detail book(
      String title, String authors, String category, String shelf, int copies) {
    return catalogue.create(
        new CatalogueService.TitleInput(
            "BOOK",
            title,
            authors,
            null,
            "Sample Press",
            2022,
            category,
            "English",
            shelf,
            null,
            copies,
            25000L));
  }

  private void seed() {
    circulation.saveSettings(new CirculationService.Settings(2, 5, 14, 30, 1, 100L, 5000L, 3));
    List<CatalogueService.Detail> books =
        List.of(
            book("The Lamp on Hill Road (sample)", "R. Meenakshi", "Fiction", "F-1", 3),
            book("Counting the Monsoon (sample)", "D. Fernandes", "Science", "S-2", 2),
            book("A First Atlas for Young Readers (sample)", "K. Bose", "Geography", "G-1", 2),
            book("Numbers at Play (sample)", "S. Iyer", "Mathematics", "M-1", 4),
            book("Stories the Banyan Told (sample)", "P. Kulkarni", "Fiction", "F-2", 1));
    catalogue.create(
        new CatalogueService.TitleInput(
            "ONLINE",
            "National Digital Library of India",
            null,
            null,
            null,
            null,
            "Online resources",
            "English",
            null,
            "https://ndl.iitkgp.ac.in/",
            0,
            null));
    List<UUID> pupils =
        jdbc.sql(
                "select id from student where status = 'ENROLLED' order by (name = 'Aarav Sharma') desc, admission_no limit 3")
            .query(UUID.class)
            .list();
    for (int i = 0; i < pupils.size(); i++) {
      circulation.issue(books.get(i).copies().get(0).accessionNo(), "STUDENT", pupils.get(i));
    }
    // One book is overdue so that the overdue list and a fine can be seen.
    if (pupils.size() > 1) {
      jdbc.sql(
              "update library_loan set issued_on = current_date - 20, due_on = current_date - 6 where student_id = ?")
          .param(pupils.get(1))
          .update();
    }
  }
}
