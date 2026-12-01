package com.shikshablox.modules.analytics;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for the command centre and report builder (M27). */
@RestController
@RequestMapping("/api/admin/v1/analytics")
@PreAuthorize("hasAuthority('analytics:view')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Analytics")
class AnalyticsController {

  private final AnalyticsService analytics;

  AnalyticsController(AnalyticsService analytics) {
    this.analytics = analytics;
  }

  @GetMapping("/centre")
  @Operation(operationId = "commandCentre", summary = "Today's figures, trends and follow-up")
  AnalyticsService.Centre centre() {
    return analytics.centre();
  }

  @GetMapping("/reports")
  @Operation(operationId = "reportBuilder", summary = "Datasets and saved reports")
  AnalyticsService.Builder builder() {
    return analytics.builder();
  }

  @PostMapping("/reports/run")
  @Operation(operationId = "runReport", summary = "Run a report")
  AnalyticsService.Result run(@RequestBody AnalyticsService.Query q) {
    return analytics.run(q);
  }

  @PostMapping("/reports")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "saveReport", summary = "Keep a report's settings")
  AnalyticsService.Builder save(@RequestBody AnalyticsService.SaveInput in) {
    return analytics.save(in);
  }

  @DeleteMapping("/reports/{id}")
  @Operation(operationId = "removeReport", summary = "Forget a saved report")
  AnalyticsService.Builder remove(@PathVariable UUID id) {
    return analytics.remove(id);
  }
}
