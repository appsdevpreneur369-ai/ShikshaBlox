package com.shikshablox.platform.shared.jobs;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /internal/jobs/tick}: called once a minute by Cloud Scheduler with a Google ID token
 * for the scheduler's service account. Runs the {@code @Scheduled} jobs that are due.
 *
 * <p>Answers 404 unless both {@code SB_JOBS_OIDC_AUDIENCE} and {@code SB_JOBS_OIDC_EMAIL} are set
 * and the token is a valid Google token for that audience and that service account.
 */
@RestController
class JobTickController {

  static final String PATH = "/internal/jobs/tick";
  private static final String GOOGLE_CERTS = "https://www.googleapis.com/oauth2/v3/certs";

  private final JobRunner runner;
  private final String audience;
  private final String email;
  private volatile JwtDecoder decoder;

  JobTickController(
      JobRunner runner,
      @Value("${shikshablox.jobs.oidc-audience:}") String audience,
      @Value("${shikshablox.jobs.oidc-email:}") String email) {
    this.runner = runner;
    this.audience = audience;
    this.email = email;
  }

  @PostMapping(PATH)
  ResponseEntity<Map<String, Object>> tick(
      @RequestHeader(name = "Authorization", required = false) String authorization) {
    if (!StringUtils.hasText(audience) || !StringUtils.hasText(email) || !verified(authorization)) {
      return ResponseEntity.notFound().build();
    }
    List<String> ran = runner.tick(Instant.now());
    return ResponseEntity.ok(Map.of("ran", ran));
  }

  private boolean verified(String authorization) {
    if (authorization == null || !authorization.startsWith("Bearer ")) {
      return false;
    }
    try {
      Jwt jwt = decoder().decode(authorization.substring(7).trim());
      return email.equalsIgnoreCase(jwt.getClaimAsString("email"))
          && Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"));
    } catch (JwtException e) {
      return false;
    }
  }

  private JwtDecoder decoder() {
    JwtDecoder d = decoder;
    if (d == null) {
      NimbusJwtDecoder n = NimbusJwtDecoder.withJwkSetUri(GOOGLE_CERTS).build();
      OAuth2TokenValidator<Jwt> aud =
          jwt ->
              jwt.getAudience() != null && jwt.getAudience().contains(audience)
                  ? OAuth2TokenValidatorResult.success()
                  : OAuth2TokenValidatorResult.failure(
                      new OAuth2Error("invalid_token", "audience", null));
      OAuth2TokenValidator<Jwt> issuer =
          jwt -> {
            String iss = jwt.getClaimAsString("iss");
            return "https://accounts.google.com".equals(iss) || "accounts.google.com".equals(iss)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "issuer", null));
          };
      n.setJwtValidator(
          new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), aud, issuer));
      decoder = d = n;
    }
    return d;
  }
}
