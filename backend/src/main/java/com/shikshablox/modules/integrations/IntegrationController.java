package com.shikshablox.modules.integrations;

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

/** Studio API for integrations (M29). */
@RestController
@RequestMapping("/api/admin/v1/integrations")
@PreAuthorize("hasAuthority('integrations:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Integrations")
class IntegrationController {

  record KeyRequest(String name, List<String> scopes) {}

  record HookRequest(String url, List<String> events) {}

  record Active(boolean active) {}

  private final IntegrationService integrations;
  private final WebhookSender sender;
  private final ExportService export;

  IntegrationController(
      IntegrationService integrations, WebhookSender sender, ExportService export) {
    this.integrations = integrations;
    this.sender = sender;
    this.export = export;
  }

  @GetMapping
  @Operation(operationId = "integrations", summary = "Keys, webhooks and connectors")
  IntegrationService.Home home() {
    return integrations.home();
  }

  @PostMapping("/keys")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createApiKey", summary = "Create a key (shown once)")
  IntegrationService.Issued key(@RequestBody KeyRequest r) {
    return integrations.createKey(r.name(), r.scopes());
  }

  @PostMapping("/keys/{id}/revoke")
  @Operation(operationId = "revokeApiKey", summary = "Stop a key working")
  IntegrationService.Home revoke(@PathVariable UUID id) {
    return integrations.revokeKey(id);
  }

  @PostMapping("/webhooks")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addWebhook", summary = "Add a webhook (secret shown once)")
  IntegrationService.Issued webhook(@RequestBody HookRequest r) {
    return integrations.addWebhook(r.url(), r.events());
  }

  @PutMapping("/webhooks/{id}")
  @Operation(operationId = "setWebhook", summary = "Switch on or off")
  IntegrationService.Home set(@PathVariable UUID id, @RequestBody Active r) {
    return integrations.setWebhook(id, r.active());
  }

  @DeleteMapping("/webhooks/{id}")
  @Operation(operationId = "removeWebhook", summary = "Remove a webhook")
  IntegrationService.Home remove(@PathVariable UUID id) {
    return integrations.removeWebhook(id);
  }

  @PostMapping("/webhooks/send")
  @Operation(operationId = "sendWebhooks", summary = "Send what is waiting now")
  IntegrationService.Home send() {
    integrations.home();
    sender.dispatch();
    return integrations.home();
  }

  @GetMapping("/oneroster")
  @Operation(operationId = "oneRosterExport", summary = "Class lists for a learning system")
  Map<String, String> oneRoster() {
    return export.oneRoster();
  }
}
