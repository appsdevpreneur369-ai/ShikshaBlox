package com.shikshablox.modules.alumni;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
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

/** Studio API for alumni (M25). */
@RestController
@RequestMapping("/api/admin/v1/alumni")
@PreAuthorize("hasAuthority('alumni:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Alumni")
class AlumniController {

  record Decision(boolean verify) {}

  record Pairing(UUID alumId, UUID studentId, String topic) {}

  record Note(String note) {}

  private final AlumniService alumni;

  AlumniController(AlumniService alumni) {
    this.alumni = alumni;
  }

  @GetMapping
  @Operation(operationId = "alumni", summary = "People, events, mentoring and gifts")
  AlumniService.Home home() {
    return alumni.home();
  }

  @PostMapping("/people")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addAlumnus", summary = "Add a person")
  AlumniService.Home add(@RequestBody AlumniService.AlumInput in) {
    return alumni.add(in);
  }

  @PostMapping("/people/import-leavers")
  @Operation(operationId = "importAlumni", summary = "Bring in former students")
  AlumniService.Home importLeavers() {
    return alumni.importLeavers();
  }

  @PostMapping("/people/{id}/decide")
  @Operation(operationId = "verifyAlumnus", summary = "Verify or reject a registration")
  AlumniService.Home decide(@PathVariable UUID id, @RequestBody Decision r) {
    return alumni.decide(id, r.verify());
  }

  @DeleteMapping("/people/{id}")
  @Operation(operationId = "removeAlumnus", summary = "Erase a person's record")
  AlumniService.Home remove(@PathVariable UUID id) {
    return alumni.remove(id);
  }

  @GetMapping("/contacts.csv")
  @Operation(operationId = "alumniContacts", summary = "People who agreed to be contacted")
  Map<String, String> contacts() {
    return Map.of("csv", alumni.contacts());
  }

  @PostMapping("/events")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addAlumniEvent", summary = "Add an event")
  AlumniService.Home addEvent(@RequestBody AlumniService.EventInput in) {
    return alumni.saveEvent(null, in);
  }

  @PutMapping("/events/{id}")
  @Operation(operationId = "saveAlumniEvent", summary = "Change an event")
  AlumniService.Home saveEvent(@PathVariable UUID id, @RequestBody AlumniService.EventInput in) {
    return alumni.saveEvent(id, in);
  }

  @GetMapping("/events/{id}/replies")
  @Operation(operationId = "alumniReplies", summary = "Who is coming")
  List<AlumniService.Reply> replies(@PathVariable UUID id) {
    return alumni.replies(id);
  }

  @PostMapping("/mentoring")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "startMentoring", summary = "Pair an alumnus with a student")
  AlumniService.Home pair(@RequestBody Pairing r) {
    return alumni.pair(r.alumId(), r.studentId(), r.topic());
  }

  @PostMapping("/mentoring/{id}/end")
  @Operation(operationId = "endMentoring", summary = "End a pairing")
  AlumniService.Home end(@PathVariable UUID id, @RequestBody Note r) {
    return alumni.endMentoring(id, r.note());
  }

  @PostMapping("/gifts")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "recordGift", summary = "Record a gift or pledge")
  AlumniService.Home gift(@RequestBody AlumniService.GiftInput in) {
    return alumni.addGift(in);
  }

  @PostMapping("/gifts/{id}/{step}")
  @Operation(operationId = "moveGift", summary = "received or cancel")
  AlumniService.Home move(@PathVariable UUID id, @PathVariable String step) {
    return alumni.moveGift(id, step);
  }
}
