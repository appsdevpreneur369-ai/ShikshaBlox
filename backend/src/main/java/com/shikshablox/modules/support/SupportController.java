package com.shikshablox.modules.support;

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

/** Studio API for counselling, inclusion and student support (M24). */
@RestController
@RequestMapping("/api/admin/v1/support")
@PreAuthorize("hasAuthority('support:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Student support")
class SupportController {

  private static final String STAFF = "hasAuthority('staff:self')";

  record ReferralRequest(UUID studentId, String reason, boolean urgent) {}

  record Decision(boolean accept, String reply) {}

  record StatusRequest(String status) {}

  record GoalRequest(String goal, String measure) {}

  record ProgressRequest(String progress) {}

  private final SupportService support;

  SupportController(SupportService support) {
    this.support = support;
  }

  @GetMapping("/home")
  @PreAuthorize(STAFF)
  @Operation(operationId = "supportHome", summary = "My referrals and classroom adjustments")
  SupportService.Home home() {
    return support.home();
  }

  @PostMapping("/referrals")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "referStudent", summary = "Ask for support for a student")
  SupportService.Home refer(@RequestBody ReferralRequest r) {
    return support.refer(r.studentId(), r.reason(), r.urgent());
  }

  @GetMapping("/overview")
  @Operation(operationId = "supportOverview", summary = "Referrals waiting and plans")
  SupportService.Overview overview() {
    return support.overview();
  }

  @PostMapping("/referrals/{id}/decide")
  @Operation(operationId = "decideReferral", summary = "Accept or decline a referral")
  SupportService.Overview decide(@PathVariable UUID id, @RequestBody Decision r) {
    return support.decide(id, r.accept(), r.reply());
  }

  @PostMapping("/plans")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "startSupportPlan", summary = "Draft a support plan")
  SupportService.PlanDetail add(@RequestBody SupportService.PlanInput in) {
    return support.save(null, in);
  }

  @GetMapping("/plans/{id}")
  @Operation(operationId = "supportPlan", summary = "A plan with goals and sessions")
  SupportService.PlanDetail plan(@PathVariable UUID id) {
    return support.detail(id);
  }

  @PutMapping("/plans/{id}")
  @Operation(operationId = "saveSupportPlan", summary = "Change a plan")
  SupportService.PlanDetail save(@PathVariable UUID id, @RequestBody SupportService.PlanInput in) {
    return support.save(id, in);
  }

  @PostMapping("/plans/{id}/status")
  @Operation(operationId = "setSupportPlanStatus", summary = "Start or close a plan")
  SupportService.PlanDetail status(@PathVariable UUID id, @RequestBody StatusRequest r) {
    return support.setStatus(id, r.status());
  }

  @PostMapping("/plans/{id}/goals")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addSupportGoal", summary = "Add a goal")
  SupportService.PlanDetail goal(@PathVariable UUID id, @RequestBody GoalRequest r) {
    return support.addGoal(id, r.goal(), r.measure());
  }

  @PutMapping("/plans/{id}/goals/{goalId}")
  @Operation(operationId = "setSupportGoalProgress", summary = "Record progress")
  SupportService.PlanDetail progress(
      @PathVariable UUID id, @PathVariable UUID goalId, @RequestBody ProgressRequest r) {
    return support.progress(id, goalId, r.progress());
  }

  @PostMapping("/plans/{id}/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addSupportSession", summary = "Record a session or review")
  SupportService.PlanDetail session(
      @PathVariable UUID id, @RequestBody SupportService.SessionInput in) {
    return support.addSession(id, in);
  }
}
