package com.shikshablox.modules.programmes;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Plan checks and who may touch which learner's work. */
@Component
class ProgrammeSupport {

  static final String MODULE = "INTL_PROGRAMMES";

  static final Set<String> PROGRAMMES = Set.of("PYP", "MYP", "DP", "CP", "CAMBRIDGE", "AP", "US");

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;

  ProgrammeSupport(JdbcClient jdbc, AuditService audit, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  void require(String feature) {
    entitlements.requireModule(MODULE);
    if (!entitlements.hasFeature(MODULE, feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "feature_not_in_plan", "This is not part of your plan.");
    }
  }

  static boolean coordinator() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("intl:manage"));
  }

  void coordinatorOnly() {
    if (!coordinator()) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "coordinator_only", "Only the programme coordinator can do this.");
    }
  }

  static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  static UUID org() {
    return TenantContext.requireOrganizationId();
  }

  /** Whether the signed-in person teaches or supervises anything of this learner. */
  boolean involved(UUID student) {
    return coordinator()
        || jdbc.sql(
                "select exists (select 1 from intl_enrolment e join intl_course c on c.id = e.course_id where e.student_id = :s and c.teacher_id = :me)"
                    + " or exists (select 1 from intl_project p where p.student_id = :s and p.supervisor_id = :me)"
                    + " or exists (select 1 from intl_activity a where a.student_id = :s and a.supervisor_id = :me)")
            .param("s", student)
            .param("me", me())
            .query(Boolean.class)
            .single();
  }

  /** The course of an enrolment, if the signed-in person may assess it; "not found" otherwise. */
  Assessed assessed(UUID enrolment) {
    return jdbc.sql(
            "select e.student_id, c.id, c.grading, array_to_string(c.boundaries, ','), c.teacher_id from intl_enrolment e join intl_course c on c.id = e.course_id where e.id = ?")
        .param(enrolment)
        .query((rs, i) ->
            new Assessed(
                enrolment,
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, UUID.class)))
        .optional()
        .filter(a -> coordinator() || (a.teacher() != null && a.teacher().equals(me())))
        .orElseThrow(() -> ApiException.notFound("Course"));
  }

  record Assessed(
      UUID enrolment, UUID student, UUID course, String grading, String boundaries, UUID teacher) {}

  void log(String action, String type, Object id) {
    audit.record(action, type, String.valueOf(id), null, null);
  }

  void log(String action, String type, Object id, Map<String, Object> detail) {
    audit.record(action, type, String.valueOf(id), null, detail);
  }
}
