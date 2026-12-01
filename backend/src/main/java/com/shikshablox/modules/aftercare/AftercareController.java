package com.shikshablox.modules.aftercare;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.LocalTime;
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

/** Studio API for after-school programmes and day-care (M36). */
@RestController
@RequestMapping("/api/admin/v1/aftercare")
@PreAuthorize("hasAuthority('aftercare:run')")
@SecurityRequirement(name = "bearer")
@Tag(name = "After school and day-care")
class AftercareController {

  private static final String MANAGE = "hasAuthority('aftercare:manage')";

  record BookingRequest(UUID studentId) {}

  record Arrival(UUID studentId, LocalTime at) {}

  record Collection(UUID studentId, LocalTime at, String collectedBy) {}

  record BillRequest(UUID headId, String period) {}

  private final AftercareService care;

  AftercareController(AftercareService care) {
    this.care = care;
  }

  @GetMapping
  @Operation(operationId = "carePrograms", summary = "Programmes")
  AftercareService.Overview overview() {
    return care.overview();
  }

  @PostMapping("/programs")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addCareProgram", summary = "Add a programme")
  AftercareService.Detail add(@RequestBody AftercareService.ProgramInput in) {
    return care.save(null, in);
  }

  @PutMapping("/programs/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveCareProgram", summary = "Change a programme")
  AftercareService.Detail save(
      @PathVariable UUID id, @RequestBody AftercareService.ProgramInput in) {
    return care.save(id, in);
  }

  @GetMapping("/programs/{id}")
  @Operation(operationId = "careProgram", summary = "Places and a day's register")
  AftercareService.Detail detail(
      @PathVariable UUID id,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate day) {
    return care.detail(id, day);
  }

  @PostMapping("/programs/{id}/bookings")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "bookCarePlace", summary = "Add a student")
  AftercareService.Detail book(@PathVariable UUID id, @RequestBody BookingRequest r) {
    return care.add(id, r.studentId());
  }

  @DeleteMapping("/programs/{id}/bookings/{studentId}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "cancelCarePlace", summary = "Give up a place")
  AftercareService.Detail cancel(@PathVariable UUID id, @PathVariable UUID studentId) {
    return care.remove(id, studentId);
  }

  @PostMapping("/programs/{id}/draw")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "drawCarePlaces", summary = "Draw places by lot")
  AftercareService.Detail draw(@PathVariable UUID id) {
    return care.draw(id);
  }

  @PostMapping("/programs/{id}/arrivals")
  @Operation(operationId = "careArrival", summary = "Check a child in")
  AftercareService.Detail arrive(@PathVariable UUID id, @RequestBody Arrival r) {
    return care.arrive(id, r.studentId(), r.at());
  }

  @PostMapping("/programs/{id}/collections")
  @Operation(operationId = "careCollection", summary = "A child is collected")
  AftercareService.Detail collect(@PathVariable UUID id, @RequestBody Collection r) {
    return care.leave(id, r.studentId(), r.at(), r.collectedBy());
  }

  @GetMapping("/programs/{id}/dues")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "careDues", summary = "What is to be charged")
  List<AftercareService.Due> dues(
      @PathVariable UUID id, @RequestParam(required = false) String period) {
    return care.dues(id, period);
  }

  @PostMapping("/programs/{id}/bill")
  @PreAuthorize("hasAuthority('aftercare:manage') and hasAuthority('fees:manage')")
  @Operation(operationId = "billCare", summary = "Add the charges to fees")
  List<AftercareService.Due> bill(@PathVariable UUID id, @RequestBody BillRequest r) {
    return care.bill(id, r.headId(), r.period());
  }
}
