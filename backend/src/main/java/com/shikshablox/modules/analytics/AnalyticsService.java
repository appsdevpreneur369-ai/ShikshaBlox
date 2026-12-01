package com.shikshablox.modules.analytics;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * The command centre and the report builder (M27). It only reads. A figure is shown only when the
 * school's plan has the module behind it and the person may see that kind of information.
 */
@Service
public class AnalyticsService {

  static final String MODULE = "ANALYTICS";
  private static final int LIMIT = 5000;

  /** A headline figure with what it counts and where to look. */
  public record Figure(
      String key, String label, String value, String definition, String link, boolean attention) {}

  public record Point(String label, double value, String shown) {}

  /** One series of bars; {@code unit} is "count", "percent" or "money". */
  public record Chart(
      String key, String title, String definition, String unit, List<Point> points) {}

  public record Flag(String student, String classLabel, String signal) {}

  public record Centre(
      Instant asOf, List<Figure> figures, List<Chart> charts, List<Flag> followUp) {}

  public record ColumnChoice(String key, String label, String type) {}

  public record DatasetChoice(
      String key, String label, boolean dated, boolean byClass, List<ColumnChoice> columns) {}

  public record Saved(
      UUID id,
      String name,
      String dataset,
      List<String> columns,
      UUID sectionId,
      Integer lastDays) {}

  public record Builder(List<DatasetChoice> datasets, List<Saved> saved) {}

  public record Query(
      String dataset, List<String> columns, UUID sectionId, LocalDate from, LocalDate to) {}

  public record Result(
      String dataset, List<ColumnChoice> columns, List<List<String>> rows, boolean cut) {}

  public record SaveInput(
      String name, String dataset, List<String> columns, UUID sectionId, Integer lastDays) {}

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;

  AnalyticsService(JdbcClient jdbc, AuditService audit, @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  private static boolean holds(String authority) {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(authority));
  }

  private boolean shows(String module, String permission) {
    return entitlements.hasModule(module) && (permission == null || holds(permission));
  }

  private long count(String sql, Object... params) {
    return jdbc.sql(sql).params(params).query(Long.class).single();
  }

  private List<Point> points(String sql, String unit, Object... params) {
    return jdbc.sql(sql)
        .params(params)
        .query((rs, i) -> {
          double v = rs.getDouble(2);
          return new Point(rs.getString(1), v, shown(v, unit));
        })
        .list();
  }

  static String shown(double value, String unit) {
    return switch (unit) {
      case "money" -> Inputs.rupees(Math.round(value));
      case "percent" -> Math.round(value * 10) / 10.0 + "%";
      default -> String.valueOf(Math.round(value));
    };
  }

