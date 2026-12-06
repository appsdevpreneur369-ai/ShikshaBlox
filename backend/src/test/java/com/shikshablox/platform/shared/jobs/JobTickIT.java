package com.shikshablox.platform.shared.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import com.shikshablox.support.PostgresTestSupport;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "shikshablox.jobs.in-process=false",
      "shikshablox.jobs.oidc-audience=https://api.example.test",
      "shikshablox.jobs.oidc-email=scheduler@example.iam.gserviceaccount.com"
    })
class JobTickIT extends PostgresTestSupport {

  @Autowired TestRestTemplate http;
  @Autowired JobRunner runner;
  @Autowired ApplicationContext context;

  @Test
  void inProcessTimersAreOff() {
    assertThat(context.getBeanNamesForType(SchedulingConfig.class)).isEmpty();
  }

  @Test
  void runnerFindsEveryScheduledJob() {
    assertThat(runner.names())
        .contains(
            "BroadcastService.dispatch",
            "WebhookSender.everyMinute",
            "PublishingService.publishDue",
            "PublishingService.disclosureReminders",
            "RateLimiter.evictExpired",
            "FollowUpDigest.send",
            "ComplianceReminders.send",
            "SubscriptionService.syncAll");
  }

  @Test
  void firstTickRunsTheFrequentJobsWithoutErrors() {
    assertThat(runner.tick(Instant.now()))
        .contains(
            "BroadcastService.dispatch",
            "WebhookSender.everyMinute",
            "PublishingService.publishDue",
            "RateLimiter.evictExpired");
  }

  @Test
  void tickWithoutTokenIsNotFound() {
    var res = http.postForEntity(JobTickController.PATH, null, String.class);
    assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void tickWithForeignTokenIsNotFound() {
    HttpHeaders h = new HttpHeaders();
    h.setBearerAuth("eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl");
    var res = http.postForEntity(JobTickController.PATH, new HttpEntity<>(h), String.class);
    assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void tickPathOnlyAcceptsPost() {
    assertThat(
            http.getForEntity(JobTickController.PATH, String.class)
                .getStatusCode()
                .is4xxClientError())
        .isTrue();
  }
}
