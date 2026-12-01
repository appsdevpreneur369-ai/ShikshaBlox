package com.shikshablox.modules.trips;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Trips from proposal to return. (M14 bus runs are "trips" too, hence the name.) */
@Service
public class ExcursionService {

  static final String MODULE = "TRIPS";

  public record Trip(
      UUID id,
      String number,
      String title,
      String destination,
      String purpose,
      Instant startsAt,
      Instant endsAt,
      String meetingPoint,
      String bring,
      String emergencyPhone,
      long feePaise,
      LocalDate consentBy,
      String status,
      String proposedBy,
      String approvedBy,
      String closingNote,
      long invited,
      long given,
      boolean mine) {}

  public record TripInput(
      String title,
      String destination,
      String purpose,
      LocalDateTime startsAt,
      LocalDateTime endsAt,
      String meetingPoint,
      String bring,
      String emergencyPhone,
      Long feePaise,
      LocalDate consentBy) {}

  public record Risk(UUID id, String hazard, String level, String control) {}

  public record Member(UUID userId, String name, String duty) {}

  public record Pupil(
      UUID studentId,
      String name,
      String classLabel,
      String consent,
      String source,
      String signedName,
      Instant answeredAt,
      boolean billed) {}

  public record Check(
      UUID id,
      String label,
      Instant takenAt,
      String by,
      int present,
      int expected,
      String missing) {}

  public record Log(UUID id, String note, boolean incident, String by, Instant writtenAt) {}

  public record Detail(
      Trip trip,
      boolean approver,
      boolean canBill,
      List<Risk> risks,
      List<Member> staff,
      List<Pupil> students,
      List<Check> checks,
      List<Log> log) {}

  public record Colleague(UUID id, String name) {}

  public record Overview(
      boolean approver, boolean billing, List<Trip> trips, List<Colleague> colleagues) {}

  public record PackRow(
      String name,
      String classLabel,
      String contacts,
      String medicalAlerts,
      String health,
      String parentNote) {}

  public record Pack(String school, Trip trip, List<Member> staff, List<PackRow> students) {}

  private static final Set<String> LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
  private static final Set<String> DUTIES = Set.of("LEAD", "STAFF");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final FeeService fees;

