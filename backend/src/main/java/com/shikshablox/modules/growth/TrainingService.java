package com.shikshablox.modules.growth;

import static com.shikshablox.modules.growth.GrowthSupport.hours;
import static com.shikshablox.modules.growth.GrowthSupport.oneOf;
import static com.shikshablox.modules.growth.GrowthSupport.opt;
import static com.shikshablox.modules.growth.GrowthSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The training catalogue, development records and who is due for required training. */
@Service
public class TrainingService {

  static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
  private static final Set<String> CATEGORIES =
      Set.of(
          "SAFEGUARDING",
          "FIRST_AID",
          "SAFETY",
          "SUBJECT",
          "TEACHING",
          "LEADERSHIP",
          "COMPLIANCE",
          "OTHER");
  private static final Set<String> AUDIENCES = Set.of("NONE", "ALL", "TEACHING", "NON_TEACHING");

  public record Course(
      UUID id,
      String title,
      String provider,
      String category,
      BigDecimal hours,
      Integer validMonths,
      String mandatoryFor,
      boolean active) {}

  public record CourseInput(
      String title,
      String provider,
      String category,
      BigDecimal hours,
      Integer validMonths,
      String mandatoryFor,
      Boolean active) {}

  /** With a course chosen, the title, category and hours come from it unless given. */
  public record RecordInput(
      UUID courseId,
      String title,
      String category,
      String provider,
      LocalDate completedOn,
      BigDecimal hours,
      LocalDate expiresOn,
      String note) {}

  public record Training(
      UUID id,
      UUID staffId,
      String staffName,
      String title,
      String category,
      String provider,
      LocalDate completedOn,
      BigDecimal hours,
      LocalDate expiresOn,
      String note,
      String status,
      String decisionNote,
      String fileName) {}

  public record Due(
      UUID staffId,
      String staffName,
      UUID courseId,
      String course,
      String standing,
      LocalDate expiresOn) {}

  public record Hours(UUID staffId, String staffName, boolean teaching, BigDecimal hours) {}

  public record Summary(
      BigDecimal targetHours, int yearStart, LocalDate from, List<Hours> hours, List<Due> due) {}

  public record SettingsInput(BigDecimal targetHours, Integer yearStart) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final MediaService media;
  private final GrowthSupport support;

