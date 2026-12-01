package com.shikshablox.modules.facilities;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for facilities (M41): everyone reports and books; the manager runs the work. */
@RestController
@RequestMapping("/api/admin/v1/facilities")
@PreAuthorize("hasAuthority('facilities:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Facilities")
class FacilityController {

  private static final String STAFF = "hasAuthority('staff:self')";

  record Step(String reply) {}

  private final FacilityService facilities;

  FacilityController(FacilityService facilities) {
    this.facilities = facilities;
  }

  @GetMapping
  @PreAuthorize(STAFF)
  @Operation(operationId = "facilitiesHome", summary = "My requests, spaces and bookings")
  FacilityService.Home home() {
    return facilities.home();
  }

  @PostMapping("/requests")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "reportRepair", summary = "Report something broken")
  FacilityService.Home report(@RequestBody FacilityService.TicketInput in) {
    return facilities.report(in);
  }

  @PostMapping("/bookings")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "bookSpace", summary = "Book a space")
  FacilityService.Home book(@RequestBody FacilityService.BookingInput in) {
    return facilities.book(in);
  }

  @PostMapping("/bookings/{id}/{step}")
  @PreAuthorize(STAFF)
  @Operation(operationId = "decideBooking", summary = "approve, reject or cancel")
  FacilityService.Home decide(
      @PathVariable UUID id, @PathVariable String step, @RequestBody Step r) {
    return facilities.decide(id, step, r.reply());
  }

  @GetMapping("/work")
  @Operation(operationId = "facilityWork", summary = "All requests and inspections")
  FacilityService.Work work() {
    return facilities.work();
  }

  @PutMapping("/requests/{id}")
  @Operation(operationId = "updateRepair", summary = "Assign, progress or close")
  FacilityService.Work update(@PathVariable UUID id, @RequestBody FacilityService.TicketUpdate in) {
    return facilities.update(id, in);
  }

  @PostMapping("/spaces")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addSpace", summary = "Add a bookable space")
  FacilityService.Home addSpace(@RequestBody FacilityService.SpaceInput in) {
    return facilities.saveSpace(null, in);
  }

  @PutMapping("/spaces/{id}")
  @Operation(operationId = "saveSpace", summary = "Change a space")
  FacilityService.Home saveSpace(
      @PathVariable UUID id, @RequestBody FacilityService.SpaceInput in) {
    return facilities.saveSpace(id, in);
  }

  @PostMapping("/inspections")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addInspection", summary = "Plan an inspection")
  FacilityService.Work addCheck(@RequestBody FacilityService.CheckInput in) {
    return facilities.saveCheck(null, in);
  }

  @PutMapping("/inspections/{id}")
  @Operation(operationId = "saveInspection", summary = "Change an inspection")
  FacilityService.Work saveCheck(
      @PathVariable UUID id, @RequestBody FacilityService.CheckInput in) {
    return facilities.saveCheck(id, in);
  }

  @GetMapping("/inspections/{id}")
  @Operation(operationId = "inspection", summary = "An inspection and its records")
  FacilityService.CheckDetail check(@PathVariable UUID id) {
    return facilities.check(id);
  }

  @PostMapping("/inspections/{id}/records")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "recordInspection", summary = "Record an inspection")
  FacilityService.CheckDetail inspect(
      @PathVariable UUID id, @RequestBody FacilityService.Inspection in) {
    return facilities.inspect(id, in);
  }
}