  ExcursionService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      FeeService fees) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.fees = fees;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static boolean holds(String authority) {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(authority));
  }

  private static boolean approver() {
    return holds("trips:approve");
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private static ApiException refuse(String message) {
    return new ApiException(HttpStatus.FORBIDDEN, "not_allowed", message);
  }

  private static final String TRIP =
      "select t.id, t.number, t.title, t.destination, t.purpose, t.starts_at, t.ends_at, t.meeting_point,"
          + " t.bring, t.emergency_phone, t.fee_paise, t.consent_by, t.status, p.display_name, a.display_name, t.closing_note,"
          + " (select count(*) from trip_student s where s.trip_id = t.id),"
          + " (select count(*) from trip_student s where s.trip_id = t.id and s.consent = 'GIVEN'),"
          + " t.proposed_by, exists (select 1 from trip_staff f where f.trip_id = t.id and f.user_id = :me)"
          + " from trip t left join app_user p on p.id = t.proposed_by left join app_user a on a.id = t.approved_by";

  private List<Trip> trips(String where, Map<String, Object> params) {
    UUID me = me();
    boolean approver = approver();
    return jdbc.sql(
            TRIP + where + " order by (t.status in ('COMPLETED', 'CANCELLED')), t.starts_at")
        .param("me", me)
        .params(params)
        .query((rs, i) -> {
          boolean mine =
              approver
                  || rs.getBoolean(20)
                  || (me != null && me.equals(rs.getObject(19, UUID.class)));
          return new Trip(
              rs.getObject(1, UUID.class),
              String.format("TRIP-%04d", rs.getInt(2)),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getTimestamp(6).toInstant(),
              rs.getTimestamp(7).toInstant(),
              rs.getString(8),
              rs.getString(9),
              rs.getString(10),
              rs.getLong(11),
              rs.getDate(12).toLocalDate(),
              rs.getString(13),
              rs.getString(14),
              rs.getString(15),
              rs.getString(16),
              rs.getLong(17),
              rs.getLong(18),
              mine);
        })
        .list();
  }

  private Trip trip(UUID id) {
    return trips(" where t.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Trip"));
  }

  /** The trip, for someone who proposed it, is on it or approves trips. */
  private Trip own(UUID id) {
    require();
    Trip t = trip(id);
    if (!t.mine()) {
      throw refuse("Only the staff of this trip can open it.");
    }
    return t;
  }

  private static void requireOpen(Trip t) {
    if (t.status().equals("COMPLETED") || t.status().equals("CANCELLED")) {
      throw ApiException.conflict("closed", "This trip is closed.");
    }
  }

  public Overview overview() {
    require();
    List<Colleague> colleagues =
        jdbc.sql(
                "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                    + " where r.organization_id = ? and r.role <> 'VIEWER' order by u.display_name")
            .param(TenantContext.requireOrganizationId())
            .query((rs, i) -> new Colleague(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    return new Overview(
        approver(),
        entitlements.hasModule("FEES") && holds("fees:manage"),
        trips("", Map.of()).stream().filter(Trip::mine).toList(),
        colleagues);
  }

  public Detail detail(UUID id) {
    Trip t = own(id);
    return new Detail(
        t,
        approver(),
        entitlements.hasModule("FEES") && holds("fees:manage"),
        risks(id),
        staff(id),
        students(id),
        checks(id),
        log(id));
  }

  public Detail save(UUID id, TripInput in) {
    require();
    Trip old = id == null ? null : own(id);
    if (old != null) {
      requireOpen(old);
    }
    Instant starts = Inputs.need(in.startsAt(), "Start").atZone(Inputs.IST).toInstant();
    Instant ends = Inputs.need(in.endsAt(), "Return").atZone(Inputs.IST).toInstant();
    if (!ends.isAfter(starts)) {
      throw ApiException.badRequest("invalid_value", "The return is after the start.");
    }
    LocalDate startDay = starts.atZone(Inputs.IST).toLocalDate();
    LocalDate consentBy = in.consentBy() == null ? startDay.minusDays(2) : in.consentBy();
    if (consentBy.isAfter(startDay)) {
      throw ApiException.badRequest("invalid_value", "Consent is needed before the trip.");
    }
    long fee = Inputs.paise(in.feePaise(), "the charge");
    UUID saved = id == null ? UUID.randomUUID() : id;
    // A change of place, time or charge needs approval and consent again.
    boolean material =
        old != null
            && !(old.destination().equals(in.destination() == null ? null : in.destination().trim())
                && old.startsAt().equals(starts)
                && old.endsAt().equals(ends)
                && old.feePaise() == fee);
    tx.executeWithoutResult(x -> {
      Object[] values = {
        Inputs.req(in.title(), 120, "Title"),
        Inputs.req(in.destination(), 200, "Destination"),
        Inputs.opt(in.purpose(), 1000, "Purpose"),
        Timestamp.from(starts),
        Timestamp.from(ends),
        Inputs.opt(in.meetingPoint(), 200, "Meeting point"),
        Inputs.opt(in.bring(), 1000, "What to bring"),
        Inputs.opt(in.emergencyPhone(), 20, "Emergency phone"),
        fee,
        consentBy
      };
      if (old == null) {
        jdbc.sql("select pg_advisory_xact_lock(hashtext('trip' || ?))")
            .param(TenantContext.requireOrganizationId().toString())
            .query((rs, i) -> 0)
            .single();
        jdbc.sql(
                "insert into trip (title, destination, purpose, starts_at, ends_at, meeting_point, bring, emergency_phone, fee_paise, consent_by, id, organization_id, number, proposed_by)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, (select coalesce(max(number), 0) + 1 from trip), ?)")
            .params(values)
            .params(saved, TenantContext.requireOrganizationId(), me())
            .update();
        if (me() != null) {
          putStaff(saved, me(), "LEAD");
        }
      } else {
        jdbc.sql(
                "update trip set title = ?, destination = ?, purpose = ?, starts_at = ?, ends_at = ?, meeting_point = ?, bring = ?, emergency_phone = ?, fee_paise = ?, consent_by = ? where id = ?")
            .params(values)
            .params(saved)
            .update();
        if (material && old.status().equals("APPROVED")) {
          jdbc.sql(
                  "update trip set status = 'PROPOSED', approved_by = null, approved_at = null where id = ?")
              .param(saved)
              .update();
          jdbc.sql(
                  "update trip_student set consent = 'PENDING', consent_source = null, signed_name = null, answered_at = null where trip_id = ?")
              .param(saved)
              .update();
        }
      }
      audit.record("trips.saved", "trip", saved.toString(), null, null);
    });
    return detail(saved);
  }

  public Detail approve(UUID id) {
    Trip t = own(id);
    if (!t.status().equals("PROPOSED")) {
      throw ApiException.conflict("not_proposed", "Only a proposed trip can be approved.");
    }
    if (staff(id).stream().noneMatch(m -> m.duty().equals("LEAD"))) {
      throw ApiException.conflict("no_lead", "Name the trip leader first.");
    }
    if (risks(id).isEmpty()) {
      throw ApiException.conflict("no_risk", "Complete the risk assessment first.");
    }
    if (t.emergencyPhone() == null) {
      throw ApiException.conflict("no_phone", "Give an emergency telephone number first.");
    }
    jdbc.sql(
            "update trip set status = 'APPROVED', approved_by = ?, approved_at = now() where id = ?")
        .params(me(), id)
        .update();
    audit.record("trips.approved", "trip", id.toString(), null, null);
    return detail(id);
  }

  public Detail close(UUID id, boolean cancelled, String note) {
    Trip t = own(id);
    requireOpen(t);
    String why = Inputs.opt(note, 500, "Note");
    if (cancelled) {
      Inputs.need(why, "Reason for cancelling");
    } else if (!t.status().equals("APPROVED") || t.startsAt().isAfter(Instant.now())) {
      throw ApiException.conflict(
          "not_started", "Only an approved trip that has started can be marked as completed.");
    }
    jdbc.sql("update trip set status = ?, closing_note = ? where id = ?")
        .params(cancelled ? "CANCELLED" : "COMPLETED", why, id)
        .update();
    audit.record(
        cancelled ? "trips.cancelled" : "trips.completed", "trip", id.toString(), null, null);
    return detail(id);
  }

  // ------------------------------------------------------------------ risks and staff

  private List<Risk> risks(UUID id) {
    return jdbc.sql(
            "select id, hazard, level, control from trip_risk where trip_id = ? order by case level when 'HIGH' then 0 when 'MEDIUM' then 1 else 2 end, hazard")
        .param(id)
        .query((rs, i) ->
            new Risk(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  public Detail addRisk(UUID id, String hazard, String level, String control) {
    requireOpen(own(id));
    jdbc.sql(
            "insert into trip_risk (organization_id, trip_id, hazard, level, control) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            id,
            Inputs.req(hazard, 200, "Hazard"),
            Inputs.oneOf(level, LEVELS, "level"),
            Inputs.req(control, 500, "How it is controlled"))
        .update();
    return detail(id);
  }

  public Detail removeRisk(UUID id, UUID riskId) {
    Trip t = own(id);
    if (!t.status().equals("PROPOSED")) {
      throw ApiException.conflict(
          "approved", "The risk assessment of an approved trip can only be added to.");
    }
    jdbc.sql("delete from trip_risk where id = ? and trip_id = ?").params(riskId, id).update();
    return detail(id);
  }

  private List<Member> staff(UUID id) {
    return jdbc.sql(
            "select u.id, u.display_name, f.duty from trip_staff f join app_user u on u.id = f.user_id where f.trip_id = ? order by f.duty, u.display_name")
        .param(id)
        .query((rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list();
  }

  private void putStaff(UUID trip, UUID user, String duty) {
    jdbc.sql(
            "insert into trip_staff (organization_id, trip_id, user_id, duty) values (?, ?, ?, ?)"
                + " on conflict (trip_id, user_id) do update set duty = excluded.duty")
        .params(TenantContext.requireOrganizationId(), trip, user, duty)
        .update();
  }

  public Detail addStaff(UUID id, UUID userId, String duty) {
    requireOpen(own(id));
    UUID user = Inputs.need(userId, "Person");
    if (overview().colleagues().stream().noneMatch(c -> c.id().equals(user))) {
      throw ApiException.badRequest("invalid_value", "Choose a staff member.");
    }
    putStaff(id, user, Inputs.oneOf(duty, DUTIES, "duty"));
    audit.record("trips.staff_added", "trip", id.toString(), null, null);
    return detail(id);
  }

  public Detail removeStaff(UUID id, UUID userId) {
    requireOpen(own(id));
    jdbc.sql("delete from trip_staff where trip_id = ? and user_id = ?")
        .params(id, userId)
        .update();
    return detail(id);
  }

  // ------------------------------------------------------------------ students and consent

  private List<Pupil> students(UUID id) {
    return jdbc.sql(
            "select st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", s.consent, s.consent_source, s.signed_name, s.answered_at, s.billed"
                + " from trip_student s join student st on st.id = s.student_id"
                + Inputs.CURRENT_CLASS
                + " where s.trip_id = ? order by c.grade_order, c.section, st.name")
        .param(id)
        .query((rs, i) -> {
          Timestamp at = rs.getTimestamp(7);
          return new Pupil(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              at == null ? null : at.toInstant(),
              rs.getBoolean(8));
        })
        .list();
  }

  /** Invites one student, or every enrolled student of a class. */
  public Detail invite(UUID id, UUID studentId, UUID sectionId) {
    requireOpen(own(id));
    if ((studentId == null) == (sectionId == null)) {
      throw ApiException.badRequest("invalid_value", "Choose a student or a class.");
    }
    List<UUID> who =
        studentId != null
            ? jdbc.sql("select id from student where id = ? and status = 'ENROLLED'")
                .param(studentId)
                .query(UUID.class)
                .list()
            : jdbc.sql(
                    "select st.id from student st"
                        + Inputs.CURRENT_CLASS
                        + " where st.status = 'ENROLLED' and c.id = ?")
                .param(sectionId)
                .query(UUID.class)
                .list();
    if (who.isEmpty()) {
      throw ApiException.notFound("Student");
    }
    tx.executeWithoutResult(x -> {
      for (UUID s : who) {
        jdbc.sql(
                "insert into trip_student (organization_id, trip_id, student_id) values (?, ?, ?) on conflict do nothing")
            .params(TenantContext.requireOrganizationId(), id, s)
            .update();
      }
      audit.record("trips.invited", "trip", id.toString(), null, Map.of("students", who.size()));
    });
    return detail(id);
  }

  public Detail uninvite(UUID id, UUID studentId) {
    requireOpen(own(id));
    int n =
        jdbc.sql("delete from trip_student where trip_id = ? and student_id = ? and not billed")
            .params(id, studentId)
            .update();
    if (n == 0) {
      throw ApiException.conflict(
          "billed", "This student has been charged for the trip, or is not on the list.");
    }
    return detail(id);
  }

  /** A signed paper slip, recorded by the trip's staff. */
  public Detail paperConsent(UUID id, UUID studentId, boolean given, String signedName) {
    Trip t = own(id);
    if (!t.status().equals("APPROVED")) {
      throw ApiException.conflict("not_approved", "Consent is collected after approval.");
    }
    answer(
        id,
        studentId,
        given,
        Inputs.req(signedName, 120, "Name on the slip"),
        "PAPER",
        null,
        null,
        null);
    return detail(id);
  }

  private void answer(
      UUID trip,
      UUID student,
      boolean given,
      String name,
      String source,
      UUID guardian,
      String medical,
      String phone) {
    int n =
        jdbc.sql(
                "update trip_student set consent = ?, signed_name = ?, consent_source = ?, guardian_id = ?, medical_note = ?, contact_phone = ?, answered_at = now()"
                    + " where trip_id = ? and student_id = ?")
            .params(
                given ? "GIVEN" : "REFUSED", name, source, guardian, medical, phone, trip, student)
            .update();
    if (n == 0) {
      throw ApiException.notFound("Student");
    }
    audit.record(
        "trips.consent",
        "student",
        student.toString(),
        null,
        Map.of("trip", trip.toString(), "given", given, "source", source));
  }

  public Detail bill(UUID id, UUID headId) {
    Trip t = own(id);
    if (!entitlements.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    Inputs.need(headId, "Fee head");
    if (t.feePaise() == 0 || !t.status().equals("APPROVED") && !t.status().equals("COMPLETED")) {
      throw ApiException.conflict("nothing_to_bill", "There is nothing to charge for this trip.");
    }
    tx.executeWithoutResult(x -> {
      List<UUID> due =
          jdbc.sql(
                  "select student_id from trip_student where trip_id = ? and consent = 'GIVEN' and not billed for update")
              .param(id)
              .query(UUID.class)
              .list();
      for (UUID s : due) {
        fees.addCharge(
            s,
            new FeeService.AdhocInput(
                null,
                headId,
                "Trip " + t.number() + " " + t.title(),
                t.feePaise(),
                Inputs.today().plusDays(7)));
        jdbc.sql("update trip_student set billed = true where trip_id = ? and student_id = ?")
            .params(id, s)
            .update();
      }
      audit.record("trips.billed", "trip", id.toString(), null, Map.of("students", due.size()));
    });
    return detail(id);
  }

  // ------------------------------------------------------------------ on the day

  /** The contact and medical pack, for the trip's staff only; every opening is recorded. */
  public Pack pack(UUID id) {
    Trip t = own(id);
    if (!t.status().equals("APPROVED")) {
      throw ApiException.conflict("not_approved", "The pack is ready once the trip is approved.");
    }
    boolean health = entitlements.hasModule("HEALTH_ROOM");
    List<PackRow> rows =
        jdbc.sql(
                "select st.name, "
                    + Inputs.CLASS_LABEL
                    + ", concat_ws('; ', nullif(s.contact_phone, ''), (select string_agg(g.name || ' ' || g.phone, ', ' order by sg.is_primary desc)"
                    + " from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id)),"
                    + " st.medical_alerts,"
                    + (health
                        ? " nullif(concat_ws('; ', 'Allergies: ' || h.allergies, 'Conditions: ' || h.conditions, 'Medicines: ' || h.regular_medicines, 'Emergency plan: ' || h.emergency_plan), ''),"
                        : " null,")
                    + " s.medical_note from trip_student s join student st on st.id = s.student_id"
                    + (health ? " left join health_profile h on h.student_id = st.id" : "")
                    + Inputs.CURRENT_CLASS
                    + " where s.trip_id = ? and s.consent = 'GIVEN' order by st.name")
            .param(id)
            .query((rs, i) ->
                new PackRow(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getString(6)))
            .list();
    audit.record("trips.pack_opened", "trip", id.toString(), null, null);
    String school =
        jdbc.sql("select name from organization where id = ?")
            .param(TenantContext.requireOrganizationId())
            .query(String.class)
            .single();
    return new Pack(school, t, staff(id), rows);
  }

  private List<Check> checks(UUID id) {
    return jdbc.sql(
            "select c.id, c.label, c.taken_at, u.display_name, c.present, c.expected, c.missing from trip_check c left join app_user u on u.id = c.taken_by where c.trip_id = ? order by c.taken_at desc")
        .param(id)
        .query((rs, i) ->
            new Check(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getTimestamp(3).toInstant(),
                rs.getString(4),
                rs.getInt(5),
                rs.getInt(6),
                rs.getString(7)))
        .list();
  }

  public Detail headcount(UUID id, String label, List<UUID> present) {
    Trip t = own(id);
    if (!t.status().equals("APPROVED")) {
      throw ApiException.conflict("not_approved", "Headcounts are for approved trips.");
    }
    List<Pupil> going = students(id).stream().filter(p -> p.consent().equals("GIVEN")).toList();
    Set<UUID> here = present == null ? Set.of() : Set.copyOf(present);
    if (!going.stream().map(Pupil::studentId).collect(Collectors.toSet()).containsAll(here)) {
      throw ApiException.conflict(
          "no_consent", "Someone marked present has no consent to be on this trip.");
    }
    String missing =
        going.stream()
            .filter(p -> !here.contains(p.studentId()))
            .map(Pupil::name)
            .collect(Collectors.joining(", "));
    jdbc.sql(
            "insert into trip_check (organization_id, trip_id, label, taken_by, present, expected, missing) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            id,
            Inputs.req(label, 80, "Where or when"),
            me(),
            here.size(),
            going.size(),
            missing.isEmpty() ? null : missing)
        .update();
    audit.record("trips.headcount", "trip", id.toString(), null, null);
    return detail(id);
  }

  private List<Log> log(UUID id) {
    return jdbc.sql(
            "select l.id, l.note, l.incident, u.display_name, l.written_at from trip_log l left join app_user u on u.id = l.written_by where l.trip_id = ? order by l.written_at desc")
        .param(id)
        .query((rs, i) ->
            new Log(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getBoolean(3),
                rs.getString(4),
                rs.getTimestamp(5).toInstant()))
        .list();
  }

  public Detail addLog(UUID id, String note, boolean incident) {
    own(id);
    jdbc.sql(
            "insert into trip_log (organization_id, trip_id, note, incident, written_by) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            id,
            Inputs.req(note, 2000, "Note"),
            incident,
            me())
        .update();
    audit.record("trips.log", "trip", id.toString(), null, Map.of("incident", incident));
    return detail(id);
  }

  // ------------------------------------------------------------------ for families

  record FamilyTrip(
      UUID id,
      UUID studentId,
      String studentName,
      String title,
      String destination,
      String purpose,
      Instant startsAt,
      Instant endsAt,
      String meetingPoint,
      String bring,
      String emergencyPhone,
      long feePaise,
      LocalDate consentBy,
      String consent,
      boolean open) {}

  List<FamilyTrip> forFamily(UUID studentId, String studentName) {
    return jdbc.sql(
            "select t.id, t.title, t.destination, t.purpose, t.starts_at, t.ends_at, t.meeting_point, t.bring,"
                + " t.emergency_phone, t.fee_paise, t.consent_by, s.consent from trip_student s join trip t on t.id = s.trip_id"
                + " where s.student_id = ? and t.status = 'APPROVED' and t.ends_at > now() - interval '1 day' order by t.starts_at")
        .param(studentId)
        .query((rs, i) -> {
          Instant starts = rs.getTimestamp(5).toInstant();
          LocalDate by = rs.getDate(11).toLocalDate();
          return new FamilyTrip(
              rs.getObject(1, UUID.class),
              studentId,
              studentName,
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              starts,
              rs.getTimestamp(6).toInstant(),
              rs.getString(7),
              rs.getString(8),
              rs.getString(9),
              rs.getLong(10),
              by,
              rs.getString(12),
              open(by, starts));
        })
        .list();
  }

  private static boolean open(LocalDate consentBy, Instant starts) {
    return !Inputs.today().isAfter(consentBy) && starts.isAfter(Instant.now());
  }

  void familyAnswer(
      UUID tripId,
      UUID studentId,
      UUID guardianId,
      boolean given,
      String name,
      String medical,
      String phone) {
    var facts =
        jdbc.sql("select status, consent_by, starts_at from trip where id = ?")
            .param(tripId)
            .query((rs, i) ->
                new Object[] {
                  rs.getString(1), rs.getDate(2).toLocalDate(), rs.getTimestamp(3).toInstant()
                })
            .optional()
            .orElseThrow(() -> ApiException.notFound("Trip"));
    if (!facts[0].equals("APPROVED") || !open((LocalDate) facts[1], (Instant) facts[2])) {
      throw ApiException.conflict(
          "closed", "The time for answering has passed. Please contact the school.");
    }
    answer(
        tripId,
        studentId,
        given,
        Inputs.req(name, 120, "Your full name"),
        "PORTAL",
        guardianId,
        Inputs.opt(medical, 1000, "Medical note"),
        Inputs.opt(phone, 20, "Telephone"));
  }
}
