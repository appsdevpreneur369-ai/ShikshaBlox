package com.shikshablox.modules.growth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Studio API for the office that runs training and appraisals (M40). */
@RestController
@RequestMapping("/api/admin/v1/growth")
@PreAuthorize("hasAuthority('appraisal:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Staff growth")
class GrowthController {

  record RecordsRequest(List<UUID> staffIds, TrainingService.RecordInput training) {}

  record DecisionRequest(String decision, String note) {}

  record StatusRequest(String status) {}

  record PeopleRequest(List<UUID> staffIds, UUID reviewerId) {}

  record ReviewerRequest(UUID reviewerId) {}

  record PeersRequest(List<UUID> userIds) {}

  private final TrainingService training;
  private final AppraisalService appraisals;

  GrowthController(TrainingService training, AppraisalService appraisals) {
    this.training = training;
    this.appraisals = appraisals;
  }

  // ---- training

  @GetMapping("/summary")
  @Operation(operationId = "growthSummary", summary = "Training hours and what is due")
  TrainingService.Summary summary() {
    return training.summary();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveGrowthSettings", summary = "Hours target and training year")
  TrainingService.Summary settings(@RequestBody TrainingService.SettingsInput in) {
    return training.saveSettings(in);
  }

  @GetMapping("/courses")
  @Operation(operationId = "listTrainingCourses", summary = "Training catalogue")
  List<TrainingService.Course> courses() {
    return training.courses();
  }

  @PostMapping("/courses")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addTrainingCourse", summary = "Add a course")
  List<TrainingService.Course> addCourse(@RequestBody TrainingService.CourseInput in) {
    return training.saveCourse(null, in);
  }

  @PutMapping("/courses/{id}")
  @Operation(operationId = "updateTrainingCourse", summary = "Change a course")
  List<TrainingService.Course> updateCourse(
      @PathVariable UUID id, @RequestBody TrainingService.CourseInput in) {
    return training.saveCourse(id, in);
  }

  @DeleteMapping("/courses/{id}")
  @Operation(operationId = "deleteTrainingCourse", summary = "Delete an unused course")
  List<TrainingService.Course> deleteCourse(@PathVariable UUID id) {
    return training.deleteCourse(id);
  }

  @GetMapping("/records")
  @Operation(operationId = "listTrainingRecords", summary = "Training records")
  List<TrainingService.Training> records(
      @RequestParam(required = false) String status, @RequestParam(required = false) UUID staffId) {
    return training.records(status, staffId);
  }

  @PostMapping("/records")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "recordTraining", summary = "Record training for people")
  List<TrainingService.Training> record(@RequestBody RecordsRequest r) {
    return training.record(r.staffIds(), r.training());
  }

  @PostMapping("/records/{id}/decision")
  @Operation(operationId = "decideTraining", summary = "Verify or reject")
  TrainingService.Training decide(@PathVariable UUID id, @RequestBody DecisionRequest r) {
    return training.decide(id, r.decision(), r.note());
  }

  @PostMapping(value = "/records/{id}/certificate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(operationId = "uploadTrainingCertificate", summary = "Attach a certificate")
  TrainingService.Training upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file)
      throws IOException {
    return training.upload(id, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/records/{id}/certificate")
  @Operation(operationId = "trainingCertificateUrl", summary = "A 10-minute download link")
  Map<String, String> certificate(@PathVariable UUID id) {
    return Map.of("url", training.certificateUrl(id));
  }

  @DeleteMapping("/records/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteTrainingRecord", summary = "Remove a training record")
  void remove(@PathVariable UUID id) {
    training.remove(id);
  }

  // ---- appraisals

  @GetMapping("/reviewers")
  @Operation(operationId = "listAppraisalReviewers", summary = "Who can review or comment")
  List<AppraisalService.Colleague> reviewers() {
    return appraisals.reviewers();
  }

  @GetMapping("/staff")
  @Operation(operationId = "listGrowthStaff", summary = "Current staff")
  List<AppraisalService.Employee> staff() {
    return appraisals.staff();
  }

  @GetMapping("/cycles")
  @Operation(operationId = "listAppraisalCycles", summary = "Appraisal cycles")
  List<AppraisalService.Cycle> cycles() {
    return appraisals.cycles();
  }

  @PostMapping("/cycles")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addAppraisalCycle", summary = "Start a cycle")
  AppraisalService.Cycle addCycle(@RequestBody AppraisalService.CycleInput in) {
    return appraisals.saveCycle(null, in);
  }

  @PutMapping("/cycles/{id}")
  @Operation(operationId = "updateAppraisalCycle", summary = "Change a cycle")
  AppraisalService.Cycle updateCycle(
      @PathVariable UUID id, @RequestBody AppraisalService.CycleInput in) {
    return appraisals.saveCycle(id, in);
  }

  @PostMapping("/cycles/{id}/status")
  @Operation(operationId = "setAppraisalCycleStatus", summary = "Open or close")
  AppraisalService.Cycle status(@PathVariable UUID id, @RequestBody StatusRequest r) {
    return appraisals.setStatus(id, r.status());
  }

  @DeleteMapping("/cycles/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteAppraisalCycle", summary = "Delete a draft or closed cycle")
  void deleteCycle(
      @PathVariable UUID id,
      @RequestParam(required = false) String confirm,
      org.springframework.security.core.Authentication who) {
    appraisals.deleteCycle(
        id,
        confirm,
        who.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("school:manage")));
  }

  @GetMapping("/cycles/{id}/people")
  @Operation(operationId = "listAppraisals", summary = "People in a cycle")
  List<AppraisalService.Row> people(@PathVariable UUID id) {
    return appraisals.people(id);
  }

  @PostMapping("/cycles/{id}/people")
  @Operation(operationId = "addAppraisals", summary = "Add people to a cycle")
  List<AppraisalService.Row> add(@PathVariable UUID id, @RequestBody PeopleRequest r) {
    return appraisals.add(id, r.staffIds(), r.reviewerId());
  }

  @GetMapping("/appraisals/{id}")
  @Operation(operationId = "getAppraisal", summary = "One appraisal")
  AppraisalService.Appraisal appraisal(@PathVariable UUID id) {
    return appraisals.forOffice(id);
  }

  @PutMapping("/appraisals/{id}/reviewer")
  @Operation(operationId = "setAppraisalReviewer", summary = "Choose the reviewer")
  List<AppraisalService.Row> reviewer(@PathVariable UUID id, @RequestBody ReviewerRequest r) {
    return appraisals.setReviewer(id, r.reviewerId());
  }

  @PutMapping("/appraisals/{id}/peers")
  @Operation(operationId = "setAppraisalPeers", summary = "Choose peers")
  List<AppraisalService.Row> peers(@PathVariable UUID id, @RequestBody PeersRequest r) {
    return appraisals.setPeers(id, r.userIds());
  }

  @DeleteMapping("/appraisals/{id}")
  @Operation(operationId = "removeAppraisal", summary = "Take someone out of a cycle")
  List<AppraisalService.Row> removeAppraisal(@PathVariable UUID id) {
    return appraisals.remove(id);
  }
}
