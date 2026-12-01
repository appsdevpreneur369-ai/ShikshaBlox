package com.shikshablox.seed;

import com.shikshablox.modules.meals.MealService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * A sample menu and a few wallets for the fictional Greenfield Demo School, which takes M16 as an
 * add-on. Runs once. Demo data only.
 */
@Component
@Order(64)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoMealSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoMealSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final MealService meals;
  private final JdbcClient jdbc;

  DemoMealSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      MealService meals,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.meals = meals;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "MEALS");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from meal_item").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample canteen for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo canteen seed skipped: {}", e.getMessage());
    }
  }

  private void dish(String name, long paise, boolean veg, String... allergens) {
    meals.saveItem(null, new MealService.ItemInput(name, paise, veg, List.of(allergens), true));
  }

  private void seed() {
    dish("Vegetable pulao", 4_000, true);
    dish("Curd rice", 3_500, true, "MILK");
    dish("Idli and sambar", 3_000, true);
    dish("Egg sandwich", 4_500, false, "EGG", "GLUTEN");
    dish("Peanut chikki", 1_500, true, "PEANUT");
    dish("Banana", 800, true);
    dish("Buttermilk", 1_200, true, "MILK");
    Map<String, UUID> ids =
        meals.home(null).items().stream()
            .collect(Collectors.toMap(MealService.Item::name, MealService.Item::id));
    LocalDate day = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    String[] mains = {"Vegetable pulao", "Curd rice", "Idli and sambar"};
    for (int i = 0, n = 0; i < 7; i++) {
      LocalDate d = day.plusDays(i);
      if (d.getDayOfWeek() == DayOfWeek.SUNDAY) {
        continue;
      }
      meals.setMenu(d, "LUNCH", List.of(ids.get(mains[n++ % 3]), ids.get("Buttermilk")));
      meals.setMenu(d, "SNACK", List.of(ids.get("Banana"), ids.get("Peanut chikki")));
    }
    List<UUID> students =
        jdbc.sql("select id from student where status = 'ENROLLED' order by name limit 3")
            .query(UUID.class)
            .list();
    students.forEach(s -> meals.topUp(s, UUID.randomUUID(), 30_000L, "CASH", "Sample top-up"));
    if (!students.isEmpty()) {
      meals.setProfile(
          students.get(0), new MealService.Profile("VEGETARIAN", List.of("PEANUT"), null, 10_000L));
    }
  }
}