  TrainingService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      MediaService media,
      GrowthSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.media = media;
    this.support = support;
  }

  // ------------------------------------------------------------------ catalogue and settings

  public List<Course> courses() {
    support.require("training_catalogue");
    return jdbc.sql("select * from training_course order by active desc, title")
        .query(TrainingService::course)
        .list();
  }

  private static Course course(ResultSet rs, int i) throws SQLException {
    return new Course(
        rs.getObject("id", UUID.class),
        rs.getString("title"),
        rs.getString("provider"),
        rs.getString("category"),
        rs.getBigDecimal("hours"),
        (Integer) rs.getObject("valid_months"),
        rs.getString("mandatory_for"),
        rs.getBoolean("active"));
  }

  public List<Course> saveCourse(UUID id, CourseInput in) {
    support.require("training_catalogue");
    String title = req(in.title(), 120, "Course title");
    String category = oneOf(in.category(), CATEGORIES, "category");
    String audience =
        in.mandatoryFor() == null ? "NONE" : oneOf(in.mandatoryFor(), AUDIENCES, "audience");
    if (in.validMonths() != null && (in.validMonths() < 1 || in.validMonths() > 120)) {
      throw ApiException.badRequest("invalid_value", "Validity runs from 1 to 120 months.");
    }
    BigDecimal length = hours(in.hours() == null ? BigDecimal.ZERO : in.hours());
    String provider = opt(in.provider(), 120, "Provider");
    boolean active = !Boolean.FALSE.equals(in.active());
    try {
      if (id == null) {
        jdbc.sql(
                "insert into training_course (organization_id, title, provider, category, hours, valid_months, mandatory_for, active) values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                title,
                provider,
                category,
                length,
                in.validMonths(),
                audience,
                active)
            .update();
      } else if (jdbc.sql(
                  "update training_course set title = ?, provider = ?, category = ?, hours = ?, valid_months = ?, mandatory_for = ?, active = ? where id = ?")
              .params(title, provider, category, length, in.validMonths(), audience, active, id)
              .update()
          == 0) {
        throw ApiException.notFound("Course");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a course with that title.");
    }
    audit.record("growth.course_saved", "training_course", title, null, null);
    return courses();
  }

  public Summary saveSettings(SettingsInput in) {
    support.require("cpd_records");
    BigDecimal target = hours(in.targetHours());
    int month = in.yearStart() == null ? 4 : in.yearStart();
    if (month < 1 || month > 12) {
      throw ApiException.badRequest("invalid_value", "Choose the month the training year starts.");
    }
    jdbc.sql(
            "insert into growth_settings (organization_id, cpd_target_hours, year_start) values (?, ?, ?)"
                + " on conflict (organization_id) do update set cpd_target_hours = excluded.cpd_target_hours, year_start = excluded.year_start, updated_at = now()")
        .params(TenantContext.requireOrganizationId(), target, month)
        .update();
    audit.record("growth.settings_saved", "growth_settings", "settings", null, null);
    return summary();
  }

  public List<Course> deleteCourse(UUID id) {
    support.require("training_catalogue");
    try {
      if (jdbc.sql("delete from training_course where id = ?").param(id).update() == 0) {
        throw ApiException.notFound("Course");
      }
    } catch (org.springframework.dao.DataIntegrityViolationException e) {
      throw ApiException.conflict(
          "in_use", "There are training records for this course. Stop offering it instead.");
    }
    audit.record("growth.course_deleted", "training_course", id.toString(), null, null);
    return courses();
  }

  // ------------------------------------------------------------------ records

  private static final String RECORDS =
      "select r.*, s.name staff_name from training_record r join staff s on s.id = r.staff_id";

  private static Training training(ResultSet rs, int i) throws SQLException {
    return new Training(
        rs.getObject("id", UUID.class),
        rs.getObject("staff_id", UUID.class),
        rs.getString("staff_name"),
        rs.getString("title"),
        rs.getString("category"),
        rs.getString("provider"),
        rs.getObject("completed_on", LocalDate.class),
        rs.getBigDecimal("hours"),
        rs.getObject("expires_on", LocalDate.class),
        rs.getString("note"),
        rs.getString("status"),
        rs.getString("decision_note"),
        rs.getString("file_name"));
  }

  /** Records waiting for HR, or one person's records. */
  public List<Training> records(String status, UUID staffId) {
    support.require("cpd_records");
    StringBuilder sql = new StringBuilder(RECORDS + " where true");
    List<Object> params = new ArrayList<>();
    if (status != null && !status.isBlank()) {
      sql.append(" and r.status = ?");
      params.add(oneOf(status, Set.of("PENDING", "VERIFIED", "REJECTED"), "status"));
    }
    if (staffId != null) {
      sql.append(" and r.staff_id = ?");
      params.add(staffId);
    }
    sql.append(" order by r.completed_on desc, s.name limit 500");
    return jdbc.sql(sql.toString()).params(params).query(TrainingService::training).list();
  }

  List<Training> of(UUID staffId) {
    return jdbc.sql(RECORDS + " where r.staff_id = ? order by r.completed_on desc limit 200")
        .param(staffId)
        .query(TrainingService::training)
        .list();
  }

  private UUID insert(UUID staffId, RecordInput in, String status) {
    Course course =
        in.courseId() == null
            ? null
            : jdbc.sql("select * from training_course where id = ?")
                .param(in.courseId())
                .query(TrainingService::course)
                .optional()
                .orElseThrow(() -> ApiException.notFound("Course"));
    String title =
        req(blank(in.title()) && course != null ? course.title() : in.title(), 120, "Title");
    String category =
        course != null && blank(in.category())
            ? course.category()
            : oneOf(in.category(), CATEGORIES, "category");
    BigDecimal length = hours(in.hours() == null && course != null ? course.hours() : in.hours());
    LocalDate done = in.completedOn();
    if (done == null
        || done.isAfter(GrowthSupport.today())
        || done.isBefore(GrowthSupport.today().minusYears(15))) {
      throw ApiException.badRequest("invalid_date", "Enter the date it was completed.");
    }
    LocalDate expires =
        in.expiresOn() != null
            ? in.expiresOn()
            : GrowthRules.expiry(done, course == null ? null : course.validMonths());
    if (expires != null && expires.isBefore(done)) {
      throw ApiException.badRequest("invalid_date", "The expiry date is before the completion.");
    }
    return jdbc.sql(
            "insert into training_record (organization_id, staff_id, course_id, title, category, provider, completed_on, hours, expires_on, note, status, added_by, decided_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
        .params(
            TenantContext.requireOrganizationId(),
            staffId,
            in.courseId(),
            title,
            category,
            blank(in.provider()) && course != null
                ? course.provider()
                : opt(in.provider(), 120, "Provider"),
            done,
            length,
            expires,
            opt(in.note(), 300, "Note"),
            status,
            support.me(),
            status.equals("VERIFIED") ? support.me() : null)
        .query(UUID.class)
        .single();
  }

  private static boolean blank(String v) {
    return v == null || v.isBlank();
  }

  /**
   * HR records training for one or more people. The entry is verified at once, except HR's own,
   * which someone else has to check.
   */
  public List<Training> record(List<UUID> staffIds, RecordInput in) {
    support.require("cpd_records");
    Set<UUID> people = new LinkedHashSet<>(staffIds == null ? List.of() : staffIds);
    if (people.isEmpty() || people.size() > 300) {
      throw ApiException.badRequest("missing_field", "Choose the people who attended.");
    }
    UUID mine = support.myStaffId();
    tx.executeWithoutResult(t -> {
      for (UUID staff : people) {
        if (jdbc.sql("select count(*) from staff where id = ?")
                .param(staff)
                .query(Long.class)
                .single()
            == 0) {
          throw ApiException.notFound("Staff member");
        }
        insert(staff, in, staff.equals(mine) ? "PENDING" : "VERIFIED");
      }
      audit.record(
          "growth.training_recorded",
          "training_record",
          "bulk",
          null,
          Map.of("people", people.size()));
    });
    return records(null, null);
  }

  /** A person adds their own training; it counts once HR has verified it. */
  UUID addOwn(UUID staffId, RecordInput in) {
    support.require("cpd_records");
    UUID id = insert(staffId, in, "PENDING");
    audit.record("growth.training_added", "training_record", id.toString(), null, null);
    return id;
  }

  public Training decide(UUID id, String decision, String note) {
    support.require("cpd_records");
    String to = oneOf(decision, Set.of("VERIFIED", "REJECTED"), "decision");
    String why = opt(note, 200, "Note");
    if (to.equals("REJECTED") && why == null) {
      throw ApiException.badRequest("missing_field", "Say why it is not accepted.");
    }
    Training r = one(id);
    if (r.staffId().equals(support.myStaffId())) {
      throw ApiException.conflict(
          "own_record", "Someone else has to check your own training record.");
    }
    jdbc.sql(
            "update training_record set status = ?, decision_note = ?, decided_by = ? where id = ?")
        .params(to, why, support.me(), id)
        .update();
    audit.record(
        "growth.training_" + to.toLowerCase(java.util.Locale.ROOT),
        "training_record",
        id.toString(),
        null,
        null);
    return one(id);
  }

  Training one(UUID id) {
    return jdbc.sql(RECORDS + " where r.id = ?")
        .param(id)
        .query(TrainingService::training)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Training record"));
  }

  void delete(Training r) {
    String key =
        jdbc.sql("delete from training_record where id = ? returning coalesce(file_key, '')")
            .param(r.id())
            .query(String.class)
            .single();
    if (!key.isEmpty()) {
      media.deletePrivate(List.of(key));
    }
    audit.record("growth.training_removed", "training_record", r.id().toString(), null, null);
  }

  public void remove(UUID id) {
    support.require("cpd_records");
    delete(one(id));
  }

  Training attach(UUID id, String filename, byte[] content) {
    MediaService.StoredFile f =
        media.storePrivate("growth/certificates", filename, content, MAX_FILE_BYTES);
    String old =
        jdbc.sql("select coalesce(file_key, '') from training_record where id = ?")
            .param(id)
            .query(String.class)
            .single();
    jdbc.sql("update training_record set file_name = ?, file_key = ? where id = ?")
        .params(f.filename(), f.storageKey(), id)
        .update();
    if (!old.isEmpty()) {
      media.deletePrivate(List.of(old));
    }
    audit.record("growth.certificate_added", "training_record", id.toString(), null, null);
    return one(id);
  }

  public Training upload(UUID id, String filename, byte[] content) {
    support.require("cpd_records");
    one(id);
    return attach(id, filename, content);
  }

  String url(UUID id) {
    record F(String key, String name) {}
    F f =
        jdbc.sql(
                "select file_key, file_name from training_record where id = ? and file_key is not null")
            .param(id)
            .query((rs, i) -> new F(rs.getString(1), rs.getString(2)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Certificate"));
    return media.signedPrivateUrl(f.key(), f.name());
  }

  public String certificateUrl(UUID id) {
    support.require("cpd_records");
    return url(id);
  }

  // ------------------------------------------------------------------ hours and what is due

  BigDecimal verifiedHours(UUID staffId, LocalDate from) {
    return jdbc.sql(
            "select coalesce(sum(hours), 0) from training_record where staff_id = ? and status = 'VERIFIED' and completed_on >= ?")
        .params(staffId, from)
        .query(BigDecimal.class)
        .single();
  }

  /** Required courses that are missing, lapsed or about to lapse, for current staff. */
  List<Due> due(UUID onlyStaff) {
    List<Course> required =
        jdbc.sql(
                "select * from training_course where active and mandatory_for <> 'NONE' order by title")
            .query(TrainingService::course)
            .list();
    record Held(List<LocalDate> expiries, boolean[] forever) {}
    Map<String, Held> held = new HashMap<>();
    jdbc.sql(
            "select staff_id, course_id, expires_on from training_record where status = 'VERIFIED' and course_id is not null")
        .query((rs, i) -> {
          Held h =
              held.computeIfAbsent(
                  rs.getString(1) + rs.getString(2),
                  k -> new Held(new ArrayList<>(), new boolean[1]));
          LocalDate e = rs.getObject(3, LocalDate.class);
          if (e == null) {
            h.forever()[0] = true;
          } else {
            h.expiries().add(e);
          }
          return null;
        })
        .list();
    record Who(UUID id, String name, boolean teaching) {}
    List<Who> people =
        jdbc.sql("select id, name, teaching from staff where status = 'ACTIVE' order by name")
            .query(
                (rs, i) -> new Who(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)))
            .list();
    List<Due> out = new ArrayList<>();
    for (Who w : people) {
      if (onlyStaff != null && !onlyStaff.equals(w.id())) {
        continue;
      }
      for (Course c : required) {
        boolean applies =
            c.mandatoryFor().equals("ALL") || c.mandatoryFor().equals("TEACHING") == w.teaching();
        if (!applies) {
          continue;
        }
        Held h = held.get(w.id().toString() + c.id());
        String standing =
            GrowthRules.standing(
                h == null ? List.of() : h.expiries(),
                h != null && h.forever()[0],
                GrowthSupport.today());
        if (!standing.equals("CURRENT")) {
          out.add(
              new Due(
                  w.id(),
                  w.name(),
                  c.id(),
                  c.title(),
                  standing,
                  h == null ? null : h.expiries().stream().max(LocalDate::compareTo).orElse(null)));
        }
      }
    }
    return out;
  }

  public Summary summary() {
    support.require("cpd_records");
    GrowthSupport.Settings s = support.settings();
    LocalDate from = GrowthRules.yearStart(GrowthSupport.today(), s.yearStart());
    List<Hours> people =
        jdbc.sql(
                "select s.id, s.name, s.teaching, coalesce(sum(r.hours), 0) from staff s"
                    + " left join training_record r on r.staff_id = s.id and r.status = 'VERIFIED' and r.completed_on >= ?"
                    + " where s.status = 'ACTIVE' group by s.id order by s.name")
            .param(from)
            .query((rs, i) ->
                new Hours(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getBoolean(3),
                    rs.getBigDecimal(4)))
            .list();
    return new Summary(
        s.targetHours(),
        s.yearStart(),
        from,
        people,
        support.has("certification_alerts") ? due(null) : List.of());
  }
}
