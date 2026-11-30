package com.shikshablox.modules.recruitment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.shared.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/** Open positions on the school website and online applications (M39). */
@RestController
@Tag(name = "Careers")
class CareersController {

  private final ApplicantService applicants;
  private final ObjectMapper json;

  CareersController(ApplicantService applicants, ObjectMapper json) {
    this.applicants = applicants;
    this.json = json;
  }

  @GetMapping("/api/public/v1/careers")
  @Operation(operationId = "careers", summary = "Open positions at a school")
  ApplicantService.Careers careers(@RequestParam String host) {
    return applicants.careers(host);
  }

  /** Multipart: a {@code data} JSON field, a {@code resume} file and optionally a certificate. */
  @PostMapping(
      value = "/api/public/v1/careers/{vacancyId}/applications",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "applyForJob", summary = "Apply for a position")
  ApplicantService.Submitted apply(
      @PathVariable UUID vacancyId,
      @RequestParam String host,
      MultipartHttpServletRequest request,
      @RequestHeader(value = "X-Client-IP", required = false) String clientIp) {
    String data = request.getParameter("data");
    if (data == null || data.length() > 10_000) {
      throw ApiException.badRequest("invalid_application", "Please fill in the form.");
    }
    JsonNode body;
    ApplicantService.Details details;
    try {
      body = json.readTree(data);
      details =
          new ApplicantService.Details(
              text(body, "name"),
              text(body, "phone"),
              text(body, "email"),
              text(body, "qualification"),
              body.hasNonNull("experienceYears") && !body.get("experienceYears").asText().isBlank()
                  ? new java.math.BigDecimal(body.get("experienceYears").asText())
                  : null,
              text(body, "currentEmployer"),
              text(body, "message"),
              "WEBSITE",
              body.path("consent").asBoolean(false));
    } catch (IOException | NumberFormatException e) {
      throw ApiException.badRequest("invalid_application", "Please check the form.");
    }
    List<ApplicantService.IncomingFile> files = new ArrayList<>();
    add(files, request.getFile("resume"), "Résumé");
    add(files, request.getFile("certificate"), "Certificate");
    return applicants.apply(host, vacancyId, details, text(body, "website"), files, clientIp);
  }

  private static String text(JsonNode body, String field) {
    return body.hasNonNull(field) ? body.get(field).asText() : null;
  }

  private static void add(
      List<ApplicantService.IncomingFile> files, MultipartFile f, String label) {
    if (f == null || f.isEmpty()) {
      return;
    }
    if (f.getSize() > ApplicantService.MAX_FILE_BYTES) {
      throw ApiException.badRequest(
          "file_too_large", f.getOriginalFilename() + " is larger than 5 MB.");
    }
    try {
      files.add(new ApplicantService.IncomingFile(label, f.getOriginalFilename(), f.getBytes()));
    } catch (IOException e) {
      throw ApiException.badRequest("upload_failed", "The upload could not be read.");
    }
  }
}
