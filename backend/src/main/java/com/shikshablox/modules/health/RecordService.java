package com.shikshablox.modules.health;

import static com.shikshablox.modules.health.HealthSupport.oneOf;
import static com.shikshablox.modules.health.HealthSupport.opt;
import static com.shikshablox.modules.health.HealthSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A student's health record: what the school should know, medicines with a parent's consent,
 * immunisations and health checks. Every time a record is opened it is written to the audit log.
 */
@Service
public class RecordService {

  public record Pupil(
      UUID id, String name, String admissionNo, String classLabel, boolean flagged) {}

  public record Profile(
      String allergies,
      String conditions,
      String regularMedicines,
      String emergencyPlan,
      String doctor) {}

  public record Dose(Instant at, String note, String by) {}

  public record Medication(
      UUID id,
      UUID studentId,
      String studentName,
      String medicine,
      String dose,
      String instructions,
      LocalDate startsOn,
      LocalDate endsOn,
      int maxPerDay,
      String status,
      String consentHow,
      String consentBy,
      String consentNote,
      int givenToday,
      String blocked,
      List<Dose> doses) {}

  public record MedicationInput(
      String medicine,
      String dose,
      String instructions,
      LocalDate startsOn,
      LocalDate endsOn,
      Integer maxPerDay) {}

  public record Immunisation(UUID id, String vaccine, LocalDate givenOn, String note) {}

  public record Check(
      UUID id,
      LocalDate checkedOn,
      BigDecimal heightCm,
      BigDecimal weightKg,
      BigDecimal bmi,
      String visionLeft,
      String visionRight,
      String dental,
      String remarks) {}

  public record CheckInput(
      LocalDate checkedOn,
      BigDecimal heightCm,
      BigDecimal weightKg,
      String visionLeft,
      String visionRight,
      String dental,
      String remarks) {}

  public record Guardian(UUID id, String name, String relation, String phone) {}

  public record Record(
      UUID studentId,
      String name,
      String classLabel,
      LocalDate dateOfBirth,
      String bloodGroup,
      String officeAlert,
      Profile profile,
      List<Guardian> guardians,
      List<Medication> medications,
      List<VisitService.Visit> visits,
      List<Immunisation> immunisations,
      List<Check> checks) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final HealthSupport support;

  RecordService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, HealthSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  public List<Pupil> search(String q) {
    support.require("health_records");
    String term = q == null ? "" : q.trim();
    if (term.length() < 2) {
      return List.of();
    }
    return jdbc.sql(
            "select st.id, st.name, st.admission_no, c.grade || ' ' || c.section,"
                + " st.medical_alerts is not null or exists (select 1 from health_profile p where p.student_id = st.id and (p.allergies is not null or p.conditions is not null))"
                + " from student st"
                + HealthSupport.CLASS
                + " where st.status = 'ENROLLED' and (st.name ilike ? or st.admission_no ilike ?) order by st.name limit 15")
        .params(HealthSupport.like(term), HealthSupport.like(term))
        .query((rs, i) ->
            new Pupil(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getBoolean(5)))
        .list();
  }

  private Profile profile(UUID studentId) {
    return jdbc.sql("select * from health_profile where student_id = ?")
        .param(studentId)
        .query((rs, i) ->
            new Profile(
                rs.getString("allergies"),
                rs.getString("conditions"),
                rs.getString("regular_medicines"),
                rs.getString("emergency_plan"),
                rs.getString("doctor")))
        .optional()
        .orElse(new Profile(null, null, null, null, null));
  }

  private static final String MEDICATIONS =
      "select m.*, st.name student_name, g.name consenter from health_medication m join student st on st.id = m.student_id"
          + " left join guardian g on g.id = m.consent_by";

