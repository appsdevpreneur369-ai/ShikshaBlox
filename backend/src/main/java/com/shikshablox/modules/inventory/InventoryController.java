package com.shikshablox.modules.inventory;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for procurement and inventory (M21). */
@RestController
@RequestMapping("/api/admin/v1/inventory")
@PreAuthorize("hasAuthority('inventory:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Stores and purchasing")
class InventoryController {

  private static final String STAFF = "hasAuthority('staff:self')";
  private static final String APPROVE = "hasAuthority('purchase:approve')";
  private static final String BUYERS = "hasAnyAuthority('inventory:manage', 'purchase:approve')";

  record Decision(boolean approve, String note) {}

  record Receipt(String invoiceNo, List<PurchaseService.Received> lines) {}

  record ServiceRecord(LocalDate doneOn, String note, Long costPaise) {}

  private final StockService stock;
  private final PurchaseService purchases;
  private final AssetService assets;

  InventoryController(StockService stock, PurchaseService purchases, AssetService assets) {
    this.stock = stock;
    this.purchases = purchases;
    this.assets = assets;
  }

  @GetMapping("/features")
  @PreAuthorize(STAFF)
  @Operation(operationId = "storeFeatures", summary = "What the plan includes")
  List<String> features() {
    return stock.features();
  }

  // Anyone on the staff may ask for things.

  @GetMapping("/my-requests")
  @PreAuthorize(STAFF)
  @Operation(operationId = "myStockRequests", summary = "My requests and what can be asked for")
  PurchaseService.Mine mine() {
    return purchases.mine();
  }

