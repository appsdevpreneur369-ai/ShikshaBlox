package com.shikshablox.modules.health;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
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

/** Studio API for the health room (M17). Health records are open only to those who care. */
@RestController
@RequestMapping("/api/admin/v1/health")
@PreAuthorize("hasAuthority('health:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Health room")
class HealthController {

  record ConsentRequest(UUID guardianId, String note) {}

  record DoseRequest(UUID visitId, String note) {}

  record ImmunisationRequest(String vaccine, LocalDate givenOn, String note) {}

  private final VisitService visits;
  private final RecordService records;

  HealthController(VisitService visits, RecordService records) {
    this.visits = visits;
    this.records = records;
  }

  @GetMapping("/visits")
  @Operation(operationId = "healthVisits", summary = "Who is in, and a day's visits")
  List<VisitService.Visit> visits(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return visits.day(date);
  }

  @PostMapping("/visits")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "openHealthVisit", summary = "Record an arrival")
  VisitService.Visit arrive(@RequestBody VisitService.VisitInput in) {
    return visits.arrive(in);
  }

  @PostMapping("/visits/{id}/leave")
  @Operation(operationId = "closeHealthVisit", summary = "Record how it ended")
  VisitService.Visit leave(@PathVariable UUID id, @RequestBody VisitService.Closing in) {
    return visits.leave(id, in);
  }

  @PostMapping("/visits/{id}/notify")
  @Operation(operationId = "notifyHealthVisit", summary = "Send parents a short notice")
  VisitService.Told notifyParents(@PathVariable UUID id) {
    return visits.tellParents(id);
  }

  @PostMapping("/visits/{id}/telephoned")
  @Operation(operationId = "telephonedHealthVisit", summary = "Parents were telephoned")
  VisitService.Visit telephoned(@PathVariable UUID id) {
    return visits.toldByPhone(id);
  }

  @GetMapping("/students")
  @Operation(operationId = "healthFindStudent", summary = "Find a student")
  List<RecordService.Pupil> search(@RequestParam String q) {
    return records.search(q);
  }

  @GetMapping("/students/{id}")
  @Operation(operationId = "healthRecord", summary = "A student's health record")
  RecordService.Record record(@PathVariable UUID id) {
    return records.open(id);
  }

  @PutMapping("/students/{id}")
  @Operation(operationId = "saveHealthProfile", summary = "Change the health record")
  RecordService.Record save(@PathVariable UUID id, @RequestBody RecordService.Profile in) {
    return records.saveProfile(id, in);
  }

  @GetMapping("/medicines")
  @Operation(operationId = "healthMedicines", summary = "Medicines current and waiting")
  List<RecordService.Medication> medicines() {
    return records.due();
  }

  @PostMapping("/students/{id}/medicines")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "requestMedicine", summary = "Ask parents to agree to a medicine")
  RecordService.Record request(
      @PathVariable UUID id, @RequestBody RecordService.MedicationInput in) {
    return records.requestMedicine(id, in);
  }

  @PostMapping("/medicines/{id}/written-consent")
  @Operation(operationId = "recordWrittenConsent", summary = "Consent signed on paper")
  RecordService.Record consent(@PathVariable UUID id, @RequestBody ConsentRequest r) {
    return records.writtenConsent(id, r.guardianId(), r.note());
  }

  @PostMapping("/medicines/{id}/stop")
  @Operation(operationId = "stopMedicine", summary = "Stop a medicine")
  RecordService.Record stop(@PathVariable UUID id) {
    return records.stop(id);
  }

  @PostMapping("/medicines/{id}/doses")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "giveDose", summary = "Record a dose")
  RecordService.Record give(@PathVariable UUID id, @RequestBody DoseRequest r) {
    return records.give(id, r.visitId(), r.note());
  }

  @PostMapping("/students/{id}/immunisations")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addImmunisation", summary = "Record an immunisation")
  RecordService.Record immunise(@PathVariable UUID id, @RequestBody ImmunisationRequest r) {
    return records.addImmunisation(id, r.vaccine(), r.givenOn(), r.note());
  }

  @DeleteMapping("/immunisations/{id}")
  @Operation(operationId = "removeImmunisation", summary = "Remove a wrong entry")
  RecordService.Record removeImmunisation(@PathVariable UUID id) {
    return records.removeImmunisation(id);
  }

  @PostMapping("/students/{id}/checks")
  @Operation(operationId = "saveHealthCheck", summary = "Record a health check")
  RecordService.Record check(@PathVariable UUID id, @RequestBody RecordService.CheckInput in) {
    return records.saveCheck(id, in);
  }
}
