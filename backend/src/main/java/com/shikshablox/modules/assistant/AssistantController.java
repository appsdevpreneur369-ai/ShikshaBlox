package com.shikshablox.modules.assistant;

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

/** Studio API for drafting help (M28). */
@RestController
@RequestMapping("/api/admin/v1/assistant")
@PreAuthorize("hasAuthority('ai:use')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Assistant")
class AssistantController {

  record Decision(boolean approve, String text) {}

  private final AssistantService assistant;

  AssistantController(AssistantService assistant) {
    this.assistant = assistant;
  }

  @GetMapping
  @Operation(operationId = "assistant", summary = "My drafts and this month's use")
  AssistantService.Home home() {
    return assistant.home();
  }

  @PostMapping("/drafts")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "askForDraft", summary = "Ask for a draft")
  AssistantService.Home ask(@RequestBody AssistantService.Ask in) {
    return assistant.ask(in);
  }

  @PostMapping("/drafts/{id}")
  @Operation(operationId = "decideDraft", summary = "Approve my wording or discard")
  AssistantService.Home decide(@PathVariable UUID id, @RequestBody Decision r) {
    return assistant.decide(id, r.approve(), r.text());
  }

  @PutMapping("/settings")
  @PreAuthorize("hasAuthority('ai:manage')")
  @Operation(operationId = "saveAssistantSettings", summary = "On or off, and the limit")
  AssistantService.Home settings(@RequestBody AssistantService.Settings in) {
    return assistant.save(in);
  }
}
