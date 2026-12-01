package com.shikshablox.modules.sis;

import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Names for the pickers that many screens need: any staff member may find a student or a colleague
 * by name. Only the name, number and class are given out.
 */
@RestController
@RequestMapping("/api/admin/v1/lookup")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Lookups")
class LookupController {

  record Pupil(
      UUID id, String name, String admissionNo, String classLabel, UUID sectionId, String house) {}

  record Group(UUID id, String label) {}

  record Person(UUID id, String name, String designation) {}

  private final JdbcClient jdbc;
  private final EntitlementService entitlements;

  LookupController(JdbcClient jdbc, EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.entitlements = entitlements;
  }

  @GetMapping("/students")
  @Operation(operationId = "lookupStudents", summary = "Find students by name, or list a class")
  List<Pupil> students(
      @RequestParam(required = false) String q, @RequestParam(required = false) UUID sectionId) {
    entitlements.requireModule(SisService.MODULE);
    boolean whole = sectionId != null;
    if (!whole && (q == null || q.trim().length() < 2)) {
      return List.of();
    }
    var query =
        jdbc.sql(
            "select st.id, st.name, st.admission_no, "
                + Inputs.CLASS_LABEL
                + ", c.id, st.house from student st"
                + Inputs.CURRENT_CLASS
                + " where st.status = 'ENROLLED'"
                + (whole
                    ? " and c.id = :section order by e.roll_no nulls last, st.name"
                    : " and (st.name ilike :q or st.admission_no ilike :q) order by st.name limit 20"));
    return (whole ? query.param("section", sectionId) : query.param("q", Inputs.like(q)))
        .query((rs, i) ->
            new Pupil(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, UUID.class),
                rs.getString(6)))
        .list();
  }

  @GetMapping("/sections")
  @Operation(operationId = "lookupSections", summary = "This year's classes")
  List<Group> sections() {
    entitlements.requireModule(SisService.MODULE);
    return jdbc.sql(
            "select c.id, c.grade || ' ' || c.section from class_section c join sis_settings y"
                + " on y.organization_id = c.organization_id and y.current_year = c.academic_year"
                + " order by c.grade_order, c.grade, c.section")
        .query((rs, i) -> new Group(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  @GetMapping("/staff")
  @Operation(operationId = "lookupStaff", summary = "Colleagues on the staff list")
  List<Person> staff() {
    return jdbc.sql(
            "select id, name, designation from staff where status = 'ACTIVE' order by name limit 500")
        .query((rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list();
  }
}
