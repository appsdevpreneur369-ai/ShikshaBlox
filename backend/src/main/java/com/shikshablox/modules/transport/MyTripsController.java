package com.shikshablox.modules.transport;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The driver's and attendant's phone screen (M14): only their own routes. */
@RestController
@RequestMapping("/api/admin/v1/my-trips")
@PreAuthorize("hasAuthority('transport:ride')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My trips")
class MyTripsController {

  record StartRequest(UUID routeId, String direction, String overrideReason) {}

  record MarksRequest(List<TripService.Mark> marks) {}

  record RiderRequest(UUID studentId) {}

  record DelayRequest(Integer minutes) {}

  record EndRequest(boolean checkedEmpty) {}

  private final TripService trips;

  MyTripsController(TripService trips) {
    this.trips = trips;
  }

  private static boolean manager(Authentication who) {
    return who.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("transport:manage"));
  }

  @GetMapping
  @Operation(operationId = "myTransportRoutes", summary = "My routes today")
  List<TripService.MyRoute> routes(Authentication who) {
    return trips.myRoutes(manager(who));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "startTrip", summary = "Start a trip")
  TripService.Trip start(@RequestBody StartRequest r, Authentication who) {
    return trips.start(r.routeId(), r.direction(), r.overrideReason(), manager(who));
  }

  @GetMapping("/{id}")
  @Operation(operationId = "getTrip", summary = "A trip and its children")
  TripService.Trip get(@PathVariable UUID id, Authentication who) {
    return trips.get(id, manager(who));
  }

  @PostMapping("/{id}/marks")
  @Operation(operationId = "markRiders", summary = "Boarded, got off or not travelling")
  TripService.Trip mark(@PathVariable UUID id, @RequestBody MarksRequest r, Authentication who) {
    return trips.mark(id, r.marks(), manager(who));
  }

  @GetMapping("/{id}/search")
  @Operation(operationId = "findUnlistedChild", summary = "Find a child who is not listed")
  List<TripService.Found> search(
      @PathVariable UUID id, @RequestParam String q, Authentication who) {
    return trips.search(id, q, manager(who));
  }

  @PostMapping("/{id}/riders")
  @Operation(operationId = "addUnlistedChild", summary = "Board a child who is not listed")
  TripService.Trip add(@PathVariable UUID id, @RequestBody RiderRequest r, Authentication who) {
    return trips.addRider(id, r.studentId(), manager(who));
  }

  @PostMapping("/{id}/delay")
  @Operation(operationId = "reportDelay", summary = "Tell families the bus is late")
  TripService.Trip delay(@PathVariable UUID id, @RequestBody DelayRequest r, Authentication who) {
    return trips.delay(id, r.minutes(), manager(who));
  }

  @PostMapping("/{id}/end")
  @Operation(operationId = "endTrip", summary = "End the trip")
  TripService.Trip end(@PathVariable UUID id, @RequestBody EndRequest r, Authentication who) {
    return trips.end(id, r.checkedEmpty(), manager(who));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "cancelTrip", summary = "Remove a trip started by mistake")
  void cancel(@PathVariable UUID id, Authentication who) {
    trips.cancel(id, manager(who));
  }
}
