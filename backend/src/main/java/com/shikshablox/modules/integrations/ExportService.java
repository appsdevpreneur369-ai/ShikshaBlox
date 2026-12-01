package com.shikshablox.modules.integrations;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * A bulk export in the shape of OneRoster 1.1 CSV (organisations, year, courses, classes, people
 * and enrolments) for learning systems. The receiving system's own requirements should be checked.
 */
@Service
class ExportService {

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;

  ExportService(JdbcClient jdbc, AuditService audit, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  static String cell(String v) {
    if (v == null) {
      return "";
    }
    String s = v.matches("(?s)^[=+\\-@\\t\\r].*") ? "'" + v : v;
    return s.matches("(?s).*[\",\\r\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
  }

  private static String line(Object... cells) {
    List<String> out = new ArrayList<>(cells.length);
    for (Object c : cells) {
      out.add(cell(c == null ? null : c.toString()));
    }
    return String.join(",", out) + "\r\n";
  }

  private String table(String header, String sql, Object... params) {
    StringBuilder b = new StringBuilder(header).append("\r\n");
    jdbc.sql(sql)
        .params(params)
        .query((rs, i) -> {
          Object[] cells = new Object[rs.getMetaData().getColumnCount()];
          for (int n = 0; n < cells.length; n++) {
            cells[n] = rs.getString(n + 1);
          }
          b.append(line(cells));
          return 0;
        })
        .list();
    return b.toString();
  }

  Map<String, String> oneRoster() {
    entitlements.requireModule(IntegrationService.MODULE);
    if (!entitlements.hasFeature(IntegrationService.MODULE, "oneroster_export")) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "feature_not_in_plan", "This is available on the Global plan.");
    }
    var org = TenantContext.requireOrganizationId();
    var year =
        jdbc.sql("select current_year from sis_settings")
            .query(String.class)
            .optional()
            .orElseThrow(
                () -> ApiException.conflict("no_classes", "Set up this year's classes first."));
    String now = Instant.now().toString();
    // The Indian school year "2026-27" runs from April to March.
    int first = Integer.parseInt(year.substring(0, 4));
    Map<String, String> files = new LinkedHashMap<>();
    files.put(
        "manifest.csv",
        "propertyName,value\r\nmanifest.version,1.0\r\noneroster.version,1.1\r\n"
            + "file.orgs,bulk\r\nfile.academicSessions,bulk\r\nfile.courses,bulk\r\n"
            + "file.classes,bulk\r\nfile.users,bulk\r\nfile.enrollments,bulk\r\n");
    files.put(
        "orgs.csv",
        table(
            "sourcedId,status,dateLastModified,name,type,identifier,parentSourcedId",
            "select id::text, 'active', ?, name, 'school', slug, null from organization where id = ?",
            now,
            org));
    files.put(
        "academicSessions.csv",
        "sourcedId,status,dateLastModified,title,type,startDate,endDate,parentSourcedId,schoolYear\r\n"
            + line(
                year,
                "active",
                now,
                year,
                "schoolYear",
                first + "-04-01",
                (first + 1) + "-03-31",
                null,
                first + 1));
    files.put(
        "courses.csv",
        table(
            "sourcedId,status,dateLastModified,schoolYearSourcedId,title,courseCode,grades,orgSourcedId,subjects",
            "select 'course-' || c.id, 'active', ?, ?, c.grade, c.grade, c.grade, ?, null from class_section c where c.academic_year = ? order by c.grade_order, c.section",
            now,
            year,
            org.toString(),
            year));
    files.put(
        "classes.csv",
        table(
            "sourcedId,status,dateLastModified,title,grades,courseSourcedId,classCode,classType,location,schoolSourcedId,termSourcedIds,subjects",
            "select c.id::text, 'active', ?, c.grade || ' ' || c.section, c.grade, 'course-' || c.id, c.section, 'homeroom', null, ?, ?, null from class_section c where c.academic_year = ? order by c.grade_order, c.section",
            now,
            org.toString(),
            year,
            year));
    files.put(
        "users.csv",
        table(
            "sourcedId,status,dateLastModified,enabledUser,orgSourcedIds,role,username,userIds,givenName,familyName,middleName,identifier,email,sms,phone,agentSourcedIds,grades,password",
            "select s.id::text, 'active', ?, 'true', ?, 'student', s.admission_no, null,"
                + " split_part(s.name, ' ', 1), case when position(' ' in s.name) > 0 then substr(s.name, position(' ' in s.name) + 1) else '-' end,"
                + " null, s.admission_no, null, null, null, null, c.grade, null"
                + " from student s join student_enrolment e on e.student_id = s.id and e.academic_year = ?"
                + " join class_section c on c.id = e.class_section_id where s.status = 'ENROLLED' order by c.grade_order, c.section, s.name",
            now,
            org.toString(),
            year));
    files.put(
        "enrollments.csv",
        table(
            "sourcedId,status,dateLastModified,classSourcedId,schoolSourcedId,userSourcedId,role,primary,beginDate,endDate",
            "select e.id::text, 'active', ?, e.class_section_id::text, ?, e.student_id::text, 'student', 'false', null, null"
                + " from student_enrolment e join student s on s.id = e.student_id where e.academic_year = ? and e.class_section_id is not null and s.status = 'ENROLLED'",
            now,
            org.toString(),
            year));
    audit.record("integrations.roster_exported", "organization", org.toString(), null, null);
    return files;
  }
}
