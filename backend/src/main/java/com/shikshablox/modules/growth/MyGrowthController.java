package com.shikshablox.modules.growth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** A staff member's own training and appraisals (M40). */
@RestController
@RequestMapping("/api/admin/v1/my-growth")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My training and appraisal")
class MyGrowthController {

  record CommentRequest(String comment) {}

  private final MyGrowthService mine;

  MyGrowthController(MyGrowthService mine) {
    this.mine = mine;
  }

  @GetMapping
  @Operation(operationId = "myGrowth", summary = "My training, appraisals and requests")
  MyGrowthService.Me me() {
    return mine.me();
  }

  @PostMapping("/training")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addMyTraining", summary = "Add training I attended")
  MyGrowthService.Me add(@RequestBody TrainingService.RecordInput in) {
    return mine.addTraining(in);
  }

  @DeleteMapping("/training/{id}")
  @Operation(operationId = "removeMyTraining", summary = "Remove an unverified entry")
  MyGrowthService.Me remove(@PathVariable UUID id) {
    return mine.removeTraining(id);
  }

  @PostMapping(value = "/training/{id}/certificate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(operationId = "uploadMyCertificate", summary = "Attach my certificate")
  MyGrowthService.Me upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file)
      throws IOException {
    return mine.upload(id, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/training/{id}/certificate")
  @Operation(operationId = "myCertificateUrl", summary = "My certificate")
  Map<String, String> certificate(@PathVariable UUID id) {
    return Map.of("url", mine.certificate(id));
  }

  @GetMapping("/appraisals/{id}")
  @Operation(operationId = "myAppraisal", summary = "My appraisal")
  AppraisalService.Appraisal appraisal(@PathVariable UUID id) {
    return mine.appraisal(id);
  }

  @PutMapping("/appraisals/{id}/self")
  @Operation(operationId = "saveSelfAssessment", summary = "Save or send my self-assessment")
  AppraisalService.Appraisal self(
      @PathVariable UUID id, @RequestBody AppraisalService.SelfInput in) {
    return mine.saveSelf(id, in);
  }

  @PostMapping("/appraisals/{id}/acknowledge")
  @Operation(operationId = "acknowledgeAppraisal", summary = "Sign off my appraisal")
  AppraisalService.Appraisal acknowledge(@PathVariable UUID id, @RequestBody CommentRequest r) {
    return mine.acknowledge(id, r.comment());
  }

  @PostMapping("/appraisals/{id}/goals")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addGoal", summary = "Add a goal")
  AppraisalService.Appraisal addGoal(
      @PathVariable UUID id, @RequestBody AppraisalService.GoalInput in) {
    return mine.addGoal(id, in);
  }

  @PutMapping("/goals/{id}")
  @Operation(operationId = "updateGoal", summary = "Progress or reviewer note")
  AppraisalService.Appraisal updateGoal(
      @PathVariable UUID id, @RequestBody AppraisalService.Progress in) {
    return mine.updateGoal(id, in);
  }

  @GetMapping("/reviews/{id}")
  @Operation(operationId = "appraisalToReview", summary = "An appraisal I review")
  AppraisalService.Appraisal review(@PathVariable UUID id) {
    return mine.review(id);
  }

  @PutMapping("/reviews/{id}")
  @Operation(operationId = "saveReview", summary = "Save or send my review")
  AppraisalService.Appraisal saveReview(
      @PathVariable UUID id, @RequestBody AppraisalService.ReviewInput in) {
    return mine.saveReview(id, in);
  }

  @PostMapping("/peer/{id}")
  @Operation(operationId = "sendPeerComment", summary = "Send a peer comment")
  MyGrowthService.Me peer(@PathVariable UUID id, @RequestBody AppraisalService.PeerInput in) {
    return mine.peerComment(id, in);
  }
}
