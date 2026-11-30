package com.shikshablox.modules.staffhr;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Settings, lookups and input checks shared by the staff services. */
@Component
class HrSupport {

  static final String MODULE = "STAFF_HR";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  record Settings(
      String employeePrefix,
      Set<Integer> weeklyOffs,
      int leaveYearStart,
      boolean selfCheckin,
      BigDecimal latitude,
      BigDecimal longitude,
      int radiusM,
      LocalTime dayStarts,
      int lateAfterMinutes) {}

  /** The few facts about a person that attendance and leave need. */
  record Person(
      UUID id, UUID userId, String name, String status, LocalDate joined, LocalDate left) {

    boolean employedOn(LocalDate day) {
      return (joined == null || !day.isBefore(joined)) && (left == null || !day.isAfter(left));
    }
  }

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  HrSupport(JdbcClient jdbc, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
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

  Settings settings() {
    return jdbc.sql("select * from hr_settings")
        .query((rs, i) ->
            new Settings(
                rs.getString("employee_prefix"),
                new HashSet<>(Arrays.asList((Integer[]) rs.getArray("weekly_offs").getArray())),
                rs.getInt("leave_year_start"),
                rs.getBoolean("self_checkin"),
                rs.getBigDecimal("latitude"),
                rs.getBigDecimal("longitude"),
                rs.getInt("radius_m"),
                rs.getObject("day_starts", LocalTime.class),
                rs.getInt("late_after_minutes")))
        .optional()
        .orElse(new Settings("EMP-", Set.of(7), 4, false, null, null, 200, LocalTime.of(8, 0), 15));
  }

  void ensureSettings() {
    jdbc.sql("insert into hr_settings (organization_id) values (?) on conflict do nothing")
        .param(TenantContext.requireOrganizationId())
        .update();
  }

  Set<LocalDate> holidays(LocalDate from, LocalDate to) {
    return new HashSet<>(
        jdbc.sql("select date from hr_holiday where date between ? and ?")
            .params(from, to)
            .query(LocalDate.class)
            .list());
  }

  Person person(UUID staffId) {
    return jdbc.sql(
            "select id, user_id, name, status, join_date, exit_date from staff where id = ?")
        .param(staffId)
        .query(HrSupport::person)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Staff member"));
  }

  /** The staff record of the signed-in user. */
  Person me() {
    UUID user = TenantContext.userId().orElseThrow(ApiException::forbidden);
    return jdbc.sql(
            "select id, user_id, name, status, join_date, exit_date from staff where user_id = ? and status = 'ACTIVE'")
        .param(user)
        .query(HrSupport::person)
        .optional()
        .orElseThrow(() ->
            new ApiException(
                HttpStatus.NOT_FOUND,
                "no_staff_record",
                "Your sign-in is not linked to a staff record. Ask the HR office to link it."));
  }

  static Person person(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
    return new Person(
        rs.getObject(1, UUID.class),
        rs.getObject(2, UUID.class),
        rs.getString(3),
        rs.getString(4),
        rs.getObject(5, LocalDate.class),
        rs.getObject(6, LocalDate.class));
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
    String t = v == null ? "" : v.trim().toUpperCase(java.util.Locale.ROOT);
    if (!allowed.contains(t)) {
      throw ApiException.badRequest("invalid_value", "Choose a valid " + label + ".");
    }
    return t;
  }
}
