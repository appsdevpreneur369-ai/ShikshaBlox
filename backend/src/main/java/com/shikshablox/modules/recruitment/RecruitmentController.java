package com.shikshablox.modules.recruitment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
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

/** Studio API for hiring (M39). Publishing vacancies and approving offers need approval rights. */
@RestController
@RequestMapping("/api/admin/v1/recruitment")
@PreAuthorize("hasAuthority('recruitment:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Recruitment")
class RecruitmentController {

  private static final String APPROVER = "hasAuthority('recruitment:approve')";

  record NoteRequest(String note) {}

  record StageRequest(String stage, String note) {}

  record AnswerRequest(boolean accepted) {}

  record ReasonRequest(String reason) {}

  record ItemRequest(String label, String stage, boolean required) {}

  record ItemStatusRequest(String status, String note) {}

  record HireRequest(LocalDate joinDate, String department) {}

  private final VacancyService vacancies;
  private final ApplicantService applicants;
  private final InterviewService interviews;
  private final OfferService offers;

  RecruitmentController(
      VacancyService vacancies,
      ApplicantService applicants,
      InterviewService interviews,
      OfferService offers) {
    this.vacancies = vacancies;
    this.applicants = applicants;
    this.interviews = interviews;
    this.offers = offers;
  }

  private static boolean approver(Authentication who) {
    return who.getAuthorities().stream()
        .anyMatch(a -> a.getAuthority().equals("recruitment:approve"));
  }

  // ---- setup and vacancies

  @GetMapping("/overview")
  @Operation(operationId = "recruitmentOverview", summary = "Criteria, checklist and letter")
  VacancyService.Overview overview() {
    return vacancies.overview();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveRecruitmentSettings", summary = "Change the hiring settings")
  VacancyService.Overview settings(@RequestBody VacancyService.SettingsView in) {
    return vacancies.saveSettings(in);
  }

  @GetMapping("/vacancies")
  @Operation(operationId = "listVacancies", summary = "Vacancies with application counts")
  List<VacancyService.Vacancy> list() {
    return vacancies.list();
  }

  @PostMapping("/vacancies")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addVacancy", summary = "Draft a vacancy")
  VacancyService.Vacancy add(@RequestBody VacancyService.Input in, Authentication who) {
    return vacancies.save(null, in, approver(who));
  }

  @PutMapping("/vacancies/{id}")
  @Operation(operationId = "updateVacancy", summary = "Change a vacancy")
  VacancyService.Vacancy update(
      @PathVariable UUID id, @RequestBody VacancyService.Input in, Authentication who) {
    return vacancies.save(id, in, approver(who));
  }

  @PostMapping("/vacancies/{id}/submit")
  @Operation(operationId = "submitVacancy", summary = "Send a vacancy for approval")
  VacancyService.Vacancy submit(@PathVariable UUID id) {
    return vacancies.act(id, "submit", null);
  }

  @PostMapping("/vacancies/{id}/approve")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "approveVacancy", summary = "Approve and publish")
  VacancyService.Vacancy approve(@PathVariable UUID id) {
    return vacancies.act(id, "approve", null);
  }