  private Medication medication(ResultSet rs, int i) throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    List<Dose> doses =
        jdbc.sql(
                "select d.given_at, d.note, u.display_name from health_dose d left join app_user u on u.id = d.given_by where d.medication_id = ? order by d.given_at desc limit 20")
            .param(id)
            .query(
                (r, k) -> new Dose(r.getTimestamp(1).toInstant(), r.getString(2), r.getString(3)))
            .list();
    LocalDate today = HealthSupport.today();
    int givenToday =
        (int)
            doses.stream()
                .filter(d -> LocalDate.ofInstant(d.at(), HealthSupport.IST).equals(today))
                .count();
    LocalDate from = rs.getObject("starts_on", LocalDate.class);
    LocalDate to = rs.getObject("ends_on", LocalDate.class);
    String status = rs.getString("status");
    int perDay = rs.getInt("max_per_day");
    return new Medication(
        id,
        rs.getObject("student_id", UUID.class),
        rs.getString("student_name"),
        rs.getString("medicine"),
        rs.getString("dose"),
        rs.getString("instructions"),
        from,
        to,
        perDay,
        status,
        rs.getString("consent_how"),
        rs.getString("consenter"),
        rs.getString("consent_note"),
        givenToday,
        HealthRules.refusal(status, from, to, today, givenToday, perDay),
        doses);
  }

  private List<Medication> medications(UUID studentId) {
    return jdbc.sql(
            MEDICATIONS + " where m.student_id = ? order by m.ends_on desc, m.created_at desc")
        .param(studentId)
        .query(this::medication)
        .list();
  }

  /** Medicines that can be given today, and those still waiting for a parent. */
  public List<Medication> due() {
    support.require("medication_consent");
    List<Medication> out =
        jdbc.sql(
                MEDICATIONS
                    + " where m.status in ('CONSENTED', 'WAITING') and m.ends_on >= ? and st.status = 'ENROLLED' order by st.name, m.medicine")
            .param(HealthSupport.today())
            .query(this::medication)
            .list();
    audit.record("health.medicines_viewed", "health_medication", "due", null, null);
    return out;
  }

  public Record open(UUID studentId) {
    support.require("health_records");
    support.studentName(studentId);
    audit.record("health.record_opened", "student", studentId.toString(), null, null);
    return load(studentId);
  }

  private Record load(UUID studentId) {
    List<Guardian> guardians =
        jdbc.sql(
                "select g.id, g.name, sg.relation, g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id"
                    + " where sg.student_id = ? order by sg.is_primary desc, g.name")
            .param(studentId)
            .query((rs, i) ->
                new Guardian(
                    rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
            .list();
    List<VisitService.Visit> visits =
        jdbc.sql(
                VisitService.SELECT + " where v.student_id = ? order by v.arrived_at desc limit 50")
            .param(studentId)
            .query(VisitService::map)
            .list();
    List<Immunisation> jabs =
        jdbc.sql("select * from health_immunisation where student_id = ? order by given_on desc")
            .param(studentId)
            .query((rs, i) ->
                new Immunisation(
                    rs.getObject("id", UUID.class),
                    rs.getString("vaccine"),
                    rs.getObject("given_on", LocalDate.class),
                    rs.getString("note")))
            .list();
    List<Check> checks =
        jdbc.sql("select * from health_check where student_id = ? order by checked_on desc")
            .param(studentId)
            .query(RecordService::check)
            .list();
    return jdbc.sql(
            "select st.name, c.grade || ' ' || c.section, st.date_of_birth, st.blood_group, st.medical_alerts from student st"
                + HealthSupport.CLASS
                + " where st.id = ?")
        .param(studentId)
        .query((rs, i) ->
            new Record(
                studentId,
                rs.getString(1),
                rs.getString(2),
                rs.getObject(3, LocalDate.class),
                rs.getString(4),
                rs.getString(5),
                profile(studentId),
                guardians,
                medications(studentId),
                visits,
                jabs,
                checks))
        .single();
  }

  private static Check check(ResultSet rs, int i) throws SQLException {
    BigDecimal height = rs.getBigDecimal("height_cm");
    BigDecimal weight = rs.getBigDecimal("weight_kg");
    return new Check(
        rs.getObject("id", UUID.class),
        rs.getObject("checked_on", LocalDate.class),
        height,
        weight,
        HealthRules.bmi(height, weight),
        rs.getString("vision_left"),
        rs.getString("vision_right"),
        rs.getString("dental"),
        rs.getString("remarks"));
  }

  public Record saveProfile(UUID studentId, Profile in) {
    support.require("health_records");
    support.studentName(studentId);
    jdbc.sql(
            "insert into health_profile (organization_id, student_id, allergies, conditions, regular_medicines, emergency_plan, doctor, updated_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?) on conflict (student_id) do update set allergies = excluded.allergies, conditions = excluded.conditions,"
                + " regular_medicines = excluded.regular_medicines, emergency_plan = excluded.emergency_plan, doctor = excluded.doctor,"
                + " updated_by = excluded.updated_by, updated_at = now()")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            opt(in.allergies(), 1000, "Allergies"),
            opt(in.conditions(), 1000, "Conditions"),
            opt(in.regularMedicines(), 1000, "Regular medicines"),
            opt(in.emergencyPlan(), 2000, "Emergency plan"),
            opt(in.doctor(), 200, "Doctor"),
            support.me())
        .update();
    audit.record("health.record_changed", "student", studentId.toString(), null, null);
    return load(studentId);
  }

  // ------------------------------------------------------------------ medicines

  /** Asks the parents to agree to a medicine. */
  public Record requestMedicine(UUID studentId, MedicationInput in) {
    support.require("medication_consent");
    support.studentName(studentId);
    LocalDate today = HealthSupport.today();
    LocalDate from = in.startsOn() == null ? today : in.startsOn();
    LocalDate to = in.endsOn() == null ? from : in.endsOn();
    if (to.isBefore(from) || to.isBefore(today) || from.plusDays(366).isBefore(to)) {
      throw ApiException.badRequest(
          "invalid_date", "Choose dates from today onwards, no longer than a year.");
    }
    int perDay = in.maxPerDay() == null ? 1 : in.maxPerDay();
    if (perDay < 1 || perDay > 6) {
      throw ApiException.badRequest("invalid_value", "Doses a day run from 1 to 6.");
    }
    jdbc.sql(
            "insert into health_medication (organization_id, student_id, medicine, dose, instructions, starts_on, ends_on, max_per_day, requested_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            req(in.medicine(), 120, "Medicine"),
            req(in.dose(), 120, "Dose"),
            req(in.instructions(), 500, "When to give it"),
            from,
            to,
            perDay,
            support.me())
        .update();
    audit.record("health.medicine_requested", "student", studentId.toString(), null, null);
    return load(studentId);
  }

  private Medication one(UUID id) {
    return jdbc.sql(MEDICATIONS + " where m.id = ?")
        .param(id)
        .query(this::medication)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Medicine"));
  }

  /** Records a consent the parent signed on paper. */
  public Record writtenConsent(UUID medicationId, UUID guardianId, String note) {
    support.require("medication_consent");
    Medication m = one(medicationId);
    String reference = req(note, 300, "Where the signed form is kept");
    long theirs =
        jdbc.sql("select count(*) from student_guardian where student_id = ? and guardian_id = ?")
            .params(m.studentId(), guardianId)
            .query(Long.class)
            .single();
    if (theirs == 0) {
      throw ApiException.badRequest("invalid_value", "Choose a guardian of this child.");
    }
    decide(medicationId, "CONSENTED", guardianId, "WRITTEN", reference);
    return load(m.studentId());
  }

  private void decide(UUID id, String status, UUID guardian, String how, String note) {
    int n =
        jdbc.sql(
                "update health_medication set status = ?, consent_by = ?, consent_how = ?, consent_note = ?, consent_at = now() where id = ? and status = 'WAITING'")
            .params(status, guardian, how, note, id)
            .update();
    if (n == 0) {
      throw ApiException.conflict("decided", "This has already been answered.");
    }
    audit.record(
        "health.medicine_" + status.toLowerCase(java.util.Locale.ROOT),
        "health_medication",
        id.toString(),
        null,
        Map.of("how", how));
  }

  public Record stop(UUID medicationId) {
    support.require("medication_consent");
    Medication m = one(medicationId);
    jdbc.sql("update health_medication set status = 'STOPPED' where id = ? and status <> 'STOPPED'")
        .param(medicationId)
        .update();
    audit.record(
        "health.medicine_stopped", "health_medication", medicationId.toString(), null, null);
    return load(m.studentId());
  }

  /** Records a dose, refused unless consent stands and the day's limit is not reached. */
  public Record give(UUID medicationId, UUID visitId, String note) {
    support.require("medication_consent");
    String text = opt(note, 300, "Note");
    UUID student =
        tx.execute(t -> {
          // Locked so that two people cannot give the same dose at once.
          jdbc.sql("select id from health_medication where id = ? for update")
              .param(medicationId)
              .query(UUID.class)
              .list();
          Medication m = one(medicationId);
          if (m.blocked() != null) {
            throw ApiException.conflict("not_allowed", m.blocked());
          }
          UUID visit =
              visitId != null
                  ? visitId
                  : jdbc.sql("select id from health_visit where student_id = ? and left_at is null")
                      .param(m.studentId())
                      .query(UUID.class)
                      .optional()
                      .orElse(null);
          if (visitId != null
              && jdbc.sql("select count(*) from health_visit where id = ? and student_id = ?")
                      .params(visitId, m.studentId())
                      .query(Long.class)
                      .single()
                  == 0) {
            throw ApiException.notFound("Visit");
          }
          jdbc.sql(
                  "insert into health_dose (organization_id, medication_id, visit_id, note, given_by) values (?, ?, ?, ?, ?)")
              .params(
                  TenantContext.requireOrganizationId(), medicationId, visit, text, support.me())
              .update();
          audit.record(
              "health.dose_given", "health_medication", medicationId.toString(), null, null);
          return m.studentId();
        });
    return load(student);
  }

  // ------------------------------------------------------------------ immunisations and checks

  public Record addImmunisation(UUID studentId, String vaccine, LocalDate givenOn, String note) {
    support.require("immunisations");
    support.studentName(studentId);
    if (givenOn == null || givenOn.isAfter(HealthSupport.today())) {
      throw ApiException.badRequest("invalid_date", "Enter the date it was given.");
    }
    jdbc.sql(
            "insert into health_immunisation (organization_id, student_id, vaccine, given_on, note) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            req(vaccine, 80, "Vaccine"),
            givenOn,
            opt(note, 200, "Note"))
        .update();
    audit.record("health.record_changed", "student", studentId.toString(), null, null);
    return load(studentId);
  }

  public Record removeImmunisation(UUID id) {
    support.require("immunisations");
    UUID student =
        jdbc.sql("delete from health_immunisation where id = ? returning student_id")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Immunisation"));
    audit.record("health.record_changed", "student", student.toString(), null, null);
    return load(student);
  }

  private static BigDecimal measure(BigDecimal v, int min, int max, String label) {
    if (v == null) {
      return null;
    }
    if (v.compareTo(BigDecimal.valueOf(min)) < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0) {
      throw ApiException.badRequest(
          "invalid_value", label + " runs from " + min + " to " + max + ".");
    }
    return v.setScale(1, RoundingMode.HALF_UP);
  }

  /** Saves a health check; a second one on the same day replaces the first. */
  public Record saveCheck(UUID studentId, CheckInput in) {
    support.require("health_checks");
    support.studentName(studentId);
    LocalDate on = in.checkedOn() == null ? HealthSupport.today() : in.checkedOn();
    if (on.isAfter(HealthSupport.today())) {
      throw ApiException.badRequest("invalid_date", "A check cannot be in the future.");
    }
    BigDecimal height = measure(in.heightCm(), 40, 230, "Height in cm");
    BigDecimal weight = measure(in.weightKg(), 5, 200, "Weight in kg");
    String left = opt(in.visionLeft(), 12, "Left eye");
    String right = opt(in.visionRight(), 12, "Right eye");
    String dental = opt(in.dental(), 200, "Teeth");
    String remarks = opt(in.remarks(), 500, "Remarks");
    if (height == null
        && weight == null
        && left == null
        && right == null
        && dental == null
        && remarks == null) {
      throw ApiException.badRequest("missing_field", "Record at least one finding.");
    }
    jdbc.sql(
            "insert into health_check (organization_id, student_id, checked_on, height_cm, weight_kg, vision_left, vision_right, dental, remarks, recorded_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (student_id, checked_on) do update set height_cm = excluded.height_cm,"
                + " weight_kg = excluded.weight_kg, vision_left = excluded.vision_left, vision_right = excluded.vision_right,"
                + " dental = excluded.dental, remarks = excluded.remarks, recorded_by = excluded.recorded_by")
        .params(
            TenantContext.requireOrganizationId(),
            studentId,
            on,
            height,
            weight,
            left,
            right,
            dental,
            remarks,
            support.me())
        .update();
    audit.record("health.record_changed", "student", studentId.toString(), null, null);
    return load(studentId);
  }

  // ------------------------------------------------------------------ the parent portal

  public record FamilyVisit(
      Instant arrivedAt, String complaint, String treatment, String outcome, Instant leftAt) {}

  public record FamilyMedicine(
      UUID id,
      String medicine,
      String dose,
      String instructions,
      LocalDate startsOn,
      LocalDate endsOn,
      int maxPerDay,
      String status,
      List<Instant> given) {}

  public record FamilyView(
      String allergies, List<FamilyMedicine> medicines, List<FamilyVisit> visits) {}

  /** What a parent sees about their own child; null when the school keeps no health room here. */
  public FamilyView forStudent(UUID studentId) {
    if (!support.has("health_records")) {
      return null;
    }
    return new FamilyView(
        profile(studentId).allergies(),
        medications(studentId).stream()
            .filter(m -> !m.endsOn().isBefore(HealthSupport.today().minusDays(30)))
            .map(m ->
                new FamilyMedicine(
                    m.id(),
                    m.medicine(),
                    m.dose(),
                    m.instructions(),
                    m.startsOn(),
                    m.endsOn(),
                    m.maxPerDay(),
                    m.status(),
                    m.doses().stream().map(Dose::at).limit(5).toList()))
            .toList(),
        jdbc.sql(
                "select arrived_at, complaint, treatment, outcome, left_at from health_visit where student_id = ? and arrived_at > now() - interval '90 days' order by arrived_at desc limit 20")
            .param(studentId)
            .query((rs, i) ->
                new FamilyVisit(
                    rs.getTimestamp(1).toInstant(),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    toInstant(rs.getTimestamp(5))))
            .list());
  }

  private static Instant toInstant(Timestamp t) {
    return t == null ? null : t.toInstant();
  }

  /** A parent agrees to or refuses a medicine for their own child. */
  public void answer(UUID guardianId, UUID medicationId, String decision) {
    support.require("medication_consent");
    String status = oneOf(decision, Set.of("CONSENTED", "REFUSED"), "answer");
    long theirs =
        jdbc.sql(
                "select count(*) from health_medication m join student_guardian sg on sg.student_id = m.student_id where m.id = ? and sg.guardian_id = ?")
            .params(medicationId, guardianId)
            .query(Long.class)
            .single();
    if (theirs == 0) {
      throw ApiException.notFound("Medicine");
    }
    tx.executeWithoutResult(t -> decide(medicationId, status, guardianId, "PORTAL", null));
  }

  /** A parent withdraws a consent they no longer want to stand. */
  public void withdraw(UUID guardianId, UUID medicationId) {
    support.require("medication_consent");
    int n =
        jdbc.sql(
                "update health_medication m set status = 'STOPPED', consent_note = 'Withdrawn by a parent' where m.id = ? and m.status = 'CONSENTED'"
                    + " and exists (select 1 from student_guardian sg where sg.student_id = m.student_id and sg.guardian_id = ?)")
            .params(medicationId, guardianId)
            .update();
    if (n == 0) {
      throw ApiException.notFound("Medicine");
    }
    audit.record(
        "health.consent_withdrawn", "health_medication", medicationId.toString(), null, null);
  }
}
