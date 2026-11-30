package com.shikshablox.modules.recruitment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings and input checks shared by the recruitment services. */
@Component
class RecruitmentSupport {

  static final String MODULE = "RECRUITMENT";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  record Item(String label, String stage, boolean required, String checkKind) {}

  record Settings(List<String> criteria, List<Item> checklist, String offerTemplate) {}

  static final Settings DEFAULTS =
      new Settings(
          List.of(
              "Subject or role knowledge",
              "Communication",
              "Classroom or work practice",
              "Child safety awareness",
              "Fit with the school"),
          List.of(
              new Item("Police verification", "PRE_JOINING", true, "POLICE"),
              new Item("First reference checked", "PRE_JOINING", true, "REFERENCE"),
              new Item("Second reference checked", "PRE_JOINING", false, "REFERENCE"),
              new Item("Medical fitness certificate", "PRE_JOINING", true, "MEDICAL"),
              new Item(
                  "Child safeguarding declaration signed", "PRE_JOINING", true, "SAFEGUARDING"),
              new Item(
                  "Identity, address and qualification documents seen", "PRE_JOINING", true, null),
              new Item("Studio sign-in created", "ONBOARDING", false, null),
              new Item("ID card issued", "ONBOARDING", false, null),
              new Item("Induction and policies walk-through", "ONBOARDING", false, null),
              new Item("Bank details collected for payroll", "ONBOARDING", false, null)),
          """
          {{today}}

          Dear {{name}},

          We are pleased to offer you the position of {{designation}} at {{school}}.

          Your date of joining will be {{joiningDate}}.
          Your gross salary will be {{monthlyPay}} a month, subject to statutory deductions.

          This offer depends on satisfactory police verification, references, medical fitness and the
          documents the school asks for.
          Please confirm your acceptance by {{respondBy}}.

          Yours sincerely,


          Principal, {{school}}
          """);

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;
  private final ObjectMapper json;

  RecruitmentSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements, ObjectMapper json) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
    this.json = json;
  }

  void requireModule() {
    entitlements.requireModule(MODULE);
  }

  boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  void require(String feature) {
    requireModule();
    if (!has(feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is part of recruitment, which your plan does not include.");
    }
  }

  static LocalDate today() {
    return LocalDate.now(IST);
  }

  String schoolName() {
    return jdbc.sql("select name from organization where id = ?")
        .param(TenantContext.requireOrganizationId())
        .query(String.class)
        .single();
  }

  Settings settings() {
    return jdbc.sql(
            "select criteria::text, checklist::text, offer_template from recruitment_settings")
        .query((rs, i) ->
            new Settings(
                read(rs.getString(1), new TypeReference<>() {}),
                read(rs.getString(2), new TypeReference<>() {}),
                rs.getString(3)))
        .optional()
        .orElse(DEFAULTS);
  }

  void ensureSettings() {
    jdbc.sql(
            "insert into recruitment_settings (organization_id, criteria, checklist, offer_template)"
                + " values (?, ?::jsonb, ?::jsonb, ?) on conflict do nothing")
        .params(
            TenantContext.requireOrganizationId(),
            write(DEFAULTS.criteria()),
            write(DEFAULTS.checklist()),
            DEFAULTS.offerTemplate())
        .update();
  }

  /** The next vacancy or applicant reference, such as VAC-0007. Call inside a transaction. */
  String nextReference(String prefix, String column) {
    ensureSettings();
    long n =
        jdbc.sql(
                "update recruitment_settings set "
                    + column
                    + " = "
                    + column
                    + " + 1 returning "
                    + column
                    + " - 1")
            .query(Long.class)
            .single();
    return prefix + String.format("%04d", n);
  }

  /** Adds a line to an application's timeline. */
  void event(UUID applicationId, String text) {
    jdbc.sql(
            "insert into job_application_event (organization_id, application_id, text, actor_id) values (?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            applicationId,
            text.length() > 500 ? text.substring(0, 500) : text,
            TenantContext.userId().orElse(null))
        .update();
  }

  String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  <T> T read(String value, TypeReference<T> type) {
    try {
      return json.readValue(value, type);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  static String req(String v, int max, String label) {
    String t = v == null ? "" : v.trim();
    if (t.isEmpty()) {
      throw ApiException.badRequest("missing_field", label + " is required.");
    }
    if (t.length() > max) {
      throw ApiException.badRequest("too_long", label + " is too long (max " + max + ").");
    }
    return t;
  }

  static String opt(String v, int max, String label) {
    return v == null || v.isBlank() ? null : req(v, max, label);
  }

  static String oneOf(String v, Set<String> allowed, String label) {
    String t = v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    if (!allowed.contains(t)) {
      throw ApiException.badRequest("invalid_value", "Choose a valid " + label + ".");
    }
    return t;
  }
}
