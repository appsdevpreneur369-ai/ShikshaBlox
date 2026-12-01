package com.shikshablox.modules.gate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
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

/**
 * The gate (M15). Guards operate it; the office decides requests, the watch list, incidents and
 * headcounts; teachers can mark a headcount; any staff member can expect a visitor.
 */
@RestController
@RequestMapping("/api/admin/v1")
@SecurityRequirement(name = "bearer")
@Tag(name = "Gate safety")
class GateController {

  private static final String OPERATE = "hasAuthority('gate:operate')";
  private static final String MANAGE = "hasAuthority('gate:manage')";
  private static final String COUNT = "hasAnyAuthority('gate:operate', 'attendance:mark')";
  private static final String SELF = "hasAuthority('staff:self')";

  record CloseRequest(boolean denied, String note) {}

  record DecisionRequest(boolean approve, String note) {}

  record NoteRequest(String note, boolean close) {}

  record StartRequest(String kind) {}

  record MarksRequest(List<SafetyService.Mark> marks) {}

  record EndRequest(String note) {}

  private final VisitorService visitors;
  private final ReleaseService releases;
  private final SafetyService safety;

  GateController(VisitorService visitors, ReleaseService releases, SafetyService safety) {
    this.visitors = visitors;
    this.releases = releases;
    this.safety = safety;
  }