  public Centre centre() {
    entitlements.requireModule(MODULE);
    LocalDate today = Inputs.today();
    List<Figure> figures = new ArrayList<>();
    List<Chart> charts = new ArrayList<>();
    List<Flag> followUp = new ArrayList<>();
    if (shows("SIS", null)) {
      figures.add(
          new Figure(
              "students",
              "Students enrolled",
              String.valueOf(count("select count(*) from student where status = 'ENROLLED'")),
              "Students with status Enrolled now.",
              "/students",
              false));
      charts.add(
          new Chart(
              "byClass",
              "Students by class",
              "Enrolled students in each class this year.",
              "count",
              points(
                  "select c.grade || ' ' || c.section, count(st.id) from student st"
                      + Inputs.CURRENT_CLASS
                      + " where st.status = 'ENROLLED' and c.id is not null group by c.id, c.grade, c.section, c.grade_order order by c.grade_order, c.section",
                  "count")));
    }
    if (shows("ATTENDANCE", null)) {
      long sections =
          count(
              "select count(*) from class_section c join sis_settings y on y.current_year = c.academic_year"
                  + " where exists (select 1 from student_enrolment e where e.class_section_id = c.id and e.academic_year = c.academic_year)");
      long marked =
          count(
              "select count(distinct class_section_id) from attendance_session where date = ?",
              today);
      var todayPercent =
          jdbc.sql(
                  "select round(count(*) filter (where m.status in ('P', 'L')) * 100.0 / nullif(count(*), 0), 1) from attendance_mark m join attendance_session s on s.id = m.session_id where s.date = ?")
              .param(today)
              .query((rs, i) -> rs.getString(1) == null ? "" : rs.getString(1))
              .single();
      figures.add(
          new Figure(
              "attendanceToday",
              "Present today",
              todayPercent.isEmpty() ? "Not marked" : todayPercent + "%",
              "Present or late, of all marks entered today.",
              "/attendance",
              false));
      figures.add(
          new Figure(
              "unmarked",
              "Classes not marked today",
              String.valueOf(Math.max(0, sections - marked)),
              "Classes with students and no attendance for today.",
              "/attendance",
              sections > marked));
      charts.add(
          new Chart(
              "attendanceTrend",
              "Attendance, recent school days",
              "Present or late as a share of marks, for the last 14 days on which attendance was taken.",
              "percent",
              points(
                  "select to_char(d, 'DD Mon'), p from (select s.date d, count(*) filter (where m.status in ('P', 'L')) * 100.0 / count(*) p"
                      + " from attendance_mark m join attendance_session s on s.id = m.session_id where s.date <= ? group by s.date order by s.date desc limit 14) x order by d",
                  "percent",
                  today)));
      jdbc.sql(
              "select st.name, "
                  + Inputs.CLASS_LABEL
                  + ", round(count(*) filter (where m.status in ('P', 'L')) * 100.0 / count(*), 0), count(*)"
                  + " from attendance_mark m join attendance_session s on s.id = m.session_id join student st on st.id = m.student_id"
                  + Inputs.CURRENT_CLASS
                  + " where st.status = 'ENROLLED' and s.date between ? and ? group by st.id, st.name, c.id, c.grade, c.section"
                  + " having count(*) >= 5 and count(*) filter (where m.status in ('P', 'L')) * 100.0 / count(*)"
                  + " < coalesce((select min_percent from attendance_settings), 75) order by 3, 1 limit 25")
          .params(today.minusDays(29), today)
          .query((rs, i) ->
              new Flag(
                  rs.getString(1),
                  rs.getString(2),
                  "Attendance "
                      + rs.getInt(3)
                      + "% over the last 30 days ("
                      + rs.getInt(4)
                      + " marks)"))
          .list()
          .forEach(followUp::add);
    }
    if (shows("FEES", "fees:collect") || shows("FEES", "fees:manage")) {
      figures.add(
          new Figure(
              "collected",
              "Collected this month",
              Inputs.rupees(
                  count(
                      "select coalesce(sum(amount_paise), 0) from fee_payment where status = 'VALID' and paid_on >= ?",
                      today.withDayOfMonth(1))),
              "Valid receipts dated this month, before refunds.",
              "/fees",
              false));
      long overdue =
          count(
              "select coalesce(sum(amount_paise - concession_paise - paid_paise), 0) from fee_charge where not cancelled and due_date < ?",
              today);
      figures.add(
          new Figure(
              "overdue",
              "Fees overdue",
              Inputs.rupees(overdue),
              "Unpaid amount of charges whose due date has passed.",
              "/fees",
              overdue > 0));
      charts.add(
          new Chart(
              "collection",
              "Collection by month",
              "Valid receipts in each of the last six months.",
              "money",
              points(
                  "select to_char(m, 'Mon YYYY'), coalesce((select sum(amount_paise) from fee_payment p where p.status = 'VALID' and date_trunc('month', p.paid_on) = m), 0)"
                      + " from generate_series(date_trunc('month', ?::date) - interval '5 months', date_trunc('month', ?::date), interval '1 month') m order by m",
                  "money",
                  today,
                  today)));
    }
    if (shows("ADMISSIONS_CRM", "admissions:manage")) {
      charts.add(
          new Chart(
              "funnel",
              "Admission pipeline",
              "Leads now at each stage.",
              "count",
              points(
                  "select initcap(replace(s, '_', ' ')), (select count(*) from admission_lead l where l.stage = s)"
                      + " from unnest(array['NEW', 'CONTACTED', 'VISIT_SCHEDULED', 'VISITED', 'APPLIED', 'OFFERED', 'ADMITTED', 'LOST']) with ordinality u(s, n) order by n",
                  "count")));
    }
    if (shows("EXAMS", "exams:manage")) {
      List<Point> classes =
          points(
              "with latest as (select id, components from exam where status = 'PUBLISHED' order by published_at desc limit 1)"
                  + " select c.grade || ' ' || c.section, avg(t.got * 100.0 / nullif(t.possible, 0)) from ("
                  + " select m.student_id,"
                  + " (select sum(value::numeric) from jsonb_each_text(m.marks)) got,"
                  + " (select sum((k ->> 'max')::numeric) from jsonb_array_elements(x.components) k) possible"
                  + " from exam_mark m join latest x on x.id = m.exam_id where m.code is null and m.marks <> '{}') t"
                  + " join student st on st.id = t.student_id"
                  + Inputs.CURRENT_CLASS
                  + " where c.id is not null group by c.id, c.grade, c.section, c.grade_order order by c.grade_order, c.section",
              "percent");
      if (!classes.isEmpty()) {
        charts.add(
            new Chart(
                "results",
                "Latest published exam: class average",
                "Average of subject marks as a share of the maximum; absent and exempt entries left out.",
                "percent",
                classes));
      }
    }
    waiting(
        figures,
        "FEES",
        "fees:approve",
        "concessions",
        "Concessions to approve",
        "select count(*) from fee_concession where status = 'PENDING'",
        "/fees");
    waiting(
        figures,
        "STAFF_HR",
        "hr:manage",
        "leave",
        "Staff leave to decide",
        "select count(*) from staff_leave where status = 'PENDING'",
        "/staff");
    waiting(
        figures,
        "CERTIFICATES",
        "certificates:manage",
        "certificates",
        "Certificates waiting",
        "select count(*) from certificate where status in ('REQUESTED', 'PENDING_APPROVAL')",
        "/certificates");
    waiting(
        figures,
        "TRIPS",
        "trips:approve",
        "trips",
        "Trips to approve",
        "select count(*) from trip where status = 'PROPOSED'",
        "/trips");
    waiting(
        figures,
        "INVENTORY",
        "purchase:approve",
        "purchases",
        "Purchase items to approve",
        "select (select count(*) from inv_requisition where status = 'SUBMITTED') + (select count(*) from inv_order where status = 'DRAFT')",
        "/inventory");
    waiting(
        figures,
        "FACILITIES",
        "facilities:manage",
        "repairs",
        "Repairs overdue",
        "select count(*) from fac_ticket where status not in ('RESOLVED', 'CANCELLED') and due_at < now()",
        "/facilities");
    waiting(
        figures,
        "LIBRARY",
        "library:manage",
        "books",
        "Library books overdue",
        "select count(*) from library_loan where returned_on is null and due_on < current_date",
        "/library");
    waiting(
        figures,
        "COMPLIANCE",
        "compliance:manage",
        "compliance",
        "Compliance items overdue",
        "select count(*) from compliance_item where active and due_date < current_date",
        "/compliance");
    return new Centre(Instant.now(), figures, charts, followUp);
  }

