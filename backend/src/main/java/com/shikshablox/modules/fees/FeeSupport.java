package com.shikshablox.modules.fees;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Lookups and checks shared by the fee services. */
@Component
class FeeSupport {

  static final String MODULE = "FEES";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  static final Set<String> MODES = Set.of("CASH", "UPI", "CHEQUE", "BANK", "CARD");

  record Settings(
      String receiptPrefix,
      String upiId,
      String upiPayee,
      String receiptNote,
      int graceDays,
      String lateFeeType,
      long lateFeePaise,
      long lateFeeCapPaise) {}

  record Pupil(UUID id, String name, String admissionNo, String classLabel, String grade) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  FeeSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
  }

  void requireModule() {
    entitlements.requireModule(MODULE);
  }

  boolean hasModule() {
    return entitlements.hasModule(MODULE);
  }

  boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  void require(String feature) {
    requireModule();
    if (!has(feature)) {
      throw new ApiException(
          org.springframework.http.HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  static LocalDate today() {
    return LocalDate.now(IST);
  }

  String year() {
    return jdbc.sql("select current_year from sis_settings")
        .query(String.class)
        .optional()
        .orElseGet(() -> {
          LocalDate d = today();
          int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
          return start + "-" + String.format("%02d", (start + 1) % 100);
        });
  }

  Settings settings() {
    return jdbc.sql("select * from fee_settings")
        .query((rs, i) ->
            new Settings(
                rs.getString("receipt_prefix"),
                rs.getString("upi_id"),
                rs.getString("upi_payee"),
                rs.getString("receipt_note"),
                rs.getInt("grace_days"),
                rs.getString("late_fee_type"),
                rs.getLong("late_fee_paise"),
                rs.getLong("late_fee_cap_paise")))
        .optional()
        .orElse(new Settings("FR-", null, null, null, 0, "NONE", 0, 0));
  }

  void ensureSettings() {
    jdbc.sql("insert into fee_settings (organization_id) values (?) on conflict do nothing")
        .param(TenantContext.requireOrganizationId())
        .update();
  }

  String schoolName() {
    return jdbc.sql("select name from organization where id = ?")
        .param(TenantContext.requireOrganizationId())
        .query(String.class)
        .single();
  }

  /** The UPI link for an amount, or null when the school has no UPI ID or the plan excludes it. */
  String upiLink(long paise, String note) {
    Settings s = settings();
    if (paise <= 0 || s.upiId() == null || !has("upi_link")) {
      return null;
    }
    return FeeMath.upiLink(
        s.upiId(), s.upiPayee() == null ? schoolName() : s.upiPayee(), paise, note);
  }

  Pupil pupil(UUID studentId) {
    return jdbc.sql(PUPIL + " where st.id = ?")
        .params(year(), studentId)
        .query(FeeSupport::pupil)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Student"));
  }

  static final String PUPIL =
      "select st.id, st.name, st.admission_no, c.grade || ' ' || c.section class_label, c.grade"
          + " from student st left join student_enrolment e on e.student_id = st.id and e.academic_year = ?"
          + " left join class_section c on c.id = e.class_section_id";

  static Pupil pupil(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
    return new Pupil(
        rs.getObject("id", UUID.class),
        rs.getString("name"),
        rs.getString("admission_no"),
        rs.getString("class_label"),
        rs.getString("grade"));
  }

  /**
   * Fees whose late fee the school removed by hand: it is not raised again. A late fee withdrawn
   * only because its receipt was cancelled does not count.
   */
  java.util.Set<UUID> waivedLateFees(UUID studentId) {
    return new java.util.HashSet<>(
        jdbc.sql(
                "select c.late_of from fee_charge c left join fee_payment p on p.id = c.source_payment_id"
                    + " where c.student_id = ? and c.late_of is not null and c.cancelled and coalesce(p.status, 'VALID') = 'VALID'")
            .param(studentId)
            .query(UUID.class)
            .list());
  }

  /** Names of staff, for "collected by" and "approved by". */
  Map<UUID, String> staffNames(List<UUID> ids) {
    Map<UUID, String> out = new java.util.HashMap<>();
    List<UUID> wanted = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
    if (!wanted.isEmpty()) {
      jdbc.sql("select id, display_name from app_user where id = any(?)")
          .param(wanted.toArray(UUID[]::new))
          .query((rs, i) -> out.put(rs.getObject(1, UUID.class), rs.getString(2)))
          .list();
    }
    return out;
  }

  // ------------------------------------------------------------------ input checks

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

  /** A positive amount in paise, at most ten crore rupees. */
  static long money(Long paise, String label) {
    if (paise == null || paise <= 0 || paise > 10_000_000_000L) {
      throw ApiException.badRequest("invalid_amount", "Enter a valid " + label + ".");
    }
    return paise;
  }

  static String mode(String v) {
    String m = v == null ? "" : v.toUpperCase(Locale.ROOT);
    if (!MODES.contains(m)) {
      throw ApiException.badRequest("invalid_mode", "Choose how the money was paid.");
    }
    return m;
  }
}