  private static boolean manager(Authentication who) {
    return who.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("gate:manage"));
  }

  // ---- visitors

  @GetMapping("/gate/visitors")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "gateToday", summary = "Visitors expected, inside and gone")
  VisitorService.Gate today() {
    return visitors.today();
  }

  @PostMapping("/gate/visitors")
  @PreAuthorize(OPERATE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "registerVisitor", summary = "Register a visitor")
  VisitorService.Visit register(@RequestBody VisitorService.VisitInput in) {
    return visitors.register(in);
  }

  @GetMapping("/gate/visitors/{id}")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "getVisitorPass", summary = "A visitor pass")
  VisitorService.Visit get(@PathVariable UUID id) {
    return visitors.get(id);
  }

  @GetMapping("/gate/visitors/code/{code}")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "findVisitorByCode", summary = "Find a pass by its code")
  VisitorService.Visit byCode(@PathVariable String code) {
    return visitors.byCode(code);
  }

  @PostMapping("/gate/visitors/{id}/check-in")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "checkInVisitor", summary = "Let a visitor in")
  VisitorService.Visit checkIn(
      @PathVariable UUID id, @RequestBody VisitorService.Arrival in, Authentication who) {
    return visitors.checkIn(id, in, manager(who));
  }

  @PostMapping("/gate/visitors/{id}/check-out")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "gateCheckOutVisitor", summary = "Record a visitor leaving")
  VisitorService.Visit checkOut(@PathVariable UUID id) {
    return visitors.checkOut(id);
  }

  @PostMapping("/gate/visitors/{id}/close")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "closeVisitorPass", summary = "Turn away or cancel")
  VisitorService.Visit close(@PathVariable UUID id, @RequestBody CloseRequest r) {
    return visitors.close(id, r.denied(), r.note());
  }

  @GetMapping("/gate/watch-list")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "listWatch", summary = "The watch list")
  List<VisitorService.Watch> watch() {
    return visitors.watch();
  }

  @PostMapping("/gate/watch-list")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addWatch", summary = "Add to the watch list")
  List<VisitorService.Watch> addWatch(@RequestBody VisitorService.WatchInput in) {
    return visitors.saveWatch(null, in);
  }

  @PutMapping("/gate/watch-list/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "updateWatch", summary = "Change a watch list entry")
  List<VisitorService.Watch> updateWatch(
      @PathVariable UUID id, @RequestBody VisitorService.WatchInput in) {
    return visitors.saveWatch(id, in);
  }

  @DeleteMapping("/gate/watch-list/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "deleteWatch", summary = "Remove from the watch list")
  List<VisitorService.Watch> deleteWatch(@PathVariable UUID id) {
    return visitors.deleteWatch(id);
  }

  @GetMapping("/my-visitors")
  @PreAuthorize(SELF)
  @Operation(operationId = "myVisitors", summary = "Visitors I am expecting")
  List<VisitorService.Visit> mine() {
    return visitors.mine();
  }

  @PostMapping("/my-visitors")
  @PreAuthorize(SELF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "expectVisitor", summary = "Expect a visitor")
  List<VisitorService.Visit> expect(@RequestBody VisitorService.VisitInput in) {
    return visitors.expect(in);
  }

  @DeleteMapping("/my-visitors/{id}")
  @PreAuthorize(SELF)
  @Operation(operationId = "withdrawMyVisitor", summary = "Cancel my visitor's pass")
  List<VisitorService.Visit> withdraw(@PathVariable UUID id) {
    return visitors.withdraw(id);
  }

  @GetMapping("/gate/hosts")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "gateHosts", summary = "Staff who can be visited")
  List<VisitorService.Host> hosts() {
    return visitors.hosts();
  }

  // ---- collecting children

  @GetMapping("/gate/students")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "gateFindStudent", summary = "Find a child")
  List<ReleaseService.Pupil> students(@RequestParam String q) {
    return releases.search(q);
  }

  @GetMapping("/gate/students/{id}")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "gateCheckStudent", summary = "Who may collect a child")
  ReleaseService.Check check(@PathVariable UUID id, Authentication who) {
    return releases.check(id, manager(who));
  }

  @PostMapping("/gate/students/{id}/collectors")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addCollector", summary = "Authorise another adult")
  ReleaseService.Check addCollector(
      @PathVariable UUID id, @RequestBody ReleaseService.CollectorInput in, Authentication who) {
    return releases.addCollector(id, in, manager(who));
  }

  @DeleteMapping("/gate/collectors/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "removeCollector", summary = "Withdraw an authorisation")
  ReleaseService.Check removeCollector(@PathVariable UUID id, Authentication who) {
    return releases.removeCollector(id, manager(who));
  }

  @GetMapping("/gate/releases")
  @PreAuthorize(OPERATE)
  @Operation(operationId = "listReleases", summary = "Collections today and waiting")
  List<ReleaseService.Release> releases(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      Authentication who) {
    return releases.list(date, manager(who));
  }

  @PostMapping("/gate/releases")
  @PreAuthorize(OPERATE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "releaseChild", summary = "Hand a child over")
  ReleaseService.Release release(@RequestBody ReleaseService.ReleaseInput in, Authentication who) {
    return releases.release(in, manager(who));
  }

  @PostMapping("/gate/collections")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "arrangeCollection", summary = "Arrange an early collection")
  ReleaseService.Release arrange(@RequestBody ReleaseService.RequestInput in) {
    return releases.arrange(in);
  }

  @PostMapping("/gate/collections/{id}/decision")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "decideCollection", summary = "Approve or refuse a request")
  ReleaseService.Release decide(@PathVariable UUID id, @RequestBody DecisionRequest r) {
    return releases.decide(id, r.approve(), r.note());
  }

  @PostMapping("/gate/collections/{id}/cancel")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "cancelCollection", summary = "Cancel an arrangement")
  ReleaseService.Release cancel(@PathVariable UUID id) {
    return releases.cancel(id);
  }

  // ---- incidents and headcount

  @PostMapping("/gate/incidents")
  @PreAuthorize(COUNT)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "reportIncident", summary = "Report an incident")
  Map<String, UUID> report(@RequestBody SafetyService.IncidentInput in) {
    return Map.of("id", safety.report(in));
  }

  @GetMapping("/gate/incidents")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "listIncidents", summary = "The incident log")
  List<SafetyService.Incident> incidents(@RequestParam(required = false) String status) {
    return safety.incidents(status);
  }

  @PostMapping("/gate/incidents/{id}/notes")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "followUpIncident", summary = "Add a note or close")
  List<SafetyService.Incident> followUp(@PathVariable UUID id, @RequestBody NoteRequest r) {
    safety.followUp(id, r.note(), r.close());
    return safety.incidents(null);
  }

  /** Empty (no content) when no headcount is running. */
  @GetMapping("/gate/muster")
  @PreAuthorize(COUNT)
  @Operation(operationId = "currentMuster", summary = "The headcount in progress")
  Map<String, Object> muster() {
    SafetyService.Muster m = safety.current();
    return m == null ? Map.of() : Map.of("muster", m);
  }

  @PostMapping("/gate/muster")
  @PreAuthorize(OPERATE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "startMuster", summary = "Start a headcount")
  SafetyService.Muster start(@RequestBody StartRequest r) {
    return safety.start(r.kind());
  }

  @PostMapping("/gate/muster/{id}/marks")
  @PreAuthorize(COUNT)
  @Operation(operationId = "markMuster", summary = "Mark people safe or missing")
  SafetyService.Muster mark(@PathVariable UUID id, @RequestBody MarksRequest r) {
    return safety.mark(id, r.marks());
  }

  @PostMapping("/gate/muster/{id}/end")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "endMuster", summary = "End the headcount")
  SafetyService.Muster end(@PathVariable UUID id, @RequestBody EndRequest r) {
    return safety.end(id, r.note());
  }
}
