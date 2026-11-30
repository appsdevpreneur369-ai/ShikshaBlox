package com.shikshablox.modules.payroll;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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

/** Studio API for the payroll office (M22). Approval needs its own permission. */
@RestController
@RequestMapping("/api/admin/v1/payroll")
@PreAuthorize("hasAuthority('payroll:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Payroll")
class PayrollController {

  private static final String APPROVER = "hasAuthority('payroll:approve')";

  record MonthRequest(String month) {}

  record ReasonRequest(String reason) {}

  record PaidRequest(LocalDate paidOn, String reference) {}

  private final PayrollSetupService setup;
  private final PayrollRunService runs;
  private final PayrollReportService reports;

  PayrollController(
      PayrollSetupService setup, PayrollRunService runs, PayrollReportService reports) {
    this.setup = setup;
    this.runs = runs;
    this.reports = reports;
  }

  // ---- setup

  @GetMapping("/overview")
  @Operation(operationId = "payrollOverview", summary = "Statutory settings and pay components")
  PayrollSetupService.Overview overview() {
    return setup.overview();
  }

  @PutMapping("/settings")
  @Operation(operationId = "savePayrollSettings", summary = "Change rates; needs confirming again")
  PayrollSetupService.Overview settings(@RequestBody PayrollSetupService.SettingsInput in) {
    return setup.saveSettings(in);
  }

