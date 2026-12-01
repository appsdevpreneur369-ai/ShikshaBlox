package com.shikshablox.modules.integrations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.identity.SecretCipher;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Turns recorded events into webhook deliveries and sends them. A payload names the event and the
 * record's id only; the receiver reads details through the API, with its own key.
 */
@Component
class WebhookSender {

  private static final Logger log = LoggerFactory.getLogger(WebhookSender.class);

  /** Minutes to wait after the first, second … failure; then the delivery is given up. */
  private static final int[] BACK_OFF = {1, 5, 30, 120, 720};

  private final JdbcClient jdbc;
  private final ObjectMapper json;
  private final EntitlementService entitlements;
  private final SecretCipher cipher;
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(5))
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  WebhookSender(
      JdbcClient jdbc,
      ObjectMapper json,
      @Lazy EntitlementService entitlements,
      SecretCipher cipher) {
    this.jdbc = jdbc;
    this.json = json;
    this.entitlements = entitlements;
    this.cipher = cipher;
  }

  @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
  void everyMinute() {
    List<UUID> schools =
        TenantContext.callAsSystem(
            "webhook dispatch",
            () ->
                jdbc.sql("select distinct organization_id from integ_webhook where active")
                    .query(UUID.class)
                    .list());
    for (UUID school : schools) {
      try {
        TenantContext.callInTenant(
            school,
            () -> {
              dispatch();
              return null;
            });
      } catch (RuntimeException e) {
        log.warn("Webhook dispatch failed for school {}: {}", school, e.getMessage());
      }
    }
  }

  /** Queues new events and sends what is due, for the current school. */
  void dispatch() {
    if (!entitlements.hasFeature(IntegrationService.MODULE, "webhooks")) {
      return;
    }
    queue();
    send();
  }

  private void queue() {
    record Hook(UUID id, List<String> events, long after) {}
    List<Hook> hooks =
        jdbc.sql("select id, events, last_event from integ_webhook where active")
            .query((rs, i) ->
                new Hook(
                    rs.getObject(1, UUID.class),
                    List.of(rs.getString(2).split(",")),
                    rs.getLong(3)))
            .list();
    UUID school = TenantContext.requireOrganizationId();
    for (Hook hook : hooks) {
      Map<String, String> byAction = new LinkedHashMap<>();
      hook.events().forEach(e -> byAction.put(IntegrationService.EVENTS.get(e), e));
      record Row(long id, String action, String type, String entity, Instant at) {}
      // A short delay lets transactions that took an earlier number finish first.
      List<Row> rows =
          jdbc.sql(
                  "select id, action, entity_type, entity_id, occurred_at from audit_log where organization_id = :school and id > :after"
                      + " and action in (:actions) and occurred_at < now() - interval '2 seconds' order by id limit 200")
              .param("school", school)
              .param("after", hook.after())
              .param("actions", byAction.keySet())
              .query((rs, i) ->
                  new Row(
                      rs.getLong(1),
                      rs.getString(2),
                      rs.getString(3),
                      rs.getString(4),
                      rs.getTimestamp(5).toInstant()))
              .list();
      for (Row r : rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", hook.id() + ":" + r.id());
        body.put("event", byAction.get(r.action()));
        body.put("occurredAt", r.at().toString());
        body.put("recordType", r.type());
        body.put("recordId", r.entity());
        jdbc.sql(
                "insert into integ_delivery (organization_id, webhook_id, audit_id, event, body) values (?, ?, ?, ?, ?) on conflict (webhook_id, audit_id) do nothing")
            .params(school, hook.id(), r.id(), byAction.get(r.action()), write(body))
            .update();
        jdbc.sql("update integ_webhook set last_event = greatest(last_event, ?) where id = ?")
            .params(r.id(), hook.id())
            .update();
      }
    }
  }

  private String write(Object o) {
    try {
      return json.writeValueAsString(o);
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private void send() {
    record Due(UUID id, String event, String body, int attempts, String url, String secret) {}
    // Claiming moves the next try forward, so two senders cannot take the same delivery.
    List<Due> due =
        jdbc.sql(
                "with claimed as (update integ_delivery set next_try_at = now() + interval '5 minutes' where id in ("
                    + " select d.id from integ_delivery d join integ_webhook w on w.id = d.webhook_id"
                    + " where d.status = 'PENDING' and w.active and d.next_try_at <= now() order by d.created_at limit 20 for update of d skip locked)"
                    + " returning id, event, body, attempts, webhook_id)"
                    + " select c.id, c.event, c.body, c.attempts, w.url, w.secret from claimed c join integ_webhook w on w.id = c.webhook_id")
            .query((rs, i) ->
                new Due(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getInt(4),
                    rs.getString(5),
                    rs.getString(6)))
            .list();
    for (Due d : due) {
      Integer status = null;
      String error = null;
      try {
        status = post(d.url(), d.event(), d.body(), cipher.decrypt(d.secret()));
        if (status < 200 || status >= 300) {
          error = "The receiver answered " + status + ".";
        }
      } catch (ApiException e) {
        error = e.getMessage();
      } catch (java.io.IOException e) {
        error = "The address could not be reached.";
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
      int attempts = d.attempts() + 1;
      boolean ok = error == null;
      boolean give = !ok && attempts > BACK_OFF.length;
      jdbc.sql(
              "update integ_delivery set status = ?, attempts = ?, http_status = ?, error = ?, sent_at = case when ? then now() end,"
                  + " next_try_at = now() + make_interval(mins => ?) where id = ?")
          .params(
              ok ? "SENT" : give ? "FAILED" : "PENDING",
              attempts,
              status,
              error,
              ok,
              ok || give ? 0 : BACK_OFF[attempts - 1],
              d.id())
          .update();
    }
  }

  static String signature(String secret, String body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return "sha256="
          + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private int post(String url, String event, String body, String secret)
      throws java.io.IOException, InterruptedException {
    URI uri = WebhookGuard.check(url);
    try {
      for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
        if (!WebhookGuard.isPublic(a)) {
          throw ApiException.badRequest(
              "invalid_url", "The address points inside a private network.");
        }
      }
    } catch (UnknownHostException e) {
      throw ApiException.badRequest("invalid_url", "The host name could not be found.");
    }
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .header("User-Agent", "ShikshaBlox-Webhooks/1")
            .header("X-ShikshaBlox-Event", event)
            .header("X-ShikshaBlox-Signature", signature(secret, body))
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
  }
}