  @PostMapping("/my-requests")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "requestStock", summary = "Ask for things")
  PurchaseService.Mine request(@RequestBody PurchaseService.RequestInput in) {
    return purchases.request(in);
  }

  @GetMapping("/requests")
  @PreAuthorize(BUYERS)
  @Operation(operationId = "stockRequests", summary = "All requests")
  List<PurchaseService.Request> requests() {
    return purchases.allRequests();
  }

  @PostMapping("/requests/{id}/decide")
  @PreAuthorize(APPROVE)
  @Operation(operationId = "decideStockRequest", summary = "Approve or refuse")
  List<PurchaseService.Request> decide(@PathVariable UUID id, @RequestBody Decision r) {
    return purchases.decide(id, r.approve(), r.note());
  }

  @PostMapping("/requests/{id}/issue")
  @Operation(operationId = "issueStockRequest", summary = "Hand out from stock")
  List<PurchaseService.Request> issue(@PathVariable UUID id) {
    return purchases.issue(id);
  }

  @PostMapping("/requests/{id}/done")
  @Operation(operationId = "closeStockRequest", summary = "Close a request")
  List<PurchaseService.Request> done(@PathVariable UUID id) {
    return purchases.done(id);
  }

  // Stock and vendors.

  @GetMapping("/items")
  @Operation(operationId = "stockItems", summary = "Items and quantities")
  List<StockService.Item> items() {
    return stock.items();
  }

  @PostMapping("/items")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addStockItem", summary = "Add an item")
  StockService.ItemDetail addItem(@RequestBody StockService.ItemInput in) {
    return stock.saveItem(null, in);
  }

  @GetMapping("/items/{id}")
  @Operation(operationId = "stockItem", summary = "An item and its movements")
  StockService.ItemDetail item(@PathVariable UUID id) {
    return stock.detail(id);
  }

  @PutMapping("/items/{id}")
  @Operation(operationId = "saveStockItem", summary = "Change an item")
  StockService.ItemDetail saveItem(@PathVariable UUID id, @RequestBody StockService.ItemInput in) {
    return stock.saveItem(id, in);
  }

  @PostMapping("/items/{id}/movements")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "recordStockMovement", summary = "Issue, return or correct")
  StockService.ItemDetail move(@PathVariable UUID id, @RequestBody StockService.MovementInput in) {
    return stock.record(id, in);
  }

  @GetMapping("/vendors")
  @PreAuthorize(BUYERS)
  @Operation(operationId = "vendors", summary = "Vendors")
  List<StockService.Vendor> vendors() {
    return stock.vendors();
  }

  @PostMapping("/vendors")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addVendor", summary = "Add a vendor")
  List<StockService.Vendor> addVendor(@RequestBody StockService.VendorInput in) {
    return stock.saveVendor(null, in);
  }

  @PutMapping("/vendors/{id}")
  @Operation(operationId = "saveVendor", summary = "Change a vendor")
  List<StockService.Vendor> saveVendor(
      @PathVariable UUID id, @RequestBody StockService.VendorInput in) {
    return stock.saveVendor(id, in);
  }

  // Purchase orders.

  @GetMapping("/orders")
  @PreAuthorize(BUYERS)
  @Operation(operationId = "purchaseOrders", summary = "Purchase orders")
  List<PurchaseService.Order> orders() {
    return purchases.orders();
  }

  @PostMapping("/orders")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createPurchaseOrder", summary = "Draft an order")
  PurchaseService.Order order(@RequestBody PurchaseService.OrderInput in) {
    return purchases.create(in);
  }

  @GetMapping("/orders/{id}")
  @PreAuthorize(BUYERS)
  @Operation(operationId = "purchaseOrder", summary = "One order")
  PurchaseService.Order one(@PathVariable UUID id) {
    return purchases.order(id);
  }

  @PostMapping("/orders/{id}/approve")
  @PreAuthorize(APPROVE)
  @Operation(operationId = "approvePurchaseOrder", summary = "Approve")
  PurchaseService.Order approve(@PathVariable UUID id) {
    return purchases.approve(id);
  }

  @PostMapping("/orders/{id}/receive")
  @Operation(operationId = "receiveGoods", summary = "Goods received")
  PurchaseService.Order receive(@PathVariable UUID id, @RequestBody Receipt r) {
    return purchases.receive(id, r.invoiceNo(), r.lines());
  }

  @PostMapping("/orders/{id}/cancel")
  @Operation(operationId = "cancelPurchaseOrder", summary = "Cancel before anything arrives")
  PurchaseService.Order cancel(@PathVariable UUID id) {
    return purchases.cancel(id);
  }

  @PostMapping("/orders/{id}/close")
  @Operation(operationId = "closePurchaseOrder", summary = "Close with goods outstanding")
  PurchaseService.Order close(@PathVariable UUID id) {
    return purchases.close(id);
  }

  @GetMapping("/purchases.csv")
  @PreAuthorize("hasAnyAuthority('inventory:manage', 'fees:manage')")
  @Operation(operationId = "purchaseExport", summary = "Goods received, for accounts")
  Map<String, String> export(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return Map.of("csv", purchases.purchasesCsv(from, to));
  }

  // Assets.

  @GetMapping("/assets")
  @Operation(operationId = "assets", summary = "Asset register")
  List<AssetService.Asset> assets() {
    return assets.assets();
  }

  @PostMapping("/assets")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addAsset", summary = "Register an asset")
  AssetService.Detail addAsset(@RequestBody AssetService.AssetInput in) {
    return assets.save(null, in);
  }

  @GetMapping("/assets/{id}")
  @Operation(operationId = "asset", summary = "An asset and its maintenance")
  AssetService.Detail asset(@PathVariable UUID id) {
    return assets.detail(id);
  }

  @PutMapping("/assets/{id}")
  @Operation(operationId = "saveAsset", summary = "Change an asset")
  AssetService.Detail saveAsset(@PathVariable UUID id, @RequestBody AssetService.AssetInput in) {
    return assets.save(id, in);
  }

  @PostMapping("/assets/{id}/service")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "serviceAsset", summary = "Record maintenance")
  AssetService.Detail service(@PathVariable UUID id, @RequestBody ServiceRecord r) {
    return assets.service(id, r.doneOn(), r.note(), r.costPaise());
  }
}
