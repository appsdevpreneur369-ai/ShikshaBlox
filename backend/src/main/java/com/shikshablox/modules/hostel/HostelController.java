package com.shikshablox.modules.hostel;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for hostel and boarding (M20). */
@RestController
@RequestMapping("/api/admin/v1/hostel")
@PreAuthorize("hasAuthority('hostel:run')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Hostel")
class HostelController {

  private static final String MANAGE = "hasAuthority('hostel:manage')";

  record Roll(UUID hostelId, LocalDate day, String slot, List<HostelService.MarkInput> marks) {}

  record Step(String reply) {}

  record VisitRequest(UUID studentId, String visitor, String relation, String note) {}

  record Text(String body) {}

  record BillRequest(String period, UUID headId) {}

  private final HostelService hostel;

  HostelController(HostelService hostel) {
    this.hostel = hostel;
  }

  @GetMapping
  @Operation(operationId = "hostelHome", summary = "Houses, boarders, outings and visitors")
  HostelService.Home home() {
    return hostel.home();
  }

  @PostMapping("/houses")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addHostel", summary = "Add a hostel")
  HostelService.Home add(@RequestBody HostelService.HouseInput in) {
    return hostel.saveHouse(null, in);
  }

  @PutMapping("/houses/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveHostel", summary = "Change a hostel")
  HostelService.Home save(@PathVariable UUID id, @RequestBody HostelService.HouseInput in) {
    return hostel.saveHouse(id, in);
  }

  @PostMapping("/houses/{id}/rooms")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addHostelRoom", summary = "Add a room")
  HostelService.Home room(@PathVariable UUID id, @RequestBody HostelService.RoomInput in) {
    return hostel.addRoom(id, in);
  }

  @PostMapping("/boarders")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "admitBoarder", summary = "Give a bed")
  HostelService.Home admit(@RequestBody HostelService.StayInput in) {
    return hostel.admit(in);
  }

  @PostMapping("/boarders/{studentId}/leave")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "endBoarding", summary = "The boarder leaves")
  HostelService.Home leave(@PathVariable UUID studentId) {
    return hostel.leave(studentId);
  }

  @GetMapping("/roll-call")
  @Operation(operationId = "hostelRollCall", summary = "A roll call")
  HostelService.RollCall rollCall(
      @RequestParam UUID hostelId,
      @RequestParam String slot,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate day) {
    return hostel.rollCall(hostelId, day, slot);
  }

  @PostMapping("/roll-call")
  @Operation(operationId = "saveHostelRollCall", summary = "Save a roll call")
  HostelService.RollCall saveRollCall(@RequestBody Roll r) {
    return hostel.saveRollCall(r.hostelId(), r.day(), r.slot(), r.marks());
  }

  @PostMapping("/outings")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addOuting", summary = "Record an outing request")
  HostelService.Home outing(@RequestBody HostelService.OutingInput in) {
    return hostel.addOuting(in);
  }

  @PostMapping("/outings/{id}/{step}")
  @Operation(operationId = "moveOuting", summary = "approve, reject, out or back")
  HostelService.Home move(@PathVariable UUID id, @PathVariable String step, @RequestBody Step r) {
    return hostel.move(id, step, r.reply());
  }

  @PostMapping("/visitors")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addBoarderVisitor", summary = "A visitor arrives")
  HostelService.Home visit(@RequestBody VisitRequest r) {
    return hostel.visit(r.studentId(), r.visitor(), r.relation(), r.note());
  }

  @PostMapping("/visitors/{id}/left")
  @Operation(operationId = "boarderVisitorLeft", summary = "A visitor leaves")
  HostelService.Home left(@PathVariable UUID id) {
    return hostel.visitorLeft(id);
  }

  @GetMapping("/boarders/{studentId}/messages")
  @Operation(operationId = "hostelMessages", summary = "Messages with the family")
  List<HostelService.Message> messages(@PathVariable UUID studentId) {
    return hostel.messages(studentId);
  }

  @PostMapping("/boarders/{studentId}/messages")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "sendHostelMessage", summary = "Write to the family")
  List<HostelService.Message> send(@PathVariable UUID studentId, @RequestBody Text r) {
    return hostel.send(studentId, r.body());
  }

  @GetMapping("/dues")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "boardingDues", summary = "A month's boarding charges")
  List<HostelService.Due> dues(@RequestParam String period) {
    return hostel.dues(period);
  }

  @PostMapping("/bill")
  @PreAuthorize("hasAuthority('hostel:manage') and hasAuthority('fees:manage')")
  @Operation(operationId = "billBoarding", summary = "Add the charges to fees")
  List<HostelService.Due> bill(@RequestBody BillRequest r) {
    return hostel.bill(r.period(), r.headId());
  }
}