  @PostMapping("/vacancies/{id}/reject")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "rejectVacancy", summary = "Send back with a reason")
  VacancyService.Vacancy reject(@PathVariable UUID id, @RequestBody NoteRequest r) {
    return vacancies.act(id, "reject", r.note());
  }

  @PostMapping("/vacancies/{id}/close")
  @Operation(operationId = "closeVacancy", summary = "Stop taking applications")
  VacancyService.Vacancy close(@PathVariable UUID id) {
    return vacancies.act(id, "close", null);
  }

  @DeleteMapping("/vacancies/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteVacancy", summary = "Delete an unused draft")
  void delete(@PathVariable UUID id) {
    vacancies.delete(id);
  }

  // ---- applications

  @GetMapping("/applications")
  @Operation(operationId = "listJobApplications", summary = "Applications")
  List<ApplicantService.Row> applications(
      @RequestParam(required = false) UUID vacancyId,
      @RequestParam(required = false) String stage,
      @RequestParam(required = false) String q) {
    return applicants.list(vacancyId, stage, q);
  }

  @PostMapping("/vacancies/{id}/applications")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addJobApplication", summary = "Record a walk-in or referral")
  ApplicantService.Application addApplication(
      @PathVariable UUID id, @RequestBody ApplicantService.Details in) {
    return applicants.add(id, in);
  }

  @GetMapping("/applications/{id}")
  @Operation(operationId = "getJobApplication", summary = "An application")
  ApplicantService.Application application(@PathVariable UUID id) {
    return applicants.get(id);
  }

  @PostMapping("/applications/{id}/stage")
  @Operation(operationId = "moveJobApplication", summary = "Move along the pipeline")
  ApplicantService.Application move(@PathVariable UUID id, @RequestBody StageRequest r) {
    return applicants.move(id, r.stage(), r.note());
  }

  @PostMapping("/applications/{id}/notes")
  @Operation(operationId = "noteJobApplication", summary = "Add a note")
  ApplicantService.Application note(@PathVariable UUID id, @RequestBody NoteRequest r) {
    return applicants.note(id, r.note());
  }

  @PostMapping(value = "/applications/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(operationId = "addJobApplicationFile", summary = "Attach a private file")
  ApplicantService.Application addFile(
      @PathVariable UUID id, @RequestParam String label, @RequestPart("file") MultipartFile file)
      throws IOException {
    return applicants.addFile(id, label, file.getOriginalFilename(), file.getBytes());
  }

  @GetMapping("/files/{id}/download")
  @Operation(operationId = "jobApplicationFileUrl", summary = "A 10-minute download link")
  Map<String, String> download(@PathVariable UUID id) {
    return Map.of("url", applicants.fileUrl(id));
  }

  @DeleteMapping("/applications/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "eraseJobApplication", summary = "Erase an applicant and their files")
  void erase(@PathVariable UUID id) {
    applicants.delete(id);
  }

  // ---- interviews

  @GetMapping("/interviewers")
  @Operation(operationId = "listInterviewers", summary = "Staff who can interview")
  List<InterviewService.Person> interviewers() {
    return interviews.interviewers();
  }

  @GetMapping("/interviews")
  @Operation(operationId = "listInterviews", summary = "Interviews with scorecards")
  List<InterviewService.Interview> interviewList(
      @RequestParam(required = false) UUID applicationId) {
    return interviews.list(applicationId);
  }

  @PostMapping("/applications/{id}/interviews")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "scheduleInterview", summary = "Schedule an interview")
  List<InterviewService.Interview> schedule(
      @PathVariable UUID id, @RequestBody InterviewService.Input in) {
    return interviews.schedule(id, in);
  }

  @PostMapping("/interviews/{id}/cancel")
  @Operation(operationId = "cancelInterview", summary = "Cancel an interview")
  List<InterviewService.Interview> cancel(@PathVariable UUID id) {
    return interviews.cancel(id);
  }

  // ---- offers and joining

  @GetMapping("/applications/{id}/joining")
  @Operation(operationId = "jobJoining", summary = "Offers and joining checklist")
  OfferService.Joining joining(@PathVariable UUID id) {
    return offers.forApplication(id);
  }

  @PostMapping("/applications/{id}/offers")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "prepareOffer", summary = "Prepare an offer letter")
  OfferService.Joining offer(@PathVariable UUID id, @RequestBody OfferService.Input in) {
    return offers.create(id, in);
  }

  @GetMapping("/offers/{id}")
  @Operation(operationId = "getOffer", summary = "An offer letter")
  OfferService.Offer getOffer(@PathVariable UUID id) {
    return offers.get(id);
  }

  @PutMapping("/offers/{id}")
  @Operation(operationId = "updateOffer", summary = "Change a draft offer")
  OfferService.Joining editOffer(@PathVariable UUID id, @RequestBody OfferService.Input in) {
    return offers.edit(id, in);
  }

  @PostMapping("/offers/{id}/approve")
  @PreAuthorize(APPROVER)
  @Operation(operationId = "approveOffer", summary = "Approve an offer")
  OfferService.Joining approveOffer(@PathVariable UUID id) {
    return offers.approve(id);
  }

  @PostMapping("/offers/{id}/answer")
  @Operation(operationId = "answerOffer", summary = "Record the candidate's reply")
  OfferService.Joining answer(@PathVariable UUID id, @RequestBody AnswerRequest r) {
    return offers.answer(id, r.accepted());
  }

  @PostMapping("/offers/{id}/withdraw")
  @Operation(operationId = "withdrawOffer", summary = "Take an offer back")
  OfferService.Joining withdraw(
      @PathVariable UUID id, @RequestBody ReasonRequest r, Authentication who) {
    return offers.withdraw(id, r.reason(), approver(who));
  }

  @PostMapping("/applications/{id}/items")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addJoiningItem", summary = "Add a checklist item")
  OfferService.Joining addItem(@PathVariable UUID id, @RequestBody ItemRequest r) {
    return offers.addItem(id, r.label(), r.stage(), r.required());
  }

  @PostMapping("/items/{id}")
  @Operation(operationId = "setJoiningItem", summary = "Done, waived or open")
  OfferService.Joining setItem(
      @PathVariable UUID id, @RequestBody ItemStatusRequest r, Authentication who) {
    return offers.setItem(id, r.status(), r.note(), approver(who));
  }

  @PostMapping("/applications/{id}/hire")
  @Operation(operationId = "hireApplicant", summary = "Create the staff record")
  ApplicantService.Application hire(@PathVariable UUID id, @RequestBody HireRequest r) {
    return offers.hire(id, r.joinDate(), r.department());
  }
}