  @PostMapping("/settings/confirm")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "confirmPayrollSettings", summary = "State that the rates were checked")
  PayrollSetupService.Overview confirm() {
    return setup.confirmSettings();
  }

  @PostMapping("/components")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addPayComponent", summary = "Add an earning or deduction")
  PayrollSetupService.Overview addComponent(@RequestBody PayrollSetupService.ComponentInput in) {
    return setup.saveComponent(null, in);
  }

  @PutMapping("/components/{id}")
  @Operation(operationId = "updatePayComponent", summary = "Change a pay component")
  PayrollSetupService.Overview updateComponent(
      @PathVariable UUID id, @RequestBody PayrollSetupService.ComponentInput in) {
    return setup.saveComponent(id, in);
  }

  @GetMapping("/tax-estimate")
  @Operation(operationId = "payrollTaxEstimate", summary = "Estimated TDS for a monthly salary")
  PayrollMath.TaxEstimate estimate(@RequestParam long monthlyTaxable) {
    return setup.estimate(monthlyTaxable);
  }

  // ---- salaries

  @GetMapping("/salaries")
  @Operation(operationId = "listSalaries", summary = "Current salary of each staff member")
  List<PayrollSetupService.SalaryRow> salaries() {
    return setup.salaries();
  }

  @GetMapping("/staff/{id}")
  @Operation(operationId = "getStaffPay", summary = "Salary history and bank details")
  PayrollSetupService.StaffPay staffPay(@PathVariable UUID id) {
    return setup.staffPay(id);
  }

  @PostMapping("/staff/{id}/salary")
  @Operation(operationId = "saveStaffSalary", summary = "Set the salary from a month")
  PayrollSetupService.StaffPay saveSalary(
      @PathVariable UUID id, @RequestBody PayrollSetupService.SalaryInput in) {
    return setup.saveSalary(id, in);
  }

  @DeleteMapping("/salary/{id}")
  @Operation(operationId = "deleteStaffSalary", summary = "Remove a salary structure")
  PayrollSetupService.StaffPay deleteSalary(@PathVariable UUID id) {
    return setup.deleteSalary(id);
  }

  @PutMapping("/staff/{id}/profile")
  @Operation(operationId = "saveStaffPayProfile", summary = "Bank and statutory identifiers")
  PayrollSetupService.StaffPay saveProfile(
      @PathVariable UUID id, @RequestBody PayrollSetupService.ProfileInput in) {
    return setup.saveProfile(id, in);
  }

  // ---- pay runs

  @GetMapping("/runs")
  @Operation(operationId = "listPayRuns", summary = "Monthly pay runs")
  List<PayrollRunService.RunRow> runs() {
    return runs.list();
  }

  @PostMapping("/runs")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createPayRun", summary = "Start and calculate a month")
  PayrollRunService.Run create(@RequestBody MonthRequest r) {
    return runs.create(r.month());
  }

  @GetMapping("/runs/{id}")
  @Operation(operationId = "getPayRun", summary = "A pay run with its payslips")
  PayrollRunService.Run run(@PathVariable UUID id) {
    return runs.get(id);
  }

  @PostMapping("/runs/{id}/calculate")
  @Operation(operationId = "calculatePayRun", summary = "Recalculate a draft")
  PayrollRunService.Run calculate(@PathVariable UUID id) {
    return runs.calculate(id);
  }

  @PostMapping("/runs/{id}/adjustments")
  @Operation(operationId = "adjustPayRun", summary = "One-off earning, deduction, days or TDS")
  PayrollRunService.Run adjust(
      @PathVariable UUID id, @RequestBody PayrollRunService.AdjustmentInput in) {
    return runs.adjust(id, in);
  }

  @DeleteMapping("/adjustments/{id}")
  @Operation(operationId = "removePayAdjustment", summary = "Remove a one-off change")
  PayrollRunService.Run removeAdjustment(@PathVariable UUID id) {
    return runs.removeAdjustment(id);
  }

  @PostMapping("/runs/{id}/approve")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "approvePayRun", summary = "Approve the month")
  PayrollRunService.Run approve(@PathVariable UUID id) {
    return runs.approve(id);
  }

  @PostMapping("/runs/{id}/reopen")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "reopenPayRun", summary = "Reopen an approved month")
  PayrollRunService.Run reopen(@PathVariable UUID id, @RequestBody ReasonRequest r) {
    return runs.reopen(id, r.reason());
  }

  @PostMapping("/runs/{id}/paid")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "markPayRunPaid", summary = "Record that salaries were transferred")
  PayrollRunService.Run paid(@PathVariable UUID id, @RequestBody PaidRequest r) {
    return runs.markPaid(id, r.paidOn(), r.reference());
  }

  @PostMapping("/runs/{id}/undo-paid")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "undoPayRunPaid", summary = "Remove a payment record made in error")
  PayrollRunService.Run undoPaid(@PathVariable UUID id, @RequestBody ReasonRequest r) {
    return runs.undoPaid(id, r.reason());
  }

  @DeleteMapping("/runs/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deletePayRun", summary = "Delete a draft")
  void delete(@PathVariable UUID id) {
    runs.delete(id);
  }

  @GetMapping("/payslips/{id}")
  @Operation(operationId = "getPayslip", summary = "A payslip")
  PayrollRunService.Payslip payslip(@PathVariable UUID id) {
    return runs.payslip(id);
  }

  // ---- reports

  @GetMapping("/runs/{id}/journal")
  @Operation(operationId = "payrollJournal", summary = "The month's salary journal")
  List<PayrollReportService.JournalLine> journal(@PathVariable UUID id) {
    return reports.journal(id);
  }

  @GetMapping(value = "/runs/{id}/{kind}.csv", produces = "text/csv")
  @Operation(
      operationId = "payRunExport",
      summary = "register, bank, pf, esi or journal as a spreadsheet")
  ResponseEntity<byte[]> export(@PathVariable UUID id, @PathVariable String kind) {
    return csv(reports.export(id, kind));
  }

  @GetMapping("/years/{year}")
  @Operation(operationId = "payrollYear", summary = "Salary and tax for a financial year")
  List<PayrollReportService.YearRow> year(@PathVariable String year) {
    return reports.year(year);
  }

  @GetMapping(value = "/years/{year}/salary-and-tax.csv", produces = "text/csv")
  @Operation(operationId = "payrollYearCsv", summary = "The financial year as a spreadsheet")
  ResponseEntity<byte[]> yearCsv(@PathVariable String year) {
    return csv(reports.yearCsv(year));
  }

  @GetMapping("/years/{year}/staff/{staffId}")
  @Operation(operationId = "payrollStatement", summary = "One person's annual statement")
  PayrollReportService.Statement statement(@PathVariable String year, @PathVariable UUID staffId) {
    return reports.statement(staffId, year);
  }

  private static ResponseEntity<byte[]> csv(PayrollReportService.File file) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.name() + "\"")
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .body(("﻿" + file.content()).getBytes(StandardCharsets.UTF_8));
  }
}
