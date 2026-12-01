package com.shikshablox.modules.behaviour;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

/** Studio API for behaviour and pastoral care (M33). */
@RestController
@RequestMapping("/api/admin/v1/behaviour")
@PreAuthorize("hasAuthority('behaviour:log')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Behaviour and pastoral care")
class BehaviourController {

  private static final String MANAGE = "hasAuthority('behaviour:manage')";

  record Reason(String reason) {}

  record Closing(String status, String outcome) {}

  record NoteRequest(String body) {}

  private final BehaviourService behaviour;

  BehaviourController(BehaviourService behaviour) {
    this.behaviour = behaviour;
  }

  @GetMapping("/overview")
  @Operation(operationId = "behaviourOverview", summary = "Follow-up, plans and recent records")
  BehaviourService.Overview overview() {
    return behaviour.overview();
  }

  @PostMapping("/categories/usual")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "usualBehaviourCategories", summary = "Add the usual categories")
  BehaviourService.Overview usual() {
    return behaviour.usualCategories();
  }

  @PostMapping("/categories")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addBehaviourCategory", summary = "Add a category")
  BehaviourService.Overview addCategory(@RequestBody BehaviourService.CategoryInput in) {
    return behaviour.saveCategory(null, in);
  }

  @PutMapping("/categories/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveBehaviourCategory", summary = "Change a category")
  BehaviourService.Overview saveCategory(
      @PathVariable UUID id, @RequestBody BehaviourService.CategoryInput in) {
    return behaviour.saveCategory(id, in);
  }

  @PostMapping("/steps")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addBehaviourStep", summary = "Add a follow-up step")
  BehaviourService.Overview addStep(@RequestBody BehaviourService.StepInput in) {
    return behaviour.addStep(in);
  }

  @DeleteMapping("/steps/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "removeBehaviourStep", summary = "Remove a follow-up step")
  BehaviourService.Overview removeStep(@PathVariable UUID id) {
    return behaviour.removeStep(id);
  }

  @GetMapping("/students/{id}")
  @Operation(operationId = "behaviourRecord", summary = "A student's record")
  BehaviourService.StudentRecord student(@PathVariable UUID id) {
    return behaviour.record(id);
  }

  @PostMapping("/entries")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "recordBehaviour", summary = "Record praise or a concern")
  BehaviourService.StudentRecord add(@RequestBody BehaviourService.EntryInput in) {
    return behaviour.add(in);
  }

  @PostMapping("/entries/{id}/cancel")
  @Operation(operationId = "cancelBehaviour", summary = "Cancel a wrong entry")
  BehaviourService.StudentRecord cancel(@PathVariable UUID id, @RequestBody Reason r) {
    return behaviour.cancel(id, r.reason());
  }

  @PostMapping("/actions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "planBehaviourAction", summary = "Plan a follow-up")
  BehaviourService.StudentRecord plan(@RequestBody BehaviourService.ActionInput in) {
    return behaviour.plan(in);
  }

  @PostMapping("/actions/{id}/close")
  @Operation(operationId = "closeBehaviourAction", summary = "Record what happened")
  BehaviourService.StudentRecord close(@PathVariable UUID id, @RequestBody Closing r) {
    return behaviour.close(id, r.status(), r.outcome());
  }

  @PostMapping("/students/{id}/notes")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addPastoralNote", summary = "Write a pastoral note")
  BehaviourService.StudentRecord note(@PathVariable UUID id, @RequestBody NoteRequest r) {
    return behaviour.addNote(id, r.body());
  }
}
