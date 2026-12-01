package com.shikshablox.seed;

import com.shikshablox.modules.inventory.StockService;
import com.shikshablox.modules.store.StoreService;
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
 * A sample school store for the fictional Greenfield Demo School, which takes M46 as an add-on.
 * Runs once. Demo data only.
 */
@Component
@Order(63)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoStoreSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoStoreSeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final StockService stock;
  private final StoreService store;
  private final JdbcClient jdbc;

  DemoStoreSeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      StockService stock,
      StoreService store,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.stock = stock;
    this.store = store;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      entitlements.grantAddOn(org.id(), "SCHOOL_STORE");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from store_product").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample school store for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo school store seed skipped: {}", e.getMessage());
    }
  }

  private UUID item(String code, String name, int quantity) {
    return stock
        .saveItem(
            null,
            new StockService.ItemInput(code, name, "School store", "piece", 5, true, quantity))
        .item()
        .id();
  }

  private UUID product(String name, String category) {
    return store
        .saveProduct(null, new StoreService.ProductInput(name, category, null, true, true))
        .products()
        .stream()
        .filter(p -> p.name().equals(name))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private void size(UUID product, String label, long paise, UUID... items) {
    store.saveVariant(
        product,
        null,
        new StoreService.VariantInput(
            label,
            paise,
            true,
            java.util.Arrays.stream(items).map(i -> new StoreService.PartInput(i, 1)).toList()));
  }

  private void seed() {
    UUID shirt = product("School shirt", "UNIFORM");
    for (String s : List.of("28", "30", "32")) {
      size(shirt, s, 45_000L, item("UN-SH" + s, "Shirt size " + s, 25));
    }
    UUID notebook = item("BK-NB", "Ruled notebook", 200);
    UUID diary = item("BK-DY", "School diary", 80);
    size(product("School diary", "BOOKS"), "2026-27", 12_000L, diary);
    size(product("Notebook", "STATIONERY"), "Ruled", 4_000L, notebook);
    size(product("Starter kit", "KIT"), "Diary and notebook", 15_000L, diary, notebook);
  }
}
