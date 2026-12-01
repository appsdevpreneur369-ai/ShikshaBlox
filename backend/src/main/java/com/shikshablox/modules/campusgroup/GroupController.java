package com.shikshablox.modules.campusgroup;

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

/** Studio API for a group of schools (M30). */
@RestController
@RequestMapping("/api/admin/v1/group")
@PreAuthorize("hasAuthority('group:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "School group")
class GroupController {

  record Name(String name) {}

  record Code(String code) {}

  record Answer(boolean accept, boolean students, boolean attendance, boolean fees) {}

  record PolicyInput(String title, String body) {}

  record Note(String note) {}

  record Offer(UUID studentId, UUID toOrganization) {}

  record Response(boolean accept, UUID sectionId, String reply) {}

  private final GroupService group;

  GroupController(GroupService group) {
    this.group = group;
  }

  @GetMapping
  @Operation(operationId = "schoolGroup", summary = "The group, memberships and transfers")
  GroupService.Home home() {
    return group.home();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createGroup", summary = "Start a group as its lead")
  GroupService.Home create(@RequestBody Name r) {
    return group.create(r.name());
  }

  @PostMapping("/invitations")
  @Operation(operationId = "inviteSchool", summary = "Invite a school by its code")
  GroupService.Home invite(@RequestBody Code r) {
    return group.invite(r.code());
  }

  @DeleteMapping("/members/{id}")
  @Operation(operationId = "removeGroupMember", summary = "Remove a school")
  GroupService.Home remove(@PathVariable UUID id) {
    return group.removeMember(id);
  }

  @PostMapping("/memberships/{id}")
  @Operation(operationId = "answerInvitation", summary = "Join, change sharing or leave")
  GroupService.Home answer(@PathVariable UUID id, @RequestBody Answer r) {
    return group.answer(id, r.accept(), r.students(), r.attendance(), r.fees());
  }

  @GetMapping("/report")
  @Operation(operationId = "groupReport", summary = "Shared totals by school")
  List<GroupService.Row> report() {
    return group.report();
  }

  @PostMapping("/policies")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "publishGroupPolicy", summary = "Publish a group policy")
  GroupService.Home publish(@RequestBody PolicyInput r) {
    return group.publish(null, r.title(), r.body());
  }

  @PutMapping("/policies/{id}")
  @Operation(operationId = "reviseGroupPolicy", summary = "Publish a new version")
  GroupService.Home revise(@PathVariable UUID id, @RequestBody PolicyInput r) {
    return group.publish(id, r.title(), r.body());
  }

  @PostMapping("/policies/{id}/adopt")
  @Operation(operationId = "adoptGroupPolicy", summary = "Adopt, with a local note")
  GroupService.Home adopt(@PathVariable UUID id, @RequestBody Note r) {
    return group.adopt(id, r.note());
  }

  @PostMapping("/transfers")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "offerTransfer", summary = "Offer a student to another campus")
  GroupService.Home offer(@RequestBody Offer r) {
    return group.offer(r.studentId(), r.toOrganization());
  }

  @PostMapping("/transfers/{id}/withdraw")
  @Operation(operationId = "withdrawTransfer", summary = "Take back an offer")
  GroupService.Home withdraw(@PathVariable UUID id) {
    return group.withdrawOffer(id);
  }

  @PostMapping("/transfers/{id}/respond")
  @Operation(operationId = "respondTransfer", summary = "Accept or decline")
  GroupService.Home respond(@PathVariable UUID id, @RequestBody Response r) {
    return group.respond(id, r.accept(), r.sectionId(), r.reply());
  }
}
