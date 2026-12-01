package com.shikshablox.modules.safeguarding;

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

/**
 * Studio API for safeguarding (M34). Every staff member may report; the service decides who may
 * open anything, from the appointed team and per-case grants rather than from a role.
 */
@RestController
@RequestMapping("/api/admin/v1/safeguarding")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Safeguarding")
class SafeguardingController {

  record GrantRequest(UUID userId, String reason, Integer days) {}

  record Reason(String reason) {}

  record Appointment(UUID userId, String duty) {}

  record PolicyRequest(String title, String body) {}

  record Ack(int version) {}

  private final SafeguardingService safeguarding;

  SafeguardingController(SafeguardingService safeguarding) {
    this.safeguarding = safeguarding;
  }

  @GetMapping("/home")
  @Operation(operationId = "safeguardingHome", summary = "Contacts, my reports and the policy")
  SafeguardingService.Home home() {
    return safeguarding.home();
  }

  @PostMapping("/concerns")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "reportConcern", summary = "Report a concern about a child")
  SafeguardingService.Home report(@RequestBody SafeguardingService.ConcernInput in) {
    return safeguarding.report(in);
  }

  @GetMapping("/cases")
  @Operation(operationId = "safeguardingCases", summary = "The cases I may open")
  List<SafeguardingService.CaseRow> cases() {
    return safeguarding.cases();
  }

  @GetMapping("/cases/{id}")
  @Operation(operationId = "safeguardingCase", summary = "Open a case (recorded)")
  SafeguardingService.Case open(@PathVariable UUID id) {
    return safeguarding.open(id);
  }

  @PutMapping("/cases/{id}")
  @Operation(operationId = "changeSafeguardingCase", summary = "Status, urgency and owner")
  SafeguardingService.Case update(
      @PathVariable UUID id, @RequestBody SafeguardingService.CaseUpdate in) {
    return safeguarding.update(id, in);
  }

  @PostMapping("/cases/{id}/entries")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addSafeguardingEntry", summary = "Add to the chronology")
  SafeguardingService.Case addEntry(
      @PathVariable UUID id, @RequestBody SafeguardingService.EntryInput in) {
    return safeguarding.addEntry(id, in);
  }

  @PostMapping("/cases/{id}/entries/{entryId}/done")
  @Operation(operationId = "completeSafeguardingAction", summary = "An action is done")
  SafeguardingService.Case done(@PathVariable UUID id, @PathVariable UUID entryId) {
    return safeguarding.done(id, entryId);
  }

  @PostMapping("/cases/{id}/access")
  @Operation(operationId = "grantSafeguardingAccess", summary = "Let a named person open a case")
  SafeguardingService.Case grant(@PathVariable UUID id, @RequestBody GrantRequest r) {
    return safeguarding.grant(id, r.userId(), r.reason(), r.days());
  }

  @DeleteMapping("/cases/{id}/access/{userId}")
  @Operation(operationId = "endSafeguardingAccess", summary = "End a person's access")
  SafeguardingService.Case revoke(@PathVariable UUID id, @PathVariable UUID userId) {
    return safeguarding.revoke(id, userId);
  }

  @GetMapping("/register")
  @Operation(operationId = "safeguardingRegister", summary = "Case numbers only, for the head")
  List<SafeguardingService.Register> register() {
    return safeguarding.register();
  }

  @PostMapping("/cases/{id}/emergency-access")
  @Operation(operationId = "emergencySafeguardingAccess", summary = "One hour, with a reason")
  SafeguardingService.Case emergency(@PathVariable UUID id, @RequestBody Reason r) {
    return safeguarding.emergency(id, r.reason());
  }

  @GetMapping("/people")
  @Operation(operationId = "safeguardingPeople", summary = "Staff and their duties")
  List<SafeguardingService.Person> people() {
    return safeguarding.staffUsers();
  }

  @PostMapping("/team")
  @Operation(operationId = "appointSafeguarding", summary = "Appoint to the team")
  List<SafeguardingService.Person> appoint(@RequestBody Appointment r) {
    return safeguarding.appoint(r.userId(), r.duty());
  }

  @DeleteMapping("/team/{userId}")
  @Operation(operationId = "removeSafeguarding", summary = "Remove from the team")
  List<SafeguardingService.Person> remove(@PathVariable UUID userId) {
    return safeguarding.remove(userId);
  }

  @PostMapping("/policy")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "publishSafeguardingPolicy", summary = "Publish a new policy version")
  SafeguardingService.Home publish(@RequestBody PolicyRequest r) {
    return safeguarding.publishPolicy(r.title(), r.body());
  }

  @PostMapping("/policy/acknowledge")
  @Operation(operationId = "acknowledgeSafeguardingPolicy", summary = "I have read it")
  SafeguardingService.Home acknowledge(@RequestBody Ack r) {
    return safeguarding.acknowledge(r.version());
  }

  @GetMapping("/policy/acknowledgements")
  @Operation(operationId = "safeguardingAcknowledgements", summary = "Who has read the policy")
  List<SafeguardingService.Acknowledgement> acknowledgements() {
    return safeguarding.acknowledgements();
  }
}
