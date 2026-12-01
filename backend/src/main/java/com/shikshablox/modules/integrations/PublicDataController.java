package com.shikshablox.modules.integrations;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.RateLimiter;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.Lazy;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only data for a school's own systems. The key travels in {@code X-Api-Key} and decides the
 * school; nothing in the address does.
 */
@RestController
@RequestMapping("/api/public/v1/integrations")
@Tag(name = "Data API")
class PublicDataController {

  private static final int PAGE = 500;

  record Page(int page, boolean more, List<Map<String, Object>> items) {}

  private record Caller(UUID school, UUID key, Set<String> scopes) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;
  private final RateLimiter limiter;

  PublicDataController(
      JdbcClient jdbc, @Lazy EntitlementService entitlements, RateLimiter limiter) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
    this.limiter = limiter;
  }

  private <T> T with(String key, String scope, Supplier<T> read) {
    if (key == null || !key.matches("sbk_[a-z0-9]{32}")) {
      throw unauthorized();
    }
    String hash = IntegrationService.hash(key);
    Caller caller =
        TenantContext.callAsSystem(
                "api key",
                () ->
                    jdbc.sql(
                            "select organization_id, id, scopes from integ_key where key_hash = ? and revoked_at is null")
                        .param(hash)
                        .query((rs, i) ->
                            new Caller(
                                rs.getObject(1, UUID.class),
                                rs.getObject(2, UUID.class),
                                Set.of(rs.getString(3).split(","))))
                        .optional())
            .orElseThrow(PublicDataController::unauthorized);
    if (!limiter.tryAcquire("api-key:" + caller.key(), 300, Duration.ofMinutes(10))) {
      throw ApiException.tooManyRequests();
    }
    return TenantContext.callInTenant(
        caller.school(),
        () -> {
          if (!entitlements.hasFeature(IntegrationService.MODULE, "api_access")) {
            throw unauthorized();
          }
          if (scope != null && !caller.scopes().contains(scope)) {
            throw new ApiException(
                HttpStatus.FORBIDDEN, "missing_scope", "This key may not read " + scope + ".");
          }
          jdbc.sql("update integ_key set last_used_at = now() where id = ?")
              .param(caller.key())
              .update();
          return read.get();
        });
  }

  private static ApiException unauthorized() {
    return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_key", "The API key is not valid.");
  }

  private Page page(int page, String sql, Object... params) {
    int p = Math.max(1, Math.min(page, 10_000));
    List<Map<String, Object>> rows =
        jdbc.sql(sql + " limit " + (PAGE + 1) + " offset " + (p - 1) * PAGE)
            .params(params)
            .query()
            .listOfRows();
    boolean more = rows.size() > PAGE;
    return new Page(p, more, more ? rows.subList(0, PAGE) : rows);
  }

  @GetMapping("/me")
  @Operation(operationId = "apiSchool", summary = "Which school a key belongs to")
  Map<String, Object> me(@RequestHeader(value = "X-Api-Key", required = false) String key) {
    return with(
        key,
        null,
        () ->
            jdbc.sql("select name as \"school\", slug as \"code\" from organization where id = ?")
                .param(TenantContext.requireOrganizationId())
                .query()
                .singleRow());
  }

  @GetMapping("/students")
  @Operation(operationId = "apiStudents", summary = "Students (students:read)")
  Page students(
      @RequestHeader(value = "X-Api-Key", required = false) String key,
      @RequestParam(defaultValue = "1") int page) {
    return with(
        key,
        "students:read",
        () ->
            page(
                page,
                "select st.id as \"id\", st.admission_no as \"admissionNo\", st.name as \"name\", st.status as \"status\", "
                    + Inputs.CLASS_LABEL
                    + " as \"class\" from student st"
                    + Inputs.CURRENT_CLASS
                    + " order by st.admission_no"));
  }

  @GetMapping("/guardians")
  @Operation(operationId = "apiGuardians", summary = "Parents (guardians:read)")
  Page guardians(
      @RequestHeader(value = "X-Api-Key", required = false) String key,
      @RequestParam(defaultValue = "1") int page) {
    return with(
        key,
        "guardians:read",
        () ->
            page(
                page,
                "select sg.student_id as \"studentId\", g.name as \"name\", g.phone as \"phone\", sg.is_primary as \"primary\""
                    + " from student_guardian sg join guardian g on g.id = sg.guardian_id join student s on s.id = sg.student_id"
                    + " where s.status = 'ENROLLED' order by s.admission_no, g.name"));
  }

  @GetMapping("/attendance")
  @Operation(operationId = "apiAttendance", summary = "A day's attendance (attendance:read)")
  Page attendance(
      @RequestHeader(value = "X-Api-Key", required = false) String key,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(defaultValue = "1") int page) {
    return with(
        key,
        "attendance:read",
        () ->
            page(
                page,
                "select m.student_id as \"studentId\", st.admission_no as \"admissionNo\", s.period as \"period\", m.status as \"status\""
                    + " from attendance_mark m join attendance_session s on s.id = m.session_id join student st on st.id = m.student_id"
                    + " where s.date = ? order by st.admission_no, s.period",
                date));
  }

  @GetMapping("/receipts")
  @Operation(operationId = "apiReceipts", summary = "Fee receipts (fees:read)")
  Page receipts(
      @RequestHeader(value = "X-Api-Key", required = false) String key,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(defaultValue = "1") int page) {
    return with(
        key,
        "fees:read",
        () ->
            page(
                page,
                "select p.receipt_no as \"receiptNo\", to_char(p.paid_on, 'YYYY-MM-DD') as \"paidOn\", p.mode as \"mode\", p.amount_paise as \"amountPaise\","
                    + " p.status as \"status\", p.student_id as \"studentId\" from fee_payment p where p.paid_on between ? and ? order by p.paid_on, p.receipt_no",
                from,
                to));
  }
}
