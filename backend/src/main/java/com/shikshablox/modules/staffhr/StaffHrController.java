package com.shikshablox.modules.staffhr;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Studio API for the HR office (M05). */
@RestController
@RequestMapping("/api/admin/v1/hr")
@PreAuthorize("hasAuthority('hr:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Staff and HR")
class StaffHrController {

  record HolidayRequest(LocalDate date, String name) {}

  record LeaveTypeRequest(
      String code, String name, Boolean paid, BigDecimal annualDays, Boolean active) {}

  record ExitRequest(LocalDate date, String reason) {}

  record QualificationRequest(String title, String institution, Integer year) {}

  record CheckRequest(
      String kind, String status, LocalDate checkedOn, LocalDate expiresOn, String note) {}

  record AdjustRequest(UUID typeId, BigDecimal days, String reason) {}

  record DecisionRequest(String decision, String note) {}

  record MarksRequest(LocalDate date, List<StaffAttendanceService.MarkInput> marks) {}

  private final StaffService staff;
  private final StaffLeaveService leave;
  private final StaffAttendanceService attendance;

  StaffHrController(
      StaffService staff, StaffLeaveService leave, StaffAttendanceService attendance) {
    this.staff = staff;
    this.leave = leave;
    this.attendance = attendance;
  }

  // ---- setup

  @GetMapping("/overview")
  @Operation(operationId = "hrOverview", summary = "Counts, settings, holidays and leave types")
  StaffService.Overview overview() {
    return staff.overview();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveHrSettings", summary = "Weekly offs, leave year, self check-in")
  StaffService.Overview settings(@RequestBody StaffService.SettingsView in) {
    return staff.saveSettings(in);
  }

  @PostMapping("/holidays")
  @Operation(operationId = "saveHrHoliday", summary = "Add or rename a holiday")
  StaffService.Overview holiday(@RequestBody HolidayRequest req) {
    return staff.saveHoliday(req.date(), req.name());
  }

  @DeleteMapping("/holidays/{date}")
  @Operation(operationId = "removeHrHoliday", summary = "Remove a holiday")
  StaffService.Overview removeHoliday(
      @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
    return staff.removeHoliday(date);
  }

  @PostMapping("/leave-types")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addLeaveType", summary = "Add a type of leave")
  StaffService.Overview addType(@RequestBody LeaveTypeRequest r) {
    return staff.saveLeaveType(null, r.code(), r.name(), r.paid(), r.annualDays(), r.active());
  }

  @PutMapping("/leave-types/{id}")
  @Operation(operationId = "updateLeaveType", summary = "Change a type of leave")
  StaffService.Overview updateType(@PathVariable UUID id, @RequestBody LeaveTypeRequest r) {
    return staff.saveLeaveType(id, r.code(), r.name(), r.paid(), r.annualDays(), r.active());
  }

  // ---- staff records

  @GetMapping("/staff")
  @Operation(operationId = "listStaff", summary = "Staff directory")
  List<StaffService.Row> list(
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "false") boolean includeExited) {
    return staff.list(q, includeExited);
  }

  @PostMapping("/staff")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addStaff", summary = "Add a staff member")
  StaffService.Detail add(@RequestBody StaffService.StaffInput in) {
    return staff.save(null, in);
  }

  @GetMapping("/staff/{id}")
  @Operation(operationId = "getStaff", summary = "A staff record")
  StaffService.Detail get(@PathVariable UUID id) {
    return staff.get(id);
  }

  @PutMapping("/staff/{id}")
  @Operation(operationId = "updateStaff", summary = "Edit a staff record")
  StaffService.Detail update(@PathVariable UUID id, @RequestBody StaffService.StaffInput in) {
    return staff.save(id, in);
  }

  @DeleteMapping("/staff/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteStaff", summary = "Delete a record added by mistake")
  void delete(@PathVariable UUID id) {
    staff.delete(id);
  }

  @PostMapping("/staff/{id}/exit")
  @Operation(operationId = "exitStaff", summary = "Record that someone left")
  StaffService.Detail exit(@PathVariable UUID id, @RequestBody ExitRequest r) {
    return staff.exit(id, r.date(), r.reason());
  }

  @PostMapping("/staff/{id}/rejoin")
  @Operation(operationId = "rejoinStaff", summary = "Make someone active again")
  StaffService.Detail rejoin(@PathVariable UUID id) {
    return staff.rejoin(id);
  }

  @PostMapping("/staff/{id}/qualifications")
  @Operation(operationId = "addStaffQualification", summary = "Add a qualification")
  StaffService.Detail addQualification(@PathVariable UUID id, @RequestBody QualificationRequest r) {
    return staff.addQualification(id, r.title(), r.institution(), r.year());
  }

