package com.shikshablox.modules.alumni;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The alumni page of a school website. */
@RestController
@RequestMapping("/api/public/v1/alumni")
@Tag(name = "Alumni")
class AlumniPublicController {

  record Registration(
      String name,
      Integer batchYear,
      String phone,
      String email,
      String city,
      String occupation,
      String mentoringAreas,
      Boolean mayContact,
      Boolean consent,
      String website) {}

  record Coming(String name, String phone, Integer guests, String website) {}

  private final AlumniService alumni;

  AlumniPublicController(AlumniService alumni) {
    this.alumni = alumni;
  }

  @GetMapping
  @Operation(operationId = "alumniPage", summary = "Coming alumni events")
  AlumniService.PublicPage page(@RequestParam String host) {
    return alumni.page(host);
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(operationId = "registerAlumnus", summary = "Register as an alumnus")
  void register(
      @RequestParam String host,
      @RequestHeader(value = "X-Client-IP", required = false) String ip,
      @RequestBody Registration r) {
    alumni.register(
        host,
        new AlumniService.AlumInput(
            r.name(),
            r.batchYear(),
            r.phone(),
            r.email(),
            r.city(),
            r.occupation(),
            r.mentoringAreas(),
            r.mayContact()),
        r.consent(),
        r.website(),
        ip);
  }

  @PostMapping("/events/{id}/replies")
  @ResponseStatus(HttpStatus.ACCEPTED)
  @Operation(operationId = "replyToAlumniEvent", summary = "Say you are coming")
  void reply(
      @RequestParam String host,
      @PathVariable UUID id,
      @RequestHeader(value = "X-Client-IP", required = false) String ip,
      @RequestBody Coming r) {
    alumni.reply(host, id, r.name(), r.phone(), r.guests(), r.website(), ip);
  }
}
