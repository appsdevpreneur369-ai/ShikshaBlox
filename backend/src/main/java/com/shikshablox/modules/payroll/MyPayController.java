package com.shikshablox.modules.payroll;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A staff member's own approved payslips and annual statement (M22). */
@RestController
@RequestMapping("/api/admin/v1/my-pay")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My payslips")
class MyPayController {

  private final PayrollRunService runs;
  private final PayrollReportService reports;

  MyPayController(PayrollRunService runs, PayrollReportService reports) {
    this.runs = runs;
    this.reports = reports;
  }

  @GetMapping
  @Operation(operationId = "myPayslips", summary = "My payslips")
  List<PayrollRunService.MyPayslip> list() {
    return runs.myPayslips();
  }

  @GetMapping("/payslips/{id}")
  @Operation(operationId = "myPayslip", summary = "One of my payslips")
  PayrollRunService.Payslip payslip(@PathVariable UUID id) {
    return runs.myPayslip(id);
  }

  @GetMapping("/years/{year}")
  @Operation(operationId = "myPayStatement", summary = "My annual salary and tax statement")
  PayrollReportService.Statement statement(@PathVariable String year) {
    return reports.myStatement(year);
  }
}
