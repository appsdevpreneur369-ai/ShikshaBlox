package com.shikshablox.modules.staffhr;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Staff records with their qualifications, documents and verifications, and the HR setup. */
@Service
public class StaffService {

  private static final Set<String> TYPES =
      Set.of("PERMANENT", "PROBATION", "CONTRACT", "PART_TIME", "VISITING");
  private static final Set<String> GENDERS = Set.of("FEMALE", "MALE", "OTHER");
  private static final Set<String> CHECK_KINDS =
      Set.of("POLICE", "MEDICAL", "SAFEGUARDING", "REFERENCE", "OTHER");
  private static final Set<String> CHECK_STATUS = Set.of("PENDING", "CLEARED", "CONCERN");
  static final int EXPIRY_WARNING_DAYS = 60;

  public record SettingsView(
      String employeePrefix,
      List<Integer> weeklyOffs,
      int leaveYearStart,
      boolean selfCheckin,
      BigDecimal latitude,
      BigDecimal longitude,
      int radiusM,
      LocalTime dayStarts,
      int lateAfterMinutes) {}

  public record Holiday(LocalDate date, String name) {}

  public record LeaveType(
      UUID id, String code, String name, boolean paid, BigDecimal annualDays, boolean active) {}

  public record Login(UUID userId, String name, String email) {}

  public record Overview(
      int active,
      int teaching,
      List<String> departments,
      SettingsView settings,
      List<Holiday> holidays,
      List<LeaveType> leaveTypes,
      List<Login> unlinkedLogins,
      List<String> features) {}

  public record Row(
      UUID id,
      String employeeCode,
      String name,
      String designation,
      String department,
      String employmentType,
      boolean teaching,
      String status,
      String phone,
      boolean hasLogin,
      int alerts) {}

  public record Qualification(UUID id, String title, String institution, Integer year) {}

  public record Document(UUID id, String title, String filename, long sizeBytes) {}

  public record Check(
      UUID id,
      String kind,
      String status,
      LocalDate checkedOn,
      LocalDate expiresOn,
      String note,
      boolean expired) {}

  public record StaffInput(
      UUID userId,
      String employeeCode,
      String name,
      String designation,
      String department,
      String employmentType,
      Boolean teaching,
      LocalDate joinDate,
      LocalDate contractEnds,
      String phone,
      String email,
      LocalDate dateOfBirth,
      String gender,
      String address,
      String emergencyContact) {}

  public record Detail(
      UUID id,
      UUID userId,
      String login,
      String employeeCode,
      String name,
      String designation,
      String department,
      String employmentType,
      boolean teaching,
      String status,
      LocalDate joinDate,
      LocalDate exitDate,
      String exitReason,
      LocalDate contractEnds,
      String phone,
      String email,
      LocalDate dateOfBirth,
      String gender,
      String address,
      String emergencyContact,
      List<Qualification> qualifications,
      List<Document> documents,
      List<Check> checks) {}

  /** Something about a person that needs attention. */
  public record Alert(UUID staffId, String name, String what, LocalDate on) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final MediaService media;
  private final HrSupport support;

