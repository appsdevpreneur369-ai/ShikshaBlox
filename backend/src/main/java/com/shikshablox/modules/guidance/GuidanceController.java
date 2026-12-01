package com.shikshablox.modules.guidance;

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

/** Studio API for university and career counselling (M37). */
@RestController
@RequestMapping("/api/admin/v1/guidance")
@SecurityRequirement(name = "bearer")
@Tag(name = "Guidance")
class GuidanceController {

  private static final String MANAGE = "hasAuthority('guidance:manage')";
  private static final String STAFF = "hasAuthority('staff:self')";
  private static final Map<String, Boolean> OK = Map.of("ok", true);

  record Start(UUID studentId) {}

  record Consent(boolean given, String reference) {}

  record Answer(String status, String note) {}

  private final GuidanceService guidance;

  GuidanceController(GuidanceService guidance) {
    this.guidance = guidance;
  }

  @GetMapping
  @PreAuthorize(MANAGE)
  @Operation(operationId = "guidance", summary = "Students and what is due")
  GuidanceService.Home home() {
    return guidance.home();
  }

  @PostMapping("/students")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "startGuidance", summary = "Open a counselling record")
  Map<String, Boolean> start(@RequestBody Start r) {
    guidance.start(r.studentId());
    return OK;
  }

  @GetMapping("/students/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "guidanceStudent", summary = "A student's record")
  GuidanceService.Student student(@PathVariable UUID id) {
    return guidance.student(id);
  }

  @PutMapping("/students/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveGuidanceProfile", summary = "Plans and private note")
  Map<String, Boolean> profile(
      @PathVariable UUID id, @RequestBody GuidanceService.ProfileInput in) {
    guidance.saveProfile(id, in);
    return OK;
  }

  @PostMapping("/students/{id}/consent")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "recordGuidanceConsent", summary = "Paper consent, or withdraw")
  Map<String, Boolean> consent(@PathVariable UUID id, @RequestBody Consent r) {
    guidance.paperConsent(id, r.given(), r.reference());
    return OK;
  }

  @PostMapping("/students/{id}/meetings")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addGuidanceMeeting", summary = "Record a meeting")
  Map<String, Boolean> meeting(
      @PathVariable UUID id, @RequestBody GuidanceService.MeetingInput in) {
    guidance.addMeeting(id, in);
    return OK;
  }

  @PostMapping("/meetings/{id}/done")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "finishNextStep", summary = "Next step done")
  Map<String, Boolean> done(@PathVariable UUID id) {
    guidance.stepDone(id);
    return OK;
  }

  @PostMapping("/students/{id}/choices")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addUniversityChoice", summary = "Add to the shortlist")
  Map<String, Boolean> addChoice(
      @PathVariable UUID id, @RequestBody GuidanceService.ChoiceInput in) {
    guidance.saveChoice(id, null, in);
    return OK;
  }

  @PutMapping("/choices/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveUniversityChoice", summary = "Change details")
  Map<String, Boolean> saveChoice(
      @PathVariable UUID id, @RequestBody GuidanceService.ChoiceInput in) {
    guidance.saveChoice(null, id, in);
    return OK;
  }

  @DeleteMapping("/choices/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "removeUniversityChoice", summary = "Remove from the shortlist")
  Map<String, Boolean> removeChoice(@PathVariable UUID id) {
    guidance.removeChoice(id);
    return OK;
  }

  @PostMapping("/choices/{id}/status")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "moveApplication", summary = "Next step of an application")
  Map<String, Boolean> move(@PathVariable UUID id, @RequestBody GuidanceService.Move in) {
    guidance.move(id, in);
    return OK;
  }

  @PostMapping("/students/{id}/documents")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "askForDocument", summary = "Ask for a document")
  Map<String, Boolean> document(
      @PathVariable UUID id, @RequestBody GuidanceService.DocumentInput in) {
    guidance.requestDocument(id, in);
    return OK;
  }

  @PostMapping("/documents/{id}/status")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "moveDocument", summary = "Progress of a document")
  Map<String, Boolean> documentStatus(@PathVariable UUID id, @RequestBody Answer r) {
    guidance.documentStatus(id, r.status(), r.note());
    return OK;
  }

  @PostMapping("/students/{id}/tests")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addTestScore", summary = "A test taken or planned")
  Map<String, Boolean> test(@PathVariable UUID id, @RequestBody GuidanceService.TestInput in) {
    guidance.addTest(id, in);
    return OK;
  }

  @DeleteMapping("/tests/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "removeTestScore", summary = "Remove a test")
  Map<String, Boolean> removeTest(@PathVariable UUID id) {
    guidance.removeTest(id);
    return OK;
  }

  @GetMapping("/outcomes")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "guidanceOutcomes", summary = "Applications and destinations")
  GuidanceService.Outcomes outcomes() {
    return guidance.outcomes();
  }

  @GetMapping("/outcomes.csv")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "guidanceExport", summary = "All applications as CSV")
  Map<String, String> export() {
    return Map.of("csv", guidance.export());
  }

  @GetMapping("/my-requests")
  @PreAuthorize(STAFF)
  @Operation(operationId = "myDocumentRequests", summary = "Documents asked of me")
  List<GuidanceService.Request> mine() {
    return guidance.myRequests();
  }

  @PostMapping("/my-requests/{id}")
  @PreAuthorize(STAFF)
  @Operation(operationId = "answerDocumentRequest", summary = "Started, sent or cannot")
  Map<String, Boolean> answer(@PathVariable UUID id, @RequestBody Answer r) {
    guidance.answerRequest(id, r.status(), r.note());
    return OK;
  }
}
