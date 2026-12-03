package com.shikshablox.platform.billing;

import com.shikshablox.platform.billing.InvoiceService.Draft;
import com.shikshablox.platform.billing.InvoiceService.Invoice;
import com.shikshablox.platform.billing.InvoiceService.InvoiceInput;
import com.shikshablox.platform.billing.InvoiceService.PaymentInput;
import com.shikshablox.platform.billing.InvoiceService.Seller;
import com.shikshablox.platform.billing.InvoiceService.SellerInput;
import com.shikshablox.platform.billing.SubscriptionService.Account;
import com.shikshablox.platform.billing.SubscriptionService.AccountInput;
import com.shikshablox.platform.billing.SubscriptionService.School;
import com.shikshablox.platform.billing.SubscriptionService.Subscription;
import com.shikshablox.platform.billing.SubscriptionService.SubscriptionInput;
import com.shikshablox.platform.shared.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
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

/** Platform administration of schools as customers: onboarding, terms, invoices, payments. */
@RestController
@RequestMapping("/api/platform/v1/billing")
@Tag(name = "Platform billing")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasAuthority('platform:manage')")
class BillingController {

  record OnboardRequest(
      UUID organizationId,
      String newSlug,
      String newName,
      AccountInput account,
      SubscriptionInput subscription) {}

  record SchoolDetail(
      School school, Account account, List<Subscription> subscriptions, List<Invoice> invoices) {}

  record ChangeTermRequest(LocalDate endsOn, String notes) {}

  record ReasonRequest(String reason) {}

  private final SubscriptionService subscriptions;
  private final InvoiceService invoices;

  BillingController(SubscriptionService subscriptions, InvoiceService invoices) {
    this.subscriptions = subscriptions;
    this.invoices = invoices;
  }

  @GetMapping("/states")
  @Operation(operationId = "billingStates", summary = "GST state codes")
  Map<String, String> states() {
    return new TreeMap<>(GstRules.STATES);
  }

  @GetMapping("/schools")
  @Operation(operationId = "billingSchools", summary = "Schools with plan, term and dues")
  List<School> schools() {
    return subscriptions.schools();
  }

  @GetMapping("/schools/{organizationId}")
  @Operation(operationId = "billingSchool", summary = "One school's billing")
  SchoolDetail school(@PathVariable UUID organizationId) {
    School school =
        subscriptions.schools().stream()
            .filter(s -> s.organizationId().equals(organizationId))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("School"));
    return new SchoolDetail(
        school,
        subscriptions.account(organizationId).orElse(null),
        subscriptions.subscriptions(organizationId),
        invoices.invoices(organizationId));
  }

  @PostMapping("/onboard")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "onboardSchool", summary = "Onboard a school: details, plan and term")
  School onboard(@RequestBody OnboardRequest req) {
    return subscriptions.onboard(
        req.organizationId(), req.newSlug(), req.newName(), req.account(), req.subscription());
  }

  @PutMapping("/schools/{organizationId}/account")
  @Operation(operationId = "saveBillingAccount", summary = "Save a school's billing details")
  Account saveAccount(@PathVariable UUID organizationId, @RequestBody AccountInput req) {
    return subscriptions.saveAccount(organizationId, req);
  }

  @PostMapping("/schools/{organizationId}/subscriptions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addSubscription", summary = "Add a plan term (new or renewal)")
  Subscription addSubscription(
      @PathVariable UUID organizationId, @RequestBody SubscriptionInput req) {
    return subscriptions.addSubscription(organizationId, req);
  }

  @PostMapping("/subscriptions/{id}/change")
  @Operation(operationId = "changeSubscription", summary = "Change a term's end date or notes")
  Subscription changeSubscription(@PathVariable UUID id, @RequestBody ChangeTermRequest req) {
    return subscriptions.changeSubscription(id, req.endsOn(), req.notes());
  }

  @PostMapping("/subscriptions/{id}/cancel")
  @Operation(operationId = "cancelSubscription", summary = "Cancel a term with no invoice")
  Subscription cancelSubscription(@PathVariable UUID id, @RequestBody ReasonRequest req) {
    return subscriptions.cancelSubscription(id, req.reason());
  }

  @GetMapping("/subscriptions/{id}/draft-invoice")
  @Operation(operationId = "draftInvoice", summary = "Proposed lines for the next unbilled period")
  Draft draft(@PathVariable UUID id) {
    return invoices.draft(id);
  }

  @GetMapping("/seller")
  @Operation(operationId = "getBillingSeller", summary = "Our details as they appear on invoices")
  Seller seller() {
    return invoices.seller();
  }

  @PutMapping("/seller")
  @Operation(operationId = "saveBillingSeller", summary = "Save our invoice details")
  Seller saveSeller(@RequestBody SellerInput req) {
    return invoices.saveSeller(req);
  }

  @GetMapping("/invoices")
  @Operation(operationId = "listTaxInvoices", summary = "Tax invoices, newest first")
  List<Invoice> list(@RequestParam(required = false) UUID organizationId) {
    return invoices.invoices(organizationId);
  }

  @PostMapping("/invoices")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "issueTaxInvoice", summary = "Issue a GST tax invoice")
  Invoice issue(@RequestBody InvoiceInput req) {
    return invoices.issue(req);
  }

  @GetMapping("/invoices/{id}")
  @Operation(operationId = "getTaxInvoice", summary = "One tax invoice")
  Invoice invoice(@PathVariable UUID id) {
    return invoices.invoice(id);
  }

  @PostMapping("/invoices/{id}/cancel")
  @Operation(operationId = "cancelTaxInvoice", summary = "Cancel an unpaid invoice")
  Invoice cancel(@PathVariable UUID id, @RequestBody ReasonRequest req) {
    return invoices.cancel(id, req.reason());
  }

  @PostMapping("/invoices/{id}/payments")
  @Operation(operationId = "recordBillingPayment", summary = "Record a payment received")
  Invoice pay(@PathVariable UUID id, @RequestBody PaymentInput req) {
    return invoices.recordPayment(id, req);
  }

  @PostMapping("/payments/{id}/void")
  @Operation(operationId = "voidBillingPayment", summary = "Void a payment recorded in error")
  Invoice voidPayment(@PathVariable UUID id, @RequestBody ReasonRequest req) {
    return invoices.voidPayment(id, req.reason());
  }
}
