package com.shikshablox.modules.programmes;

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

/** Studio API for international programmes (M38). Teachers are limited to their own work. */
@RestController
@RequestMapping("/api/admin/v1/programmes")
@PreAuthorize("hasAuthority('intl:teach')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Programmes")
class ProgrammeController {

  record Enrol(UUID studentId, String programme, String session) {}

  record CourseChoice(UUID courseId, String level) {}

  record Decision(boolean approve, String note) {}

  record Proposal(String grade, String rationale) {}

  record Core(String tokGrade, String eeGrade, boolean casMet) {}

  record Status(String status, String grade) {}

  record Note(String note) {}

  private static final Map<String, Boolean> OK = Map.of("ok", true);

  private final ProgrammeService programmes;
  private final AssessmentService assessment;
  private final WorkService work;

  ProgrammeController(ProgrammeService programmes, AssessmentService assessment, WorkService work) {
    this.programmes = programmes;
    this.assessment = assessment;
    this.work = work;
  }

  @GetMapping
  @Operation(operationId = "programmes", summary = "Courses, learners and what is waiting")
  ProgrammeService.Home home() {
    return programmes.home();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveProgrammeSettings", summary = "School profile and sharing")
  Map<String, Boolean> settings(@RequestBody ProgrammeService.Settings in) {
    programmes.saveSettings(in);
    return OK;
  }

  @PostMapping("/courses")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addProgrammeCourse", summary = "Add a course")
  Map<String, UUID> addCourse(@RequestBody ProgrammeService.CourseInput in) {
    return Map.of("id", programmes.saveCourse(null, in));
  }

  @PutMapping("/courses/{id}")
  @Operation(operationId = "saveProgrammeCourse", summary = "Change a course")
  Map<String, UUID> saveCourse(
      @PathVariable UUID id, @RequestBody ProgrammeService.CourseInput in) {
    return Map.of("id", programmes.saveCourse(id, in));
  }

  @GetMapping("/courses/{id}")
  @Operation(operationId = "programmeCourse", summary = "A course and its learners' marks")
  List<AssessmentService.Row> course(@PathVariable UUID id) {
    return assessment.course(id);
  }

  @PostMapping("/students")
  @Operation(operationId = "enrolInProgramme", summary = "Put a student in a programme")
  Map<String, Boolean> enrol(@RequestBody Enrol r) {
    programmes.enrol(r.studentId(), r.programme(), r.session());
    return OK;
  }

  @GetMapping("/students/{id}")
  @Operation(operationId = "programmeStudent", summary = "A learner's record")
  AssessmentService.Profile student(@PathVariable UUID id) {
    return assessment.profile(id);
  }

  @DeleteMapping("/students/{id}")
  @Operation(operationId = "leaveProgramme", summary = "Remove a learner without grades")
  Map<String, Boolean> leave(@PathVariable UUID id) {
    programmes.leave(id);
    return OK;
  }

  @PostMapping("/students/{id}/courses")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addStudentCourse", summary = "Give a learner a course")
  Map<String, Boolean> addStudentCourse(@PathVariable UUID id, @RequestBody CourseChoice r) {
    programmes.addCourse(id, r.courseId(), r.level());
    return OK;
  }

  @DeleteMapping("/enrolments/{id}")
  @Operation(operationId = "removeStudentCourse", summary = "Remove a course without marks")
  Map<String, Boolean> removeStudentCourse(@PathVariable UUID id) {
    programmes.removeCourse(id);
    return OK;
  }

  @PutMapping("/students/{id}/core")
  @Operation(operationId = "saveProgrammeCore", summary = "Core grades and service")
  Map<String, Boolean> core(@PathVariable UUID id, @RequestBody Core r) {
    assessment.core(id, r.tokGrade(), r.eeGrade(), r.casMet());
    return OK;
  }

  @GetMapping("/students/{id}/transcript")
  @Operation(operationId = "programmeTranscript", summary = "Approved grades to print")
  AssessmentService.Transcript transcript(@PathVariable UUID id) {
    return assessment.transcript(id);
  }

  @PostMapping("/enrolments/{id}/judgements")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addJudgement", summary = "Criterion levels for a piece of work")
  Map<String, Boolean> judge(
      @PathVariable UUID id, @RequestBody AssessmentService.JudgementInput in) {
    assessment.judge(id, in);
    return OK;
  }

  @DeleteMapping("/judgements/{id}")
  @Operation(operationId = "removeJudgement", summary = "Remove a mistaken entry")
  Map<String, Boolean> removeJudgement(@PathVariable UUID id) {
    assessment.removeJudgement(id);
    return OK;
  }

  @PutMapping("/enrolments/{id}/results")
  @Operation(operationId = "saveProgrammeResult", summary = "A term result, as a draft")
  Map<String, Boolean> result(
      @PathVariable UUID id, @RequestBody AssessmentService.ResultInput in) {
    assessment.saveResult(id, in);
    return OK;
  }

  @PostMapping("/results/{id}/decide")
  @Operation(operationId = "decideProgrammeResult", summary = "Approve or reopen a result")
  Map<String, Boolean> decideResult(@PathVariable UUID id, @RequestBody Decision r) {
    assessment.decideResult(id, r.approve());
    return OK;
  }

  @PostMapping("/enrolments/{id}/predictions")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "proposePrediction", summary = "Propose a predicted grade")
  Map<String, Boolean> predict(@PathVariable UUID id, @RequestBody Proposal r) {
    assessment.predict(id, r.grade(), r.rationale());
    return OK;
  }

  @PostMapping("/predictions/{id}/decide")
  @Operation(operationId = "decidePrediction", summary = "Approve or return")
  Map<String, Boolean> decidePrediction(@PathVariable UUID id, @RequestBody Decision r) {
    assessment.decidePrediction(id, r.approve(), r.note());
    return OK;
  }

  @PostMapping("/projects")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addProgrammeProject", summary = "Add a supervised project")
  Map<String, Boolean> addProject(@RequestBody WorkService.ProjectInput in) {
    work.addProject(in);
    return OK;
  }

  @PostMapping("/projects/{id}/status")
  @Operation(operationId = "moveProgrammeProject", summary = "Progress and grade")
  Map<String, Boolean> projectStatus(@PathVariable UUID id, @RequestBody Status r) {
    work.projectStatus(id, r.status(), r.grade());
    return OK;
  }

  @PostMapping("/projects/{id}/notes")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addProjectNote", summary = "A supervision note")
  Map<String, Boolean> note(@PathVariable UUID id, @RequestBody Note r) {
    work.note(id, r.note());
    return OK;
  }

  @PostMapping("/activities")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addServiceActivity", summary = "Add an activity")
  Map<String, Boolean> addActivity(@RequestBody WorkService.ActivityInput in) {
    work.saveActivity(null, in);
    return OK;
  }

  @PutMapping("/activities/{id}")
  @Operation(operationId = "saveServiceActivity", summary = "Change an activity")
  Map<String, Boolean> saveActivity(
      @PathVariable UUID id, @RequestBody WorkService.ActivityInput in) {
    work.saveActivity(id, in);
    return OK;
  }

  @PostMapping("/activities/{id}/{step}")
  @Operation(operationId = "moveServiceActivity", summary = "approve, complete or reopen")
  Map<String, Boolean> activityStep(@PathVariable UUID id, @PathVariable String step) {
    work.activityStep(id, step);
    return OK;
  }
}
