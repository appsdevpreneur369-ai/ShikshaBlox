package com.shikshablox.modules.fees;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Studio API for fees (M06). Cashiers collect; accounts staff set up and report; concessions and
 * refunds need the separate approval permission.
 */
@RestController
@RequestMapping("/api/admin/v1/fees")
@PreAuthorize("hasAnyAuthority('fees:collect', 'fees:manage', 'fees:approve')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Fees")
class FeeController {

  private static final String MANAGE = "hasAuthority('fees:manage')";
  private static final String APPROVE = "hasAuthority('fees:approve')";
  private static final String COLLECT = "hasAuthority('fees:collect')";

  record HeadRequest(String name, Boolean active) {}

  record PlanRequest(List<String> grades, String name) {}

  record ReasonRequest(String reason) {}

  record DecisionRequest(String decision) {}

  record RemindRequest(List<UUID> studentIds) {}

  record RefundRequest(UUID paymentId, Long amountPaise, String reason) {}

  record CloseRequest(LocalDate date, Long countedPaise, String note) {}

  private final FeeService fees;
  private final PaymentService payments;
  private final FeeReportService reports;

  FeeController(FeeService fees, PaymentService payments, FeeReportService reports) {
    this.fees = fees;
    this.payments = payments;
    this.reports = reports;
  }

  // ---- setup

  @GetMapping("/overview")
  @Operation(operationId = "feeOverview", summary = "Heads, class plans and settings")
  FeeService.Overview overview() {
    return fees.overview();
  }

  @PutMapping("/settings")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveFeeSettings", summary = "Receipt numbering, UPI ID, late fee rule")
  FeeService.Overview settings(@RequestBody FeeService.SettingsView in) {
    return fees.saveSettings(in);
  }

  @PostMapping("/heads")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addFeeHead", summary = "Add a fee head")
  FeeService.Overview addHead(@RequestBody HeadRequest req) {
    return fees.saveHead(null, req.name(), req.active());
  }

  @PutMapping("/heads/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "updateFeeHead", summary = "Rename or retire a fee head")
  FeeService.Overview updateHead(@PathVariable UUID id, @RequestBody HeadRequest req) {
    return fees.saveHead(id, req.name(), req.active());
  }

  @PostMapping("/plans")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createFeePlans", summary = "Create a fee plan for classes")
  FeeService.Overview createPlan(@RequestBody PlanRequest req) {
    return fees.createPlan(req.grades(), req.name());
  }

  @DeleteMapping("/plans/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "deleteFeePlan", summary = "Delete an unused plan")
  FeeService.Overview deletePlan(@PathVariable UUID id) {
    return fees.deletePlan(id);
  }

  @PostMapping("/plans/{id}/items")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "addFeePlanItem", summary = "Add an instalment")
  FeeService.Overview addItem(@PathVariable UUID id, @RequestBody FeeService.ItemInput in) {
    return fees.addItem(id, in);
  }

  @DeleteMapping("/items/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "removeFeePlanItem", summary = "Remove an unused instalment")
  FeeService.Overview removeItem(@PathVariable UUID id) {
    return fees.removeItem(id);
  }

  @PostMapping("/plans/{id}/assign")
  @PreAuthorize(MANAGE)
  @Operation(
      operationId = "assignFeePlan",
      summary = "Charge the class's students (safe to repeat)")
  FeeService.AssignResult assign(@PathVariable UUID id) {
    return fees.assign(id);
  }

  // ---- students

  @GetMapping("/students")
  @Operation(operationId = "feeStudents", summary = "Find a student")
  List<FeeService.Student> students(@RequestParam(required = false) String q) {
    return fees.search(q);
  }

  @GetMapping("/students/{id}")
  @Operation(operationId = "feeLedger", summary = "A student's fees")
  FeeService.Ledger ledger(@PathVariable UUID id) {
    return fees.ledger(id);
  }

  @GetMapping("/students/{id}/receipts")
  @Operation(operationId = "feeStudentReceipts", summary = "A student's receipts")
  List<PaymentService.Receipt> studentReceipts(@PathVariable UUID id) {
    return payments.studentReceipts(id);
  }

  @PostMapping("/students/{id}/charges")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "addFeeCharge", summary = "Add an optional or one-off fee")
  FeeService.Ledger addCharge(@PathVariable UUID id, @RequestBody FeeService.AdhocInput in) {
    return fees.addCharge(id, in);
  }

  @PostMapping("/charges/{id}/cancel")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "cancelFeeCharge", summary = "Remove an unpaid fee")
  FeeService.Ledger cancelCharge(@PathVariable UUID id, @RequestBody ReasonRequest req) {
    return fees.cancelCharge(id, req.reason());
  }

  // ---- money

