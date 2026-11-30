package com.shikshablox.modules.recruitment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A panellist's own interviews and scorecards (M39). */
@RestController
@RequestMapping("/api/admin/v1/my-interviews")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My interviews")
class MyInterviewsController {

  private final InterviewService interviews;

  MyInterviewsController(InterviewService interviews) {
    this.interviews = interviews;
  }

  @GetMapping
  @Operation(operationId = "myInterviews", summary = "Interviews I sit on")
  List<InterviewService.Mine> mine() {
    return interviews.mine();
  }

  @PutMapping("/{id}/scorecard")
  @Operation(operationId = "saveScorecard", summary = "Score an interview")
  List<InterviewService.Mine> score(
      @PathVariable UUID id, @RequestBody InterviewService.ScoreInput in) {
    return interviews.score(id, in);
  }

  @GetMapping("/files/{id}/download")
  @Operation(operationId = "myInterviewFileUrl", summary = "A candidate's file")
  Map<String, String> download(@PathVariable UUID id) {
    return Map.of("url", interviews.myFileUrl(id));
  }
}
