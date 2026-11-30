package com.shikshablox.modules.payroll;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings, JSON columns and input checks shared by the payroll services. */
@Component
class PayrollSupport {

  static final String MODULE = "PAYROLL";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  /** No single amount may exceed ten crore rupees. */
  static final long MAX_PAISE = 10_000_000_000L;

  /** Starting values: the new tax regime for salaried people. The school must confirm them. */
  static final List<PayrollMath.TaxSlab> DEFAULT_TAX_SLABS =
      List.of(
          slab(40_000_000L, 0),
          slab(80_000_000L, 5),
          slab(120_000_000L, 10),
          slab(160_000_000L, 15),
          slab(200_000_000L, 20),
          slab(240_000_000L, 25),
          slab(null, 30));

  private static PayrollMath.TaxSlab slab(Long upto, int pct) {
    return new PayrollMath.TaxSlab(upto, BigDecimal.valueOf(pct));
  }

  record Settings(
      String lopBasis,
      PayrollMath.Rules rules,
      PayrollMath.TaxRules tax,
      String employerPan,
      String employerTan,
      String pfCode,
      String esiCode,
      String confirmedBy,
      java.time.Instant confirmedAt) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;
  private final ObjectMapper json;

  PayrollSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements, ObjectMapper json) {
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
          "This feature is available on the Standard plan.");
    }
  }

  static LocalDate today() {
    return LocalDate.now(IST);
  }

  static YearMonth month(String value) {
    try {
      return YearMonth.parse(value == null ? "" : value.trim());
    } catch (DateTimeParseException e) {
      throw ApiException.badRequest("invalid_month", "Choose a month.");
    }
  }

  String schoolName() {
    return jdbc.sql("select name from organization where id = ?")
        .param(TenantContext.requireOrganizationId())
        .query(String.class)
        .single();
  }

  Settings settings() {
    return jdbc.sql(
            "select s.*, u.display_name confirmer from payroll_settings s left join app_user u on u.id = s.confirmed_by")
        .query((rs, i) ->
            new Settings(
                rs.getString("lop_basis"),
                new PayrollMath.Rules(
                    rs.getBoolean("pf_enabled"),
                    rs.getBigDecimal("pf_employee_pct"),
                    rs.getBigDecimal("pf_employer_pct"),
                    rs.getBigDecimal("pf_pension_pct"),
                    rs.getLong("pf_wage_ceiling"),
                    rs.getBoolean("pf_limit_to_ceiling"),
                    rs.getBoolean("esi_enabled"),
                    rs.getBigDecimal("esi_employee_pct"),
                    rs.getBigDecimal("esi_employer_pct"),
                    rs.getLong("esi_wage_limit"),
                    rs.getBoolean("pt_enabled"),
                    read(rs.getString("pt_slabs"), new TypeReference<>() {})),
                new PayrollMath.TaxRules(
                    rs.getLong("tax_standard_deduction"),
                    rs.getLong("tax_rebate_limit"),
                    rs.getLong("tax_rebate_max"),
                    rs.getBigDecimal("tax_cess_pct"),
                    read(rs.getString("tax_slabs"), new TypeReference<>() {})),
                rs.getString("employer_pan"),
                rs.getString("employer_tan"),
                rs.getString("pf_code"),
                rs.getString("esi_code"),
                rs.getString("confirmer"),
                rs.getTimestamp("confirmed_at") == null
                    ? null
                    : rs.getTimestamp("confirmed_at").toInstant()))
        .optional()
        .orElseGet(PayrollSupport::defaults);
  }

  private static Settings defaults() {
    return new Settings(
        "CALENDAR",
        new PayrollMath.Rules(
            false,
            new BigDecimal("12.00"),
            new BigDecimal("12.00"),
            new BigDecimal("8.33"),
            1_500_000,
            true,
            false,
            new BigDecimal("0.75"),
            new BigDecimal("3.25"),
            2_100_000,
            false,
            List.of()),
        new PayrollMath.TaxRules(
            7_500_000, 120_000_000, 6_000_000, new BigDecimal("4.00"), DEFAULT_TAX_SLABS),
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Creates the settings row and the usual pay components the first time payroll is used. */
  void ensureSetup() {
    var org = TenantContext.requireOrganizationId();
    jdbc.sql(
            "insert into payroll_settings (organization_id, tax_slabs) values (?, ?::jsonb) on conflict do nothing")
        .params(org, write(DEFAULT_TAX_SLABS))
        .update();
    if (jdbc.sql("select count(*) from pay_component").query(Long.class).single() > 0) {
      return;
    }
    record C(String code, String name, String kind, boolean pf, boolean esi) {}
    int order = 0;
    for (C c :
        List.of(
            new C("BASIC", "Basic pay", "EARNING", true, true),
            new C("DA", "Dearness allowance", "EARNING", true, true),
            new C("HRA", "House rent allowance", "EARNING", false, true),
            new C("CONV", "Conveyance allowance", "EARNING", false, true),
            new C("SPL", "Special allowance", "EARNING", false, true),
            new C("OTHD", "Other deduction", "DEDUCTION", false, false))) {
      jdbc.sql(
              "insert into pay_component (organization_id, code, name, kind, pf_wage, esi_wage, sort_order)"
                  + " values (?, ?, ?, ?, ?, ?, ?) on conflict do nothing")
          .params(org, c.code(), c.name(), c.kind(), c.pf(), c.esi(), order += 10)
          .update();
    }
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

  static long money(Long v, String label) {
    if (v == null || v < 0 || v > MAX_PAISE) {
      throw ApiException.badRequest("invalid_amount", "Enter a valid amount for " + label + ".");
    }
    return v;
  }

  /** A spreadsheet cell that cannot run as a formula. */
  static String cell(String v) {
    if (v == null) {
      return "";
    }
    String t = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    boolean quote = t.chars().anyMatch(ch -> ",\"\r\n".indexOf(ch) >= 0);
    return quote ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
  }

  /** Paise as rupees with two decimals, negative amounts included. */
  static String rupees(long paise) {
    return BigDecimal.valueOf(paise, 2).toPlainString();
  }
}
