package com.shikshablox.modules.transport;

import com.shikshablox.modules.fees.FeeService;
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

/** Studio API for the transport office (M14). Route fees need the fees permission. */
@RestController
@RequestMapping("/api/admin/v1/transport")
@PreAuthorize("hasAuthority('transport:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Transport")
class TransportController {

  private static final String BILLING = "hasAuthority('fees:manage')";

  record EndRequest(LocalDate on) {}

  record RaiseRequest(String period, UUID headId, LocalDate dueDate, UUID routeId) {}

  private final FleetService fleet;
  private final SeatService seats;
  private final TripService trips;

  TransportController(FleetService fleet, SeatService seats, TripService trips) {
    this.fleet = fleet;
    this.seats = seats;
    this.trips = trips;
  }

  @GetMapping("/overview")
  @Operation(operationId = "transportOverview", summary = "Fleet, routes and what needs attention")
  FleetService.Overview overview() {
    return fleet.overview();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveTransportSettings", summary = "Alerts and one-way share")
  FleetService.Overview settings(@RequestBody FleetService.SettingsView in) {
    return fleet.saveSettings(in);
  }

  @PostMapping("/vehicles")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addVehicle", summary = "Add a vehicle")
  FleetService.Overview addVehicle(@RequestBody FleetService.VehicleInput in) {
    return fleet.saveVehicle(null, in);
  }

  @PutMapping("/vehicles/{id}")
  @Operation(operationId = "updateVehicle", summary = "Change a vehicle")
  FleetService.Overview updateVehicle(
      @PathVariable UUID id, @RequestBody FleetService.VehicleInput in) {
    return fleet.saveVehicle(id, in);
  }

  @DeleteMapping("/vehicles/{id}")
  @Operation(operationId = "deleteVehicle", summary = "Remove a vehicle")
  FleetService.Overview deleteVehicle(@PathVariable UUID id) {
    return fleet.deleteVehicle(id);
  }

  @PostMapping("/crew")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addCrew", summary = "Add a driver or attendant")
  FleetService.Overview addCrew(@RequestBody FleetService.CrewInput in) {
    return fleet.saveCrew(null, in);
  }

  @PutMapping("/crew/{id}")
  @Operation(operationId = "updateCrew", summary = "Change a driver or attendant")
  FleetService.Overview updateCrew(@PathVariable UUID id, @RequestBody FleetService.CrewInput in) {
    return fleet.saveCrew(id, in);
  }

  @DeleteMapping("/crew/{id}")
  @Operation(operationId = "deleteCrew", summary = "Remove a driver or attendant")
  FleetService.Overview deleteCrew(@PathVariable UUID id) {
    return fleet.deleteCrew(id);
  }

  @PostMapping("/routes")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addTransportRoute", summary = "Add a route")
  FleetService.Overview addRoute(@RequestBody FleetService.RouteInput in) {
    return fleet.saveRoute(null, in);
  }

  @PutMapping("/routes/{id}")
  @Operation(operationId = "updateTransportRoute", summary = "Change a route")
  FleetService.Overview updateRoute(
      @PathVariable UUID id, @RequestBody FleetService.RouteInput in) {
    return fleet.saveRoute(id, in);
  }

  @DeleteMapping("/routes/{id}")
  @Operation(operationId = "deleteTransportRoute", summary = "Delete a route")
  FleetService.Overview deleteRoute(
      @PathVariable UUID id,
      @RequestParam(required = false) String confirm,
      org.springframework.security.core.Authentication who) {
    return fleet.deleteRoute(
        id,
        confirm,
        who.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("school:manage")));
  }

  @PostMapping("/routes/{id}/stops")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addTransportStop", summary = "Add a stop")
  FleetService.Overview addStop(@PathVariable UUID id, @RequestBody FleetService.StopInput in) {
    return fleet.saveStop(id, null, in);
  }

  @PutMapping("/routes/{id}/stops/{stopId}")
  @Operation(operationId = "updateTransportStop", summary = "Change a stop")
  FleetService.Overview updateStop(
      @PathVariable UUID id, @PathVariable UUID stopId, @RequestBody FleetService.StopInput in) {
    return fleet.saveStop(id, stopId, in);
  }

  @DeleteMapping("/stops/{id}")
  @Operation(operationId = "deleteTransportStop", summary = "Delete an unused stop")
  FleetService.Overview deleteStop(@PathVariable UUID id) {
    return fleet.deleteStop(id);
  }

  // ---- seats

  @GetMapping("/seats")
  @Operation(operationId = "listTransportSeats", summary = "Children with a seat")
  List<SeatService.Seat> seatList(@RequestParam(required = false) UUID routeId) {
    return seats.seats(routeId);
  }

  @GetMapping("/students")
  @Operation(operationId = "searchTransportStudents", summary = "Find a student")
  List<SeatService.Pupil> search(@RequestParam String q) {
    return seats.search(q);
  }

  @PostMapping("/seats")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "giveTransportSeat", summary = "Give a child a seat")
  List<SeatService.Seat> assign(@RequestBody SeatService.SeatInput in) {
    return seats.assign(in);
  }

  @PostMapping("/seats/{id}/end")
  @Operation(operationId = "endTransportSeat", summary = "End a seat")
  List<SeatService.Seat> end(@PathVariable UUID id, @RequestBody EndRequest r) {
    return seats.end(id, r.on());
  }

  // ---- trips

  @GetMapping("/trips")
  @Operation(operationId = "listTransportTrips", summary = "A day's trips")
  List<TripService.Summary> day(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return trips.day(date);
  }

  // ---- route fees

  @GetMapping("/billing")
  @PreAuthorize(BILLING)
  @Operation(operationId = "transportBilling", summary = "Route fees for a period")
  SeatService.Billing billing(
      @RequestParam String period, @RequestParam(required = false) UUID routeId) {
    return seats.billing(period, routeId);
  }

  @GetMapping("/billing/heads")
  @PreAuthorize(BILLING)
  @Operation(operationId = "transportFeeHeads", summary = "Fee heads")
  List<FeeService.Head> heads() {
    return seats.feeHeads();
  }

  @PostMapping("/billing")
  @PreAuthorize(BILLING)
  @Operation(operationId = "raiseTransportFees", summary = "Raise route fees in Fees")
  SeatService.Raised raise(@RequestBody RaiseRequest r) {
    return seats.raise(r.period(), r.headId(), r.dueDate(), r.routeId());
  }
}
