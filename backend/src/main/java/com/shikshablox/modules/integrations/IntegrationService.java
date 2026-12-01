package com.shikshablox.modules.integrations;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.identity.SecretCipher;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Keys and webhooks of a school. */
@Service
public class IntegrationService {

  static final String MODULE = "INTEGRATIONS";

  /** What a key may read. */
  static final Map<String, String> SCOPES =
      ordered(
          "students:read", "Students and their classes",
          "guardians:read", "Parent names and phone numbers",
          "attendance:read", "Daily attendance",
          "fees:read", "Fee receipts");

  /** Public event names and the recorded actions behind them. */
  static final Map<String, String> EVENTS =
      ordered(
          "student.added", "sis.student_created",
          "student.withdrawn", "sis.student_withdrawn",
          "attendance.marked", "attendance.marked",
          "payment.received", "fees.collected",
          "application.received", "admissions.application_submitted",
          "results.published", "exams.published",
          "certificate.issued", "certificates.issued");

  private static Map<String, String> ordered(String... pairs) {
    Map<String, String> m = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      m.put(pairs[i], pairs[i + 1]);
    }
    return java.util.Collections.unmodifiableMap(m);
  }

  public record Key(
      UUID id,
      String name,
      String prefix,
      List<String> scopes,
      Instant createdAt,
      Instant lastUsedAt,
      boolean revoked) {}

  public record Webhook(UUID id, String url, List<String> events, boolean active) {}

  public record Delivery(
      UUID id,
      String url,
      String event,
      String status,
      int attempts,
      Integer httpStatus,
      String error,
      Instant createdAt,
      Instant sentAt) {}

  public record Connector(String name, String use, String state) {}

  public record Home(
      boolean api,
      boolean webhooks,
      boolean export,
      Map<String, String> scopes,
      List<String> events,
      List<Key> keys,
      List<Webhook> hooks,
      List<Delivery> deliveries,
      List<Connector> connectors) {}

  /** A new key or signing secret, shown this once. */
  public record Issued(String secret, Home home) {}

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final SecretCipher cipher;

  IntegrationService(
      JdbcClient jdbc,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      SecretCipher cipher) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
    this.cipher = cipher;
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  static String random(int length) {
    StringBuilder s = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      s.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return s.toString();
  }

  static String hash(String key) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Instant instant(Timestamp t) {
    return t == null ? null : t.toInstant();
  }

  public Home home() {
    require();
    List<Key> keys =
        jdbc.sql(
                "select id, name, prefix, scopes, created_at, last_used_at, revoked_at is not null from integ_key order by created_at desc")
            .query((rs, i) ->
                new Key(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    Arrays.asList(rs.getString(4).split(",")),
                    rs.getTimestamp(5).toInstant(),
                    instant(rs.getTimestamp(6)),
                    rs.getBoolean(7)))
            .list();
    List<Webhook> hooks =
        jdbc.sql("select id, url, events, active from integ_webhook order by created_at")
            .query((rs, i) ->
                new Webhook(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    Arrays.asList(rs.getString(3).split(",")),
                    rs.getBoolean(4)))
            .list();
    List<Delivery> deliveries =
        jdbc.sql(
                "select d.id, w.url, d.event, d.status, d.attempts, d.http_status, d.error, d.created_at, d.sent_at"
                    + " from integ_delivery d join integ_webhook w on w.id = d.webhook_id order by d.created_at desc limit 50")
            .query((rs, i) ->
                new Delivery(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getInt(5),
                    (Integer) rs.getObject(6),
                    rs.getString(7),
                    rs.getTimestamp(8).toInstant(),
                    instant(rs.getTimestamp(9))))
            .list();
    String waiting = "Not connected: needs the provider account";
    return new Home(
        entitlements.hasFeature(MODULE, "api_access"),
        entitlements.hasFeature(MODULE, "webhooks"),
        entitlements.hasFeature(MODULE, "oneroster_export"),
        SCOPES,
        List.copyOf(EVENTS.keySet()),
        keys,
        hooks,
        deliveries,
        List.of(
            new Connector("Payment gateway", "Online fee payment", waiting),
            new Connector("WhatsApp and SMS", "Messages to parents", waiting),
            new Connector("Biometric and RFID devices", "Attendance and gate", waiting),
            new Connector(
                "Accounting (Tally)", "Fee and payroll books", "CSV export in Fees and Payroll"),
            new Connector("Video classes", "Live lessons", "Paste the meeting link in Learning"),
            new Connector("Single sign-on", "Staff sign-in with Google or Microsoft", waiting)));
  }

  private static String joined(List<String> chosen, Iterable<String> allowed, String label) {
    List<String> list = chosen == null ? List.of() : chosen.stream().distinct().toList();
    var ok = new java.util.HashSet<String>();
    allowed.forEach(ok::add);
    if (list.isEmpty() || !ok.containsAll(list)) {
      throw ApiException.badRequest("invalid_value", "Choose " + label + " from the list.");
    }
    return String.join(",", list);
  }

  public Issued createKey(String name, List<String> scopes) {
    require();
    entitlements.requireModule(MODULE);
    String label = Inputs.req(name, 80, "Name");
    String chosen = joined(scopes, SCOPES.keySet(), "what the key may read");
    long live =
        jdbc.sql("select count(*) from integ_key where revoked_at is null")
            .query(Long.class)
            .single();
    if (live >= 10) {
      throw ApiException.conflict("too_many", "Revoke a key first (ten at most).");
    }
    String key = "sbk_" + random(32);
    jdbc.sql(
            "insert into integ_key (organization_id, name, prefix, key_hash, scopes, created_by) values (?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            label,
            key.substring(0, 10),
            hash(key),
            chosen,
            TenantContext.userId().orElse(null))
        .update();
    audit.record(
        "integrations.key_created",
        "integ_key",
        key.substring(0, 10),
        null,
        Map.of("scopes", chosen));
    return new Issued(key, home());
  }

  public Home revokeKey(UUID id) {
    require();
    if (jdbc.sql("update integ_key set revoked_at = now() where id = ? and revoked_at is null")
            .param(id)
            .update()
        == 0) {
      throw ApiException.notFound("Key");
    }
    audit.record("integrations.key_revoked", "integ_key", id.toString(), null, null);
    return home();
  }

  public Issued addWebhook(String url, List<String> events) {
    require();
    String address = WebhookGuard.check(Inputs.req(url, 500, "Address")).toString();
    String chosen = joined(events, EVENTS.keySet(), "events");
    if (jdbc.sql("select count(*) from integ_webhook").query(Long.class).single() >= 5) {
      throw ApiException.conflict("too_many", "Remove a webhook first (five at most).");
    }
    String secret = "whs_" + random(32);
    jdbc.sql(
            "insert into integ_webhook (organization_id, url, events, secret, last_event)"
                // Only what happens from now on is sent.
                + " values (?, ?, ?, ?, (select coalesce(max(id), 0) from audit_log))")
        .params(TenantContext.requireOrganizationId(), address, chosen, cipher.encrypt(secret))
        .update();
    audit.record("integrations.webhook_added", "integ_webhook", address, null, null);
    return new Issued(secret, home());
  }

  public Home setWebhook(UUID id, boolean active) {
    require();
    if (jdbc.sql(
                "update integ_webhook set active = :active,"
                    // Switching on again starts from now, without a flood of old events.
                    + " last_event = case when :active and not active then (select coalesce(max(id), 0) from audit_log) else last_event end where id = :id")
            .param("active", active)
            .param("id", id)
            .update()
        == 0) {
      throw ApiException.notFound("Webhook");
    }
    audit.record("integrations.webhook_changed", "integ_webhook", id.toString(), null, null);
    return home();
  }

  public Home removeWebhook(UUID id) {
    require();
    jdbc.sql("delete from integ_webhook where id = ?").param(id).update();
    audit.record("integrations.webhook_removed", "integ_webhook", id.toString(), null, null);
    return home();
  }
}
