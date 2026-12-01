package com.shikshablox.modules.trips;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for trips and excursions (M35). */
@RestController
@RequestMapping("/api/admin/v1/trips")
@PreAuthorize("hasAuthority('trips:run')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Trips and excursions")
class ExcursionController {

  record RiskRequest(String hazard, String level, String control) {}

  record StaffRequest(UUID userId, String duty) {}

  record InviteRequest(UUID studentId, UUID sectionId) {}

  record ConsentRequest(boolean given, String signedName) {}

  record BillRequest(UUID headId) {}

  record Head(UUID id, String name) {}

  record Headcount(String label, List<UUID> present) {}

  record LogRequest(String note, boolean incident) {}

  record Closing(boolean cancelled, String note) {}

  private final ExcursionService trips;

  ExcursionController(ExcursionService trips) {
    this.trips = trips;
  }

  @GetMapping
  @Operation(operationId = "excursions", summary = "My trips, or all for an approver")
  ExcursionService.Overview overview() {
    return trips.overview();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "proposeExcursion", summary = "Propose a trip")
  ExcursionService.Detail propose(@RequestBody ExcursionService.TripInput in) {
    return trips.save(null, in);
  }

  @GetMapping("/{id}")
  @Operation(operationId = "excursion", summary = "One trip")
  ExcursionService.Detail detail(@PathVariable UUID id) {
    return trips.detail(id);
  }

  @PutMapping("/{id}")
  @Operation(operationId = "saveExcursion", summary = "Change a trip")
  ExcursionService.Detail save(@PathVariable UUID id, @RequestBody ExcursionService.TripInput in) {
    return trips.save(id, in);
  }

  @PostMapping("/{id}/approve")
  @PreAuthorize("hasAuthority('trips:approve')")
  @Operation(operationId = "approveExcursion", summary = "Approve")
  ExcursionService.Detail approve(@PathVariable UUID id) {
    return trips.approve(id);
  }

  @PostMapping("/{id}/close")
  @Operation(operationId = "closeExcursion", summary = "Complete or cancel")
  ExcursionService.Detail close(@PathVariable UUID id, @RequestBody Closing r) {
    return trips.close(id, r.cancelled(), r.note());
  }

  @PostMapping("/{id}/risks")
  @Operation(operationId = "addExcursionRisk", summary = "Add to the risk assessment")
  ExcursionService.Detail risk(@PathVariable UUID id, @RequestBody RiskRequest r) {
    return trips.addRisk(id, r.hazard(), r.level(), r.control());
  }

  @DeleteMapping("/{id}/risks/{riskId}")
  @Operation(operationId = "removeExcursionRisk", summary = "Remove before approval")
  ExcursionService.Detail removeRisk(@PathVariable UUID id, @PathVariable UUID riskId) {
    return trips.removeRisk(id, riskId);
  }

  @PostMapping("/{id}/staff")
  @Operation(operationId = "addExcursionStaff", summary = "Add staff")
  ExcursionService.Detail staff(@PathVariable UUID id, @RequestBody StaffRequest r) {
    return trips.addStaff(id, r.userId(), r.duty());
  }

  @DeleteMapping("/{id}/staff/{userId}")
  @Operation(operationId = "removeExcursionStaff", summary = "Remove staff")
  ExcursionService.Detail removeStaff(@PathVariable UUID id, @PathVariable UUID userId) {
    return trips.removeStaff(id, userId);
  }

  @PostMapping("/{id}/students")
  @Operation(operationId = "inviteExcursion", summary = "Invite a student or a class")
  ExcursionService.Detail invite(@PathVariable UUID id, @RequestBody InviteRequest r) {
    return trips.invite(id, r.studentId(), r.sectionId());
  }

  @DeleteMapping("/{id}/students/{studentId}")
  @Operation(operationId = "uninviteExcursion", summary = "Take off the list")
  ExcursionService.Detail uninvite(@PathVariable UUID id, @PathVariable UUID studentId) {
    return trips.uninvite(id, studentId);
  }

  @PostMapping("/{id}/students/{studentId}/consent")
  @Operation(operationId = "paperExcursionConsent", summary = "Record a signed slip")
  ExcursionService.Detail consent(
      @PathVariable UUID id, @PathVariable UUID studentId, @RequestBody ConsentRequest r) {
    return trips.paperConsent(id, studentId, r.given(), r.signedName());
  }

  @PostMapping("/{id}/bill")
  @PreAuthorize("hasAuthority('fees:manage')")
  @Operation(operationId = "billExcursion", summary = "Add the charge to fees")
  ExcursionService.Detail bill(@PathVariable UUID id, @RequestBody BillRequest r) {
    return trips.bill(id, r.headId());
  }

  @GetMapping("/{id}/pack")
  @Operation(operationId = "excursionPack", summary = "Contacts and medical information")
  ExcursionService.Pack pack(@PathVariable UUID id) {
    return trips.pack(id);
  }

  @PostMapping("/{id}/headcounts")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "excursionHeadcount", summary = "Count who is there")
  ExcursionService.Detail headcount(@PathVariable UUID id, @RequestBody Headcount r) {
    return trips.headcount(id, r.label(), r.present());
  }

  @PostMapping("/{id}/log")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "excursionLog", summary = "Note something that happened")
  ExcursionService.Detail log(@PathVariable UUID id, @RequestBody LogRequest r) {
    return trips.addLog(id, r.note(), r.incident());
  }
}