  StaffService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      MediaService media,
      HrSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.media = media;
    this.support = support;
  }

  // ------------------------------------------------------------------ setup

  public Overview overview() {
    support.requireModule();
    HrSupport.Settings s = support.settings();
    record Counts(int active, int teaching) {}
    Counts c =
        jdbc.sql(
                "select count(*), count(*) filter (where teaching) from staff where status = 'ACTIVE'")
            .query((rs, i) -> new Counts(rs.getInt(1), rs.getInt(2)))
            .single();
    List<Login> unlinked =
        jdbc.sql(
                "select distinct u.id, u.display_name, u.email::text from role_assignment r join app_user u on u.id = r.user_id"
                    + " where r.organization_id = ? and u.status = 'ACTIVE' and not exists (select 1 from staff s where s.user_id = u.id)"
                    + " order by u.display_name")
            .param(TenantContext.requireOrganizationId())
            .query(
                (rs, i) -> new Login(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
            .list();
    List<String> features =
        java.util.stream.Stream.of(
                "directory",
                "staff_documents",
                "staff_attendance",
                "staff_leave",
                "self_checkin",
                "verifications",
                "leave_substitutions",
                "payroll_inputs")
            .filter(support::has)
            .toList();
    return new Overview(
        c.active(),
        c.teaching(),
        jdbc.sql("select distinct department from staff where department is not null order by 1")
            .query(String.class)
            .list(),
        new SettingsView(
            s.employeePrefix(),
            s.weeklyOffs().stream().sorted().toList(),
            s.leaveYearStart(),
            s.selfCheckin(),
            s.latitude(),
            s.longitude(),
            s.radiusM(),
            s.dayStarts(),
            s.lateAfterMinutes()),
        jdbc.sql("select date, name from hr_holiday where date >= ? order by date limit 100")
            .param(HrSupport.today().minusDays(120))
            .query((rs, i) -> new Holiday(rs.getObject(1, LocalDate.class), rs.getString(2)))
            .list(),
        leaveTypes(),
        unlinked,
        features);
  }

  List<Holiday> upcomingHolidays() {
    return jdbc.sql("select date, name from hr_holiday where date >= ? order by date limit 5")
        .param(HrSupport.today())
        .query((rs, i) -> new Holiday(rs.getObject(1, LocalDate.class), rs.getString(2)))
        .list();
  }

  List<LeaveType> leaveTypes() {
    return jdbc.sql(
            "select id, code, name, paid, annual_days, active from leave_type order by sort_order, name")
        .query((rs, i) ->
            new LeaveType(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getBoolean(4),
                rs.getBigDecimal(5),
                rs.getBoolean(6)))
        .list();
  }

  public Overview saveSettings(SettingsView in) {
    support.requireModule();
    String prefix = in.employeePrefix() == null ? "" : in.employeePrefix().trim();
    if (!prefix.matches("^[A-Za-z0-9/_-]{0,10}$")) {
      throw ApiException.badRequest(
          "invalid_prefix", "The employee code prefix may use letters, numbers, - _ and /.");
    }
    Set<Integer> offs = new LinkedHashSet<>(in.weeklyOffs() == null ? List.of() : in.weeklyOffs());
    if (offs.size() > 6 || offs.stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
      throw ApiException.badRequest("invalid_days", "Choose the weekly off days.");
    }
    if (in.leaveYearStart() < 1
        || in.leaveYearStart() > 12
        || in.radiusM() < 50
        || in.radiusM() > 5000
        || in.lateAfterMinutes() < 0
        || in.lateAfterMinutes() > 240
        || in.dayStarts() == null) {
      throw ApiException.badRequest("invalid_value", "Check the settings.");
    }
    boolean hasPlace = in.latitude() != null && in.longitude() != null;
    if (hasPlace
        && (in.latitude().abs().compareTo(BigDecimal.valueOf(90)) > 0
            || in.longitude().abs().compareTo(BigDecimal.valueOf(180)) > 0)) {
      throw ApiException.badRequest("invalid_location", "Check the school's location.");
    }
    if (in.selfCheckin()) {
      support.require("self_checkin");
      if (!hasPlace) {
        throw ApiException.badRequest(
            "missing_location", "Set the school's location before turning on self check-in.");
      }
    }
    tx.executeWithoutResult(t -> {
      support.ensureSettings();
      jdbc.sql(
              "update hr_settings set employee_prefix = ?, weekly_offs = ?, leave_year_start = ?, self_checkin = ?, latitude = ?, longitude = ?,"
                  + " radius_m = ?, day_starts = ?, late_after_minutes = ?, updated_at = now()")
          .params(
              prefix,
              offs.stream().sorted().toArray(Integer[]::new),
              in.leaveYearStart(),
              in.selfCheckin(),
              in.latitude(),
              in.longitude(),
              in.radiusM(),
              in.dayStarts(),
              in.lateAfterMinutes())
          .update();
      audit.record("hr.settings_saved", "hr_settings", null, null, null);
    });
    return overview();
  }

  public Overview saveHoliday(LocalDate date, String name) {
    support.requireModule();
    if (date == null) {
      throw ApiException.badRequest("missing_field", "Date is required.");
    }
    jdbc.sql(
            "insert into hr_holiday (organization_id, date, name) values (?, ?, ?)"
                + " on conflict (organization_id, date) do update set name = excluded.name")
        .params(
            TenantContext.requireOrganizationId(), date, HrSupport.req(name, 80, "Holiday name"))
        .update();
    audit.record("hr.holiday_saved", "hr_holiday", date.toString(), null, null);
    return overview();
  }

  public Overview removeHoliday(LocalDate date) {
    support.requireModule();
    jdbc.sql("delete from hr_holiday where date = ?").param(date).update();
    audit.record("hr.holiday_removed", "hr_holiday", date.toString(), null, null);
    return overview();
  }

  public Overview saveLeaveType(
      UUID id, String code, String name, Boolean paid, BigDecimal annualDays, Boolean active) {
    support.require("staff_leave");
    String c = HrSupport.req(code, 10, "Short code").toUpperCase(java.util.Locale.ROOT);
    String n = HrSupport.req(name, 60, "Name");
    BigDecimal days = annualDays == null ? BigDecimal.ZERO : annualDays;
    if (days.signum() < 0
        || days.compareTo(BigDecimal.valueOf(365)) > 0
        || days.remainder(new BigDecimal("0.5")).signum() != 0) {
      throw ApiException.badRequest("invalid_days", "Days a year must be 0 to 365, in half days.");
    }
    try {
      if (id == null) {
        jdbc.sql(
                "insert into leave_type (organization_id, code, name, paid, annual_days, sort_order)"
                    + " values (?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 1 from leave_type))")
            .params(TenantContext.requireOrganizationId(), c, n, paid == null || paid, days)
            .update();
      } else if (jdbc.sql(
                  "update leave_type set code = ?, name = ?, paid = coalesce(?, paid), annual_days = ?, active = coalesce(?, active) where id = ?")
              .params(c, n, paid, days, active, id)
              .update()
          == 0) {
        throw ApiException.notFound("Leave type");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "A leave type with this code already exists.");
    }
    audit.record(
        "hr.leave_type_saved",
        "leave_type",
        id == null ? null : id.toString(),
        null,
        Map.of("code", c));
    return overview();
  }

  // ------------------------------------------------------------------ staff records

  public List<Row> list(String q, boolean includeExited) {
    support.requireModule();
    String like = "%" + (q == null ? "" : q.trim().replace("%", "").replace("_", "")) + "%";
    LocalDate soon = HrSupport.today().plusDays(EXPIRY_WARNING_DAYS);
    return jdbc.sql(
            "select s.*, (select count(*) from staff_check k where k.staff_id = s.id and (k.status <> 'CLEARED' or k.expires_on <= ?))"
                + " + case when s.contract_ends <= ? then 1 else 0 end alerts from staff s"
                + " where (s.name ilike ? or s.employee_code ilike ? or coalesce(s.department, '') ilike ?) and (? or s.status = 'ACTIVE')"
                + " order by s.status, s.name limit 1000")
        .params(soon, soon, like, like, like, includeExited)
        .query((rs, i) ->
            new Row(
                rs.getObject("id", UUID.class),
                rs.getString("employee_code"),
                rs.getString("name"),
                rs.getString("designation"),
                rs.getString("department"),
                rs.getString("employment_type"),
                rs.getBoolean("teaching"),
                rs.getString("status"),
                rs.getString("phone"),
                rs.getObject("user_id") != null,
                rs.getInt("alerts")))
        .list();
  }

  public Detail get(UUID id) {
    support.requireModule();
    LocalDate today = HrSupport.today();
    List<Qualification> quals =
        jdbc.sql(
                "select id, title, institution, year from staff_qualification where staff_id = ? order by year desc nulls last, title")
            .param(id)
            .query((rs, i) ->
                new Qualification(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    (Integer) rs.getObject(4)))
            .list();
    List<Document> docs =
        support.has("staff_documents")
            ? jdbc.sql(
                    "select id, title, original_filename, size_bytes from staff_document where staff_id = ? order by created_at desc")
                .param(id)
                .query((rs, i) ->
                    new Document(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getLong(4)))
                .list()
            : List.of();
    List<Check> checks =
        jdbc.sql(
                "select id, kind, status, checked_on, expires_on, note from staff_check where staff_id = ? order by kind, checked_on desc nulls last")
            .param(id)
            .query((rs, i) -> {
              LocalDate expires = rs.getObject(5, LocalDate.class);
              return new Check(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getObject(4, LocalDate.class),
                  expires,
                  rs.getString(6),
                  expires != null && expires.isBefore(today));
            })
            .list();
    return jdbc.sql(
            "select s.*, u.email::text login from staff s left join app_user u on u.id = s.user_id where s.id = ?")
        .param(id)
        .query((rs, i) ->
            new Detail(
                id,
                rs.getObject("user_id", UUID.class),
                rs.getString("login"),
                rs.getString("employee_code"),
                rs.getString("name"),
                rs.getString("designation"),
                rs.getString("department"),
                rs.getString("employment_type"),
                rs.getBoolean("teaching"),
                rs.getString("status"),
                rs.getObject("join_date", LocalDate.class),
                rs.getObject("exit_date", LocalDate.class),
                rs.getString("exit_reason"),
                rs.getObject("contract_ends", LocalDate.class),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getObject("date_of_birth", LocalDate.class),
                rs.getString("gender"),
                rs.getString("address"),
                rs.getString("emergency_contact"),
                quals,
                docs,
                checks))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Staff member"));
  }

  public Detail save(UUID id, StaffInput in) {
    support.requireModule();
    String name = HrSupport.req(in.name(), 120, "Name");
    String type =
        in.employmentType() == null
            ? "PERMANENT"
            : HrSupport.oneOf(in.employmentType(), TYPES, "employment type");
    String gender =
        in.gender() == null || in.gender().isBlank()
            ? null
            : HrSupport.oneOf(in.gender(), GENDERS, "gender");
    String email = HrSupport.opt(in.email(), 200, "Email");
    String phone = HrSupport.opt(in.phone(), 20, "Phone");
    if (phone != null && !phone.matches("^[+0-9 ()-]{6,20}$")) {
      throw ApiException.badRequest("invalid_phone", "Check the phone number.");
    }
    if (in.dateOfBirth() != null && in.dateOfBirth().isAfter(HrSupport.today().minusYears(14))) {
      throw ApiException.badRequest("invalid_date", "Check the date of birth.");
    }
    if (in.userId() != null
        && jdbc.sql(
                    "select count(*) from role_assignment where user_id = ? and organization_id = ?")
                .params(in.userId(), TenantContext.requireOrganizationId())
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.badRequest("invalid_login", "Choose a sign-in of this school.");
    }
    UUID saved;
    try {
      saved =
          tx.execute(t -> {
            String code = HrSupport.opt(in.employeeCode(), 30, "Employee code");
            if (code == null && id == null) {
              support.ensureSettings();
              // Skip numbers already typed in by hand.
              do {
                code =
                    jdbc.sql(
                            "update hr_settings set next_employee_no = next_employee_no + 1 returning employee_prefix"
                                + " || lpad((next_employee_no - 1)::text, greatest(4, length((next_employee_no - 1)::text)), '0')")
                        .query(String.class)
                        .single();
              } while (jdbc.sql("select count(*) from staff where employee_code = ?")
                      .param(code)
                      .query(Long.class)
                      .single()
                  > 0);
            }
            UUID out;
            if (id == null) {
              out =
                  jdbc.sql(
                          "insert into staff (organization_id, user_id, employee_code, name, designation, department, employment_type, teaching,"
                              + " join_date, contract_ends, phone, email, date_of_birth, gender, address, emergency_contact)"
                              + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                      .params(
                          TenantContext.requireOrganizationId(),
                          in.userId(),
                          code,
                          name,
                          HrSupport.opt(in.designation(), 80, "Designation"),
                          HrSupport.opt(in.department(), 80, "Department"),
                          type,
                          Boolean.TRUE.equals(in.teaching()),
                          in.joinDate(),
                          in.contractEnds(),
                          phone,
                          email,
                          in.dateOfBirth(),
                          gender,
                          HrSupport.opt(in.address(), 500, "Address"),
                          HrSupport.opt(in.emergencyContact(), 200, "Emergency contact"))
                      .query(UUID.class)
                      .single();
            } else {
              int n =
                  jdbc.sql(
                          "update staff set user_id = ?, employee_code = coalesce(?, employee_code), name = ?, designation = ?, department = ?,"
                              + " employment_type = ?, teaching = ?, join_date = ?, contract_ends = ?, phone = ?, email = ?, date_of_birth = ?,"
                              + " gender = ?, address = ?, emergency_contact = ?, updated_at = now() where id = ?")
                      .params(
                          in.userId(),
                          code,
                          name,
                          HrSupport.opt(in.designation(), 80, "Designation"),
                          HrSupport.opt(in.department(), 80, "Department"),
                          type,
                          Boolean.TRUE.equals(in.teaching()),
                          in.joinDate(),
                          in.contractEnds(),
                          phone,
                          email,
                          in.dateOfBirth(),
                          gender,
                          HrSupport.opt(in.address(), 500, "Address"),
                          HrSupport.opt(in.emergencyContact(), 200, "Emergency contact"),
                          id)
                      .update();
              if (n == 0) {
                throw ApiException.notFound("Staff member");
              }
              out = id;
            }
            audit.record(
                id == null ? "hr.staff_added" : "hr.staff_updated",
                "staff",
                out.toString(),
                null,
                null);
            return out;
          });
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict(
          "duplicate",
          "That employee code is in use, or the sign-in is already linked to someone else.");
    }
    return get(saved);
  }

  public Detail exit(UUID id, LocalDate date, String reason) {
    support.requireModule();
    HrSupport.Person p = support.person(id);
    if (date == null || (p.joined() != null && date.isBefore(p.joined()))) {
      throw ApiException.badRequest("invalid_date", "Give the last working day.");
    }
    jdbc.sql(
            "update staff set status = 'EXITED', exit_date = ?, exit_reason = ?, updated_at = now() where id = ?")
        .params(date, HrSupport.req(reason, 200, "Reason"), id)
        .update();
    audit.record("hr.staff_exited", "staff", id.toString(), null, Map.of("date", date.toString()));
    return get(id);
  }

  public Detail rejoin(UUID id) {
    support.requireModule();
    support.person(id);
    jdbc.sql(
            "update staff set status = 'ACTIVE', exit_date = null, exit_reason = null, updated_at = now() where id = ?")
        .param(id)
        .update();
    audit.record("hr.staff_rejoined", "staff", id.toString(), null, null);
    return get(id);
  }

  /** Removes a record added by mistake; anyone with attendance or leave is kept and exited. */
  public void delete(UUID id) {
    support.requireModule();
    support.person(id);
    long history =
        jdbc.sql(
                "select (select count(*) from staff_attendance where staff_id = ?) + (select count(*) from staff_leave where staff_id = ?)")
            .params(id, id)
            .query(Long.class)
            .single();
    if (history > 0) {
      throw ApiException.conflict(
          "has_history",
          "There is attendance or leave for this person. Record that they left instead.");
    }
    List<String> keys;
    try {
      keys =
          tx.execute(t -> {
            List<String> k =
                jdbc.sql(
                        """
                        select storage_key from staff_document where staff_id = :id
                        union all select file_key from training_record
                          where staff_id = :id and file_key is not null
                        union all select photo_key from idcard_photo where staff_id = :id
                        """)
                    .param("id", id)
                    .query(String.class)
                    .list();
            jdbc.sql("delete from staff where id = ?").param(id).update();
            audit.record("hr.staff_deleted", "staff", id.toString(), null, null);
            return k;
          });
    } catch (DataIntegrityViolationException e) {
      // Another module keeps records about this person, for example payslips.
      throw ApiException.conflict(
          "has_history",
          "There are records such as payslips for this person. Record that they left instead.");
    }
    media.deletePrivate(keys);
  }

  // ------------------------------------------------------------------ qualifications and checks

  public Detail addQualification(UUID staffId, String title, String institution, Integer year) {
    support.requireModule();
    support.person(staffId);
    if (year != null && (year < 1950 || year > 2100)) {
      throw ApiException.badRequest("invalid_year", "Check the year.");
    }
    jdbc.sql(
            "insert into staff_qualification (organization_id, staff_id, title, institution, year) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            staffId,
            HrSupport.req(title, 120, "Qualification"),
            HrSupport.opt(institution, 160, "Institution"),
            year)
        .update();
    return get(staffId);
  }

  public Detail removeQualification(UUID id) {
    support.requireModule();
    UUID staffId =
        jdbc.sql("delete from staff_qualification where id = ? returning staff_id")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Qualification"));
    return get(staffId);
  }

  public Detail addCheck(
      UUID staffId,
      String kind,
      String status,
      LocalDate checkedOn,
      LocalDate expiresOn,
      String note) {
    support.require("verifications");
    support.person(staffId);
    if (checkedOn != null && checkedOn.isAfter(HrSupport.today())) {
      throw ApiException.badRequest("invalid_date", "The check date can't be in the future.");
    }
    jdbc.sql(
            "insert into staff_check (organization_id, staff_id, kind, status, checked_on, expires_on, note) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            staffId,
            HrSupport.oneOf(kind, CHECK_KINDS, "type of check"),
            HrSupport.oneOf(status, CHECK_STATUS, "result"),
            checkedOn,
            expiresOn,
            HrSupport.opt(note, 200, "Note"))
        .update();
    audit.record("hr.check_added", "staff", staffId.toString(), null, Map.of("kind", kind));
    return get(staffId);
  }

  public Detail removeCheck(UUID id) {
    support.require("verifications");
    UUID staffId =
        jdbc.sql("delete from staff_check where id = ? returning staff_id")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Check"));
    audit.record("hr.check_removed", "staff", staffId.toString(), null, null);
    return get(staffId);
  }

  /**
   * Verifications that are open or expiring, and contracts ending soon, for people still employed.
   */
  public List<Alert> alerts() {
    support.requireModule();
    LocalDate soon = HrSupport.today().plusDays(EXPIRY_WARNING_DAYS);
    return jdbc.sql(
            "select s.id, s.name, initcap(k.kind) || ' check ' || case when k.status = 'PENDING' then 'pending'"
                + " when k.status = 'CONCERN' then 'has a concern' when k.expires_on < ? then 'expired' else 'expires soon' end, k.expires_on"
                + " from staff_check k join staff s on s.id = k.staff_id where s.status = 'ACTIVE' and (k.status <> 'CLEARED' or k.expires_on <= ?)"
                + " union all select s.id, s.name, case when s.contract_ends < ? then 'Contract has ended' else 'Contract ends soon' end, s.contract_ends"
                + " from staff s where s.status = 'ACTIVE' and s.contract_ends <= ? order by 4 nulls first, 2")
        .params(HrSupport.today(), soon, HrSupport.today(), soon)
        .query((rs, i) ->
            new Alert(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, LocalDate.class)))
        .list();
  }

  // ------------------------------------------------------------------ documents

  public Detail uploadDocument(UUID staffId, String title, String filename, byte[] content) {
    support.require("staff_documents");
    String t = HrSupport.req(title, 120, "Title");
    support.person(staffId);
    MediaService.StoredFile f =
        media.storePrivate("staff/documents", filename, content, 10L * 1024 * 1024);
    try {
      tx.executeWithoutResult(s -> {
        jdbc.sql(
                "insert into staff_document (organization_id, staff_id, title, original_filename, content_type, size_bytes, storage_key, uploaded_by)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                staffId,
                t,
                f.filename(),
                f.contentType(),
                f.sizeBytes(),
                f.storageKey(),
                TenantContext.userId().orElse(null))
            .update();
        audit.record("hr.document_uploaded", "staff", staffId.toString(), null, Map.of("title", t));
      });
    } catch (RuntimeException e) {
      media.deletePrivate(List.of(f.storageKey()));
      throw e;
    }
    return get(staffId);
  }

  public String documentUrl(UUID documentId) {
    support.require("staff_documents");
    record K(String key, String name) {}
    K k =
        jdbc.sql("select storage_key, original_filename from staff_document where id = ?")
            .param(documentId)
            .query((rs, i) -> new K(rs.getString(1), rs.getString(2)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Document"));
    audit.record("hr.document_viewed", "staff_document", documentId.toString(), null, null);
    return media.signedPrivateUrl(k.key(), k.name());
  }

  public Detail deleteDocument(UUID documentId) {
    support.require("staff_documents");
    record K(UUID staff, String key) {}
    K k =
        jdbc.sql("delete from staff_document where id = ? returning staff_id, storage_key")
            .param(documentId)
            .query((rs, i) -> new K(rs.getObject(1, UUID.class), rs.getString(2)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Document"));
    media.deletePrivate(List.of(k.key()));
    audit.record("hr.document_deleted", "staff_document", documentId.toString(), null, null);
    return get(k.staff());
  }
}
