package com.shikshablox.modules.externalexams;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

/** Studio API for external exam entries (M45). */
@RestController
@RequestMapping("/api/admin/v1/external-exams")
@PreAuthorize("hasAuthority('exams:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "External exams")
class ExternalExamController {

  record LinesRequest(List<String> lines) {}

  record CsvRequest(String csv) {}

  record StatusRequest(String status) {}

  private final ExternalExamService ext;

  ExternalExamController(ExternalExamService ext) {
    this.ext = ext;
  }

  @GetMapping("/grades")
  @Operation(operationId = "extGrades", summary = "Classes of the year")
  List<String> grades() {
    return ext.grades();
  }

  @GetMapping
  @Operation(operationId = "extSessions", summary = "Entry sessions of the year")
  List<ExternalExamService.Session> sessions() {
    return ext.sessions();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "createExtSession", summary = "Open an entry session")
  ExternalExamService.Session create(@RequestBody ExternalExamService.SessionInput in) {
    return ext.saveSession(null, in);
  }

  @PutMapping("/{id}")
  @Operation(operationId = "updateExtSession", summary = "Change an entry session")
  ExternalExamService.Session update(
      @PathVariable UUID id, @RequestBody ExternalExamService.SessionInput in) {
    return ext.saveSession(id, in);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteExtSession", summary = "Delete an entry session")
  void delete(@PathVariable UUID id) {
    ext.deleteSession(id);
  }

  @PostMapping("/{id}/status")
  @Operation(operationId = "setExtStatus", summary = "Mark submitted or results out")
  ExternalExamService.Session status(@PathVariable UUID id, @RequestBody StatusRequest req) {
    return ext.setStatus(id, req.status());
  }

  @PostMapping("/{id}/subjects")
  @Operation(
      operationId = "addExtSubjects",
      summary = "Add subjects (code, name per line; * = compulsory)")
  ExternalExamService.Session addSubjects(@PathVariable UUID id, @RequestBody LinesRequest req) {
    return ext.addSubjects(id, req.lines());
  }

  @DeleteMapping("/subjects/{subjectId}")
  @Operation(operationId = "removeExtSubject", summary = "Remove a subject")
  ExternalExamService.Session removeSubject(@PathVariable UUID subjectId) {
    return ext.removeSubject(subjectId);
  }

  @PostMapping("/{id}/build")
  @Operation(
      operationId = "buildExtCandidates",
      summary = "Add the classes' students as candidates")
  List<ExternalExamService.Candidate> build(@PathVariable UUID id) {
    return ext.build(id);
  }

  @GetMapping("/{id}/candidates")
  @Operation(operationId = "extCandidates", summary = "Candidates with eligibility check")
  List<ExternalExamService.Candidate> candidates(@PathVariable UUID id) {
    return ext.candidates(id);
  }

  @PutMapping("/candidates/{candidateId}")
  @Operation(
      operationId = "updateExtCandidate",
      summary = "Subjects, category, access arrangements, fee")
  ExternalExamService.Candidate updateCandidate(
      @PathVariable UUID candidateId, @RequestBody ExternalExamService.CandidateInput in) {
    return ext.updateCandidate(candidateId, in);
  }

  @GetMapping(value = "/{id}/entry.csv", produces = "text/csv")
  @Operation(operationId = "extEntryFile", summary = "Entry file (CSV)")
  ResponseEntity<byte[]> entryFile(@PathVariable UUID id) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"exam-entries.csv\"")
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .body(("﻿" + ext.entryCsv(id)).getBytes(StandardCharsets.UTF_8));
  }

  @PostMapping("/{id}/rolls")
  @Operation(
      operationId = "importExtRolls",
      summary = "Import roll numbers (admission no, roll no)")
  ExternalExamService.ImportResult rolls(@PathVariable UUID id, @RequestBody CsvRequest req) {
    return ext.importRolls(id, req.csv());
  }

  @PostMapping("/{id}/results")
  @Operation(
      operationId = "importExtResults",
      summary = "Import results (roll no, subject code, marks, grade)")
  ExternalExamService.ImportResult results(@PathVariable UUID id, @RequestBody CsvRequest req) {
    return ext.importResults(id, req.csv());
  }

  @DeleteMapping("/{id}/imports")
  @Operation(
      operationId = "clearExtImports",
      summary = "Remove imported roll numbers and results (undo a wrong file)")
  ExternalExamService.Session clearImports(@PathVariable UUID id) {
    return ext.clearImports(id);
  }

  @GetMapping("/{id}/analysis")
  @Operation(operationId = "extAnalysis", summary = "Pass rate, subject averages, toppers")
  ExternalExamService.Analysis analysis(@PathVariable UUID id) {
    return ext.analysis(id);
  }
}
