package com.shikshablox.platform.billing;

import com.shikshablox.platform.billing.InvoiceService.Invoice;
import com.shikshablox.platform.billing.SubscriptionService.Account;
import com.shikshablox.platform.billing.SubscriptionService.Subscription;
import com.shikshablox.platform.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** A school's own view of its subscription and our invoices to it (read only). */
@RestController
@Tag(name = "Plan & entitlements")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasAuthority('school:manage')")
class SchoolBillingController {

  record MyBilling(Account account, List<Subscription> subscriptions, List<Invoice> invoices) {}

  private final SubscriptionService subscriptions;
  private final InvoiceService invoices;

  SchoolBillingController(SubscriptionService subscriptions, InvoiceService invoices) {
    this.subscriptions = subscriptions;
    this.invoices = invoices;
  }

  @GetMapping("/api/admin/v1/billing")
  @Operation(operationId = "myBilling", summary = "This school's subscription and invoices")
  MyBilling mine() {
    UUID org = TenantContext.requireOrganizationId();
    return new MyBilling(
        subscriptions.readAccount(org).orElse(null),
        subscriptions.readSubscriptions(org),
        invoices.ownInvoices());
  }

  @GetMapping("/api/admin/v1/billing/invoices/{id}")
  @Operation(operationId = "myInvoice", summary = "One of this school's invoices")
  Invoice invoice(@PathVariable UUID id) {
    return invoices.ownInvoice(id);
  }
}
