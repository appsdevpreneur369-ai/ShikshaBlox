package com.shikshablox.seed;

import com.shikshablox.modules.inventory.AssetService;
import com.shikshablox.modules.inventory.PurchaseService;
import com.shikshablox.modules.inventory.StockService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * Sample vendors, stock, a purchase order and assets for the fictional Greenfield Demo School. The
 * asset register is a Global feature, so the demo school takes the whole module. Demo data only.
 */
@Component
@Order(62)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoInventorySeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoInventorySeeder.class);

  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final StockService stock;
  private final PurchaseService purchases;
  private final AssetService assets;
  private final JdbcClient jdbc;

  DemoInventorySeeder(
      OrganizationService organizations,
      EntitlementService entitlements,
      StockService stock,
      PurchaseService purchases,
      AssetService assets,
      JdbcClient jdbc) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.stock = stock;
    this.purchases = purchases;
    this.assets = assets;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      DemoModules.fullModule(entitlements, jdbc, org.id(), "INVENTORY");
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from inv_item").query(Long.class).single() > 0) {
              return null;
            }
            seed();
            log.info("Seeded sample stores for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo stores seed skipped: {}", e.getMessage());
    }
  }

  private UUID item(String code, String name, String category, String unit, int reorder, int qty) {
    return stock
        .saveItem(null, new StockService.ItemInput(code, name, category, unit, reorder, true, qty))
        .item()
        .id();
  }

  private void seed() {
    UUID vendor =
        stock
            .saveVendor(
                null,
                new StockService.VendorInput(
                    "Sample Stationers",
                    "Ravi (sample)",
                    "+91 90000 00201",
                    "orders@example.com",
                    null,
                    "Sample Market, Hyderabad",
                    true))
            .get(0)
            .id();
    UUID chalk = item("ST-001", "Whiteboard markers", "Stationery", "piece", 20, 60);
    UUID paper = item("ST-002", "A4 paper", "Stationery", "ream", 10, 8);
    item("CL-001", "Floor cleaner", "Housekeeping", "litre", 5, 12);
    purchases.create(
        new PurchaseService.OrderInput(
            vendor,
            LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(7),
            "Monthly stationery",
            List.of(
                new PurchaseService.OrderLineInput(paper, 20, 28_000L, new BigDecimal("12")),
                new PurchaseService.OrderLineInput(chalk, 50, 2_500L, new BigDecimal("18")))));
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    assets.save(
        null,
        new AssetService.AssetInput(
            "PRJ-01",
            "Classroom projector",
            "Electronics",
            "Class 3 A",
            "Class teacher",
            vendor,
            today.minusMonths(8),
            3_500_000L,
            today.plusMonths(4),
            "IN_USE",
            null,
            180,
            today.plusDays(9)));
    assets.save(
        null,
        new AssetService.AssetInput(
            "WTR-01",
            "Water purifier",
            "Utilities",
            "Ground floor",
            "Office",
            vendor,
            today.minusYears(1),
            1_800_000L,
            null,
            "IN_USE",
            null,
            90,
            today.plusDays(40)));
  }
}