  @PostMapping("/payments")
  @PreAuthorize(COLLECT)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "collectFee", summary = "Record money received and issue a receipt")
  PaymentService.Receipt collect(@RequestBody PaymentService.CollectInput in, Authentication auth) {
    boolean mayWaive =
        auth.getAuthorities().stream().anyMatch(a -> "fees:manage".equals(a.getAuthority()));
    return payments.collect(in, mayWaive);
  }

  @GetMapping("/payments/{id}")
  @Operation(operationId = "feeReceipt", summary = "A receipt")
  PaymentService.Receipt receipt(@PathVariable UUID id) {
    return payments.receipt(id);
  }

  @PostMapping("/payments/{id}/cancel")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "cancelFeeReceipt", summary = "Cancel a wrong receipt")
  PaymentService.Receipt cancel(@PathVariable UUID id, @RequestBody ReasonRequest req) {
    return payments.cancel(id, req.reason());
  }

  // ---- concessions & refunds

  @GetMapping("/concessions")
  @Operation(operationId = "feeConcessions", summary = "Concessions by status")
  List<FeeService.Concession> concessions(@RequestParam(required = false) String status) {
    return fees.concessions(status);
  }

  @PostMapping("/concessions")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "requestFeeConcession", summary = "Ask for a concession")
  FeeService.Ledger requestConcession(@RequestBody FeeService.ConcessionInput in) {
    return fees.requestConcession(in);
  }

  @PostMapping("/concessions/{id}/decision")
  @PreAuthorize(APPROVE)
  @Operation(operationId = "decideFeeConcession", summary = "Approve, reject or revoke")
  FeeService.Ledger decideConcession(@PathVariable UUID id, @RequestBody DecisionRequest req) {
    return fees.decideConcession(id, req.decision());
  }

  @GetMapping("/refunds")
  @Operation(operationId = "feeRefunds", summary = "Refunds")
  List<PaymentService.Refund> refunds(@RequestParam(required = false) String status) {
    return payments.refunds(status);
  }

  @PostMapping("/refunds")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "requestFeeRefund", summary = "Ask for a refund on a receipt")
  List<PaymentService.Refund> requestRefund(@RequestBody RefundRequest req) {
    return payments.requestRefund(req.paymentId(), req.amountPaise(), req.reason());
  }

  @PostMapping("/refunds/{id}/decision")
  @PreAuthorize(APPROVE)
  @Operation(operationId = "decideFeeRefund", summary = "Approve or reject a refund")
  List<PaymentService.Refund> decideRefund(
      @PathVariable UUID id, @RequestBody DecisionRequest req) {
    return payments.decideRefund(id, req.decision());
  }

  @PostMapping("/refunds/{id}/pay")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "payFeeRefund", summary = "Record that the refund was paid")
  List<PaymentService.Refund> payRefund(
      @PathVariable UUID id, @RequestBody PaymentService.RefundPayment in) {
    return payments.payRefund(id, in);
  }

  // ---- reports

  @GetMapping("/summary")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "feeSummary", summary = "Billed, collected and outstanding")
  FeeReportService.Summary summary() {
    return reports.summary();
  }

  @GetMapping("/dues")
  @Operation(operationId = "feeDues", summary = "Students with unpaid fees")
  List<FeeReportService.DueRow> dues(
      @RequestParam(required = false) String grade,
      @RequestParam(defaultValue = "true") boolean overdueOnly) {
    return reports.dues(grade, overdueOnly);
  }

  @PostMapping("/reminders")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "sendFeeReminders", summary = "Remind families with overdue fees")
  FeeReportService.ReminderResult remind(@RequestBody RemindRequest req) {
    return reports.remind(req.studentIds());
  }

  @GetMapping("/day-book")
  @Operation(operationId = "feeDayBook", summary = "Receipts and totals for a period")
  FeeReportService.DayBook dayBook(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return reports.dayBook(from, to);
  }

  @GetMapping(value = "/export.csv", produces = "text/csv")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "feeExport", summary = "Accounting export (CSV)")
  ResponseEntity<byte[]> export(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"fee-vouchers.csv\"")
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .body(("﻿" + reports.accountingCsv(from, to)).getBytes(StandardCharsets.UTF_8));
  }

  @GetMapping("/closing")
  @PreAuthorize(COLLECT)
  @Operation(operationId = "feeClosing", summary = "My cash for a day")
  PaymentService.Closing closing(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return payments.closing(date);
  }

  @PostMapping("/closing")
  @PreAuthorize(COLLECT)
  @Operation(operationId = "closeFeeDay", summary = "Close my cash for a day")
  PaymentService.Closing close(@RequestBody CloseRequest req) {
    return payments.close(req.date(), req.countedPaise(), req.note());
  }
}