  private void waiting(
      List<Figure> figures,
      String module,
      String permission,
      String key,
      String label,
      String sql,
      String link) {
    if (shows(module, permission)) {
      long n = count(sql);
      figures.add(new Figure(key, label, String.valueOf(n), "Open now.", link, n > 0));
    }
  }

  // ------------------------------------------------------------------ report builder

  private void requireBuilder() {
    entitlements.requireModule(MODULE);
    if (!entitlements.hasFeature(MODULE, "report_builder")) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  private List<Datasets.Dataset> allowed() {
    return Datasets.ALL.stream().filter(d -> shows(d.module(), d.permission())).toList();
  }

  private Datasets.Dataset dataset(String key) {
    return allowed().stream()
        .filter(d -> d.key().equals(key))
        .findFirst()
        .orElseThrow(
            () -> ApiException.badRequest("invalid_value", "Choose a report you may see."));
  }

  private static ColumnChoice choice(Datasets.Column c) {
    return new ColumnChoice(c.key(), c.label(), c.type());
  }

  private static List<Datasets.Column> columns(Datasets.Dataset d, List<String> keys) {
    if (keys == null || keys.isEmpty()) {
      return d.columns();
    }
    return keys.stream()
        .distinct()
        .map(k ->
            d.columns().stream()
                .filter(c -> c.key().equals(k))
                .findFirst()
                .orElseThrow(() ->
                    ApiException.badRequest("invalid_value", "Choose columns from the list.")))
        .toList();
  }

  public Builder builder() {
    requireBuilder();
    List<DatasetChoice> sets =
        allowed().stream()
            .map(d ->
                new DatasetChoice(
                    d.key(),
                    d.label(),
                    d.dateSql() != null || d.from().contains(":from") || d.from().contains(":to"),
                    d.byClass(),
                    d.columns().stream().map(AnalyticsService::choice).toList()))
            .toList();
    List<String> visible = sets.stream().map(DatasetChoice::key).toList();
    List<Saved> saved =
        jdbc
            .sql(
                "select id, name, dataset, columns, section_id, last_days from analytics_report order by name")
            .query((rs, i) ->
                new Saved(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    List.of(rs.getString(4).split(",")),
                    rs.getObject(5, UUID.class),
                    (Integer) rs.getObject(6)))
            .list()
            .stream()
            .filter(s -> visible.contains(s.dataset()))
            .toList();
    return new Builder(sets, saved);
  }

  public Result run(Query q) {
    requireBuilder();
    Datasets.Dataset d = dataset(q.dataset());
    List<Datasets.Column> chosen = columns(d, q.columns());
    LocalDate to = q.to() == null ? Inputs.today() : q.to();
    LocalDate from = q.from() == null ? to.minusDays(364) : q.from();
    if (from.isAfter(to)) {
      throw ApiException.badRequest("invalid_value", "The first date is after the last.");
    }
    StringBuilder sql = new StringBuilder("select ");
    sql.append(String.join(", ", chosen.stream().map(Datasets.Column::sql).toList()))
        .append(" from")
        .append(d.from())
        .append(" where ")
        .append(d.where());
    Map<String, Object> params = new LinkedHashMap<>();
    if (d.dateSql() != null && (q.from() != null || q.to() != null)) {
      sql.append(" and ").append(d.dateSql()).append(" between :from and :to");
    }
    if (sql.indexOf(":from") >= 0) {
      params.put("from", from);
    }
    if (sql.indexOf(":to") >= 0) {
      params.put("to", to);
    }
    if (q.sectionId() != null) {
      if (!d.byClass()) {
        throw ApiException.badRequest("invalid_value", "This report is not by class.");
      }
      sql.append(" and c.id = :section");
      params.put("section", q.sectionId());
    }
    sql.append(" order by ").append(d.order()).append(" limit ").append(LIMIT + 1);
    List<List<String>> rows =
        jdbc.sql(sql.toString())
            .params(params)
            .query((rs, i) -> {
              List<String> row = new ArrayList<>(chosen.size());
              for (int n = 1; n <= chosen.size(); n++) {
                row.add(rs.getString(n));
              }
              return row;
            })
            .list();
    boolean cut = rows.size() > LIMIT;
    audit.record(
        "analytics.report_run",
        "analytics_report",
        d.key(),
        null,
        Map.of("rows", Math.min(rows.size(), LIMIT)));
    return new Result(
        d.key(),
        chosen.stream().map(AnalyticsService::choice).toList(),
        cut ? rows.subList(0, LIMIT) : rows,
        cut);
  }

  public Builder save(SaveInput in) {
    requireBuilder();
    Datasets.Dataset d = dataset(in.dataset());
    List<String> keys = columns(d, in.columns()).stream().map(Datasets.Column::key).toList();
    try {
      jdbc.sql(
              "insert into analytics_report (organization_id, name, dataset, columns, section_id, last_days, created_by) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              Inputs.req(in.name(), 80, "Report name"),
              d.key(),
              String.join(",", keys),
              d.byClass() ? in.sectionId() : null,
              in.lastDays() == null ? null : Inputs.between(in.lastDays(), 1, 3650, "Days"),
              TenantContext.userId().orElse(null))
          .update();
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a report with this name.");
    }
    return builder();
  }

  public Builder remove(UUID id) {
    requireBuilder();
    jdbc.sql("delete from analytics_report where id = ?").param(id).update();
    return builder();
  }
}