  @DeleteMapping("/qualifications/{id}")
  @Operation(operationId = "removeStaffQualification", summary = "Remove a qualification")
  StaffService.Detail removeQualification(@PathVariable UUID id) {
    return staff.removeQualification(id);
  }

  @PostMapping("/staff/{id}/checks")
  @Operation(operationId = "addStaffCheck", summary = "Record a verification")
  StaffService.Detail addCheck(@PathVariable UUID id, @RequestBody CheckRequest r) {
    return staff.addCheck(id, r.kind(), r.status(), r.checkedOn(), r.expiresOn(), r.note());
  }

  @DeleteMapping("/checks/{id}")
  @Operation(operationId = "removeStaffCheck", summary = "Remove a verification")
  StaffService.Detail removeCheck(@PathVariable UUID id) {
    return staff.removeCheck(id);
  }

  @PostMapping(value = "/staff/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(operationId = "uploadStaffDocument", summary = "Attach a private document")
  StaffService.Detail upload(
      @PathVariable UUID id, @RequestParam String title, @RequestPart("file") MultipartFile file)
      throws IOException {
    return staff.uploadDocument(id, title, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/documents/{id}/download")
  @Operation(operationId = "staffDocumentUrl", summary = "A 10-minute download link")
  Map<String, String> download(@PathVariable UUID id) {
    return Map.of("url", staff.documentUrl(id));
  }

  @DeleteMapping("/documents/{id}")
  @Operation(operationId = "deleteStaffDocument", summary = "Delete a document")
  StaffService.Detail deleteDocument(@PathVariable UUID id) {
    return staff.deleteDocument(id);
  }

  @GetMapping("/alerts")
  @Operation(operationId = "hrAlerts", summary = "Checks and contracts needing attention")
  List<StaffService.Alert> alerts() {
    return staff.alerts();
  }

  // ---- leave

  @GetMapping("/leave")
  @Operation(operationId = "hrLeave", summary = "Leave applications")
  List<StaffLeaveService.Application> applications(
      @RequestParam(required = false) String status, @RequestParam(required = false) UUID staffId) {
    return leave.list(status, staffId);
  }

  @PostMapping("/staff/{id}/leave")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "applyLeaveFor", summary = "Apply for leave on someone's behalf")
  List<StaffLeaveService.Application> applyFor(
      @PathVariable UUID id, @RequestBody StaffLeaveService.LeaveInput in) {
    return leave.applyFor(id, in);
  }

  @PostMapping("/leave/{id}/decision")
  @Operation(operationId = "decideStaffLeave", summary = "Approve or reject")
  List<StaffLeaveService.Application> decide(
      @PathVariable UUID id, @RequestBody DecisionRequest r) {
    return leave.decide(id, r.decision(), r.note());
  }

  @PostMapping("/leave/{id}/withdraw")
  @Operation(operationId = "withdrawStaffLeave", summary = "Withdraw pending or approved leave")
  List<StaffLeaveService.Application> withdraw(@PathVariable UUID id) {
    return leave.withdraw(id);
  }

  @GetMapping("/staff/{id}/balances")
  @Operation(operationId = "staffLeaveBalances", summary = "Leave balances")
  List<StaffLeaveService.Balance> balances(@PathVariable UUID id) {
    return leave.balances(id, null);
  }

  @PostMapping("/staff/{id}/adjustments")
  @Operation(operationId = "adjustLeaveBalance", summary = "Add or remove leave days")
  List<StaffLeaveService.Balance> adjust(@PathVariable UUID id, @RequestBody AdjustRequest r) {
    return leave.adjust(id, r.typeId(), r.days(), r.reason());
  }

  // ---- attendance

  @GetMapping("/attendance")
  @Operation(operationId = "staffDaySheet", summary = "Staff attendance for a day")
  StaffAttendanceService.DaySheet day(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return attendance.day(date);
  }

  @PutMapping("/attendance")
  @Operation(operationId = "markStaffAttendance", summary = "Save marks for a day")
  StaffAttendanceService.DaySheet mark(@RequestBody MarksRequest r) {
    return attendance.mark(r.date(), r.marks());
  }

  @GetMapping("/register")
  @Operation(operationId = "staffRegister", summary = "Monthly register (payroll inputs)")
  StaffAttendanceService.Register register(@RequestParam(required = false) String month) {
    return attendance.register(month);
  }

  @GetMapping(value = "/register.csv", produces = "text/csv")
  @Operation(operationId = "staffRegisterCsv", summary = "Monthly register as a spreadsheet")
  ResponseEntity<byte[]> registerCsv(@RequestParam(required = false) String month) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"staff-register.csv\"")
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .body(("﻿" + attendance.registerCsv(month)).getBytes(StandardCharsets.UTF_8));
  }
}
