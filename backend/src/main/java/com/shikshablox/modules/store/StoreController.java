package com.shikshablox.modules.store;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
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

/** Studio API for the school store (M46). */
@RestController
@RequestMapping("/api/admin/v1/store")
@PreAuthorize("hasAuthority('store:sell')")
@SecurityRequirement(name = "bearer")
@Tag(name = "School store")
class StoreController {

  private static final String MANAGE = "hasAuthority('store:manage')";

  record Return(UUID lineId, Integer quantity, String refund, boolean restock, String reason) {}

  record Collect(UUID requestId, String payment, String reference, UUID headId) {}

  private final StoreService store;

  StoreController(StoreService store) {
    this.store = store;
  }

  @GetMapping("/catalogue")
  @Operation(operationId = "storeCatalogue", summary = "Products, sizes and availability")
  StoreService.Catalogue catalogue() {
    return store.catalogue();
  }

  @PostMapping("/products")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addStoreProduct", summary = "Add a product")
  StoreService.Catalogue addProduct(@RequestBody StoreService.ProductInput in) {
    return store.saveProduct(null, in);
  }

  @PutMapping("/products/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveStoreProduct", summary = "Change a product")
  StoreService.Catalogue saveProduct(
      @PathVariable UUID id, @RequestBody StoreService.ProductInput in) {
    return store.saveProduct(id, in);
  }

  @PostMapping("/products/{id}/sizes")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addStoreSize", summary = "Add a size or pack")
  StoreService.Catalogue addSize(@PathVariable UUID id, @RequestBody StoreService.VariantInput in) {
    return store.saveVariant(id, null, in);
  }

  @PutMapping("/products/{id}/sizes/{sizeId}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveStoreSize", summary = "Change a size or its price")
  StoreService.Catalogue saveSize(
      @PathVariable UUID id, @PathVariable UUID sizeId, @RequestBody StoreService.VariantInput in) {
    return store.saveVariant(id, sizeId, in);
  }

  @PostMapping("/sales")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "storeSale", summary = "Sell at the counter")
  StoreService.Sale sell(@RequestBody StoreService.SaleInput in) {
    return store.sell(in);
  }

  @GetMapping("/sales/{id}")
  @Operation(operationId = "storeReceipt", summary = "A receipt")
  StoreService.Receipt receipt(@PathVariable UUID id) {
    return store.receipt(id);
  }

  @PostMapping("/sales/{id}/returns")
  @Operation(operationId = "storeReturn", summary = "Take goods back")
  StoreService.Sale giveBack(@PathVariable UUID id, @RequestBody Return r) {
    return store.giveBack(id, r.lineId(), r.quantity(), r.refund(), r.restock(), r.reason());
  }

  @GetMapping("/day")
  @Operation(operationId = "storeDay", summary = "A day's sales and takings")
  StoreService.Day day(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return store.day(date);
  }

  @GetMapping("/orders")
  @Operation(operationId = "storeOrders", summary = "Parent pre-orders")
  List<StoreService.Order> orders() {
    return store.orders();
  }

  @PostMapping("/orders/{id}/ready")
  @Operation(operationId = "storeOrderReady", summary = "Packed and ready")
  List<StoreService.Order> ready(@PathVariable UUID id) {
    return store.markOrder(id, "READY");
  }

  @PostMapping("/orders/{id}/cancel")
  @Operation(operationId = "storeOrderCancel", summary = "Cancel an order")
  List<StoreService.Order> cancel(@PathVariable UUID id) {
    return store.markOrder(id, "CANCELLED");
  }

  @PostMapping("/orders/{id}/collect")
  @Operation(operationId = "storeOrderCollect", summary = "Hand over and take payment")
  StoreService.Sale collect(@PathVariable UUID id, @RequestBody Collect r) {
    return store.collect(id, r.requestId(), r.payment(), r.reference(), r.headId());
  }
}
