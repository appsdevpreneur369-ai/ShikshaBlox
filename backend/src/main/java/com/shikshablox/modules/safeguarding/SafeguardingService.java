package com.shikshablox.modules.safeguarding;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Concerns, restricted cases, the safeguarding team and the policy. */
@Service
public class SafeguardingService {

  static final String MODULE = "SAFEGUARDING";

  public record Contact(String name, String duty, String phone) {}

  public record Mine(
      UUID id, String number, String child, Instant reportedAt, String urgency, String progress) {}

  public record Policy(int version, String title, String body, boolean acknowledged) {}

  public record Home(
      String duty,
      boolean canAppoint,
      boolean hasCases,
      boolean referrals,
      boolean namedAccess,
      boolean policyAvailable,
      List<Contact> contacts,
      List<Mine> mine,
      Policy policy) {}

  public record ConcernInput(
      UUID studentId,
      String childNamed,
      String category,
      String urgency,
      String account,
      LocalDateTime observedAt,
      String place,
      UUID aboutUserId) {}

  public record CaseRow(
      UUID id,
      String number,
      String child,
      String classLabel,
      String category,
      String urgency,
      String status,
      boolean pocso,
      Instant reportedAt,
      String assignedTo,
      long overdue) {}

  public record Entry(
      UUID id,
      String kind,
      String body,
      String agency,
      String reference,
      LocalDate dueOn,
      Instant doneAt,
      String author,
      Instant writtenAt) {}

  public record Grant(UUID userId, String name, String reason, boolean emergency, Instant endsAt) {}

  public record Case(
      CaseRow row,
      String account,
      Instant observedAt,
      String place,
      String reportedBy,
      String aboutStaff,
      UUID assignedToId,
      String closingReason,
      boolean team,
      List<Entry> chronology,
      List<Grant> access,
      List<CaseRow> otherCases) {}

  public record EntryInput(
      String kind, String body, String agency, String reference, LocalDate dueOn) {}

  public record CaseUpdate(
      String status, String urgency, Boolean pocso, UUID assignedTo, String reason) {}

  /** What an administrator outside the team may see: that a case exists, and nothing about whom. */
  public record Register(
      UUID id, String number, String status, String urgency, Instant reportedAt) {}

  public record Person(UUID userId, String name, String duty) {}

  public record Acknowledgement(UUID userId, String name, Instant at) {}

  private static final Set<String> CATEGORIES =
      Set.of(
          "PHYSICAL", "EMOTIONAL", "SEXUAL", "NEGLECT", "BULLYING", "ONLINE", "SELF_HARM", "OTHER");
  private static final Set<String> URGENCY = Set.of("ROUTINE", "URGENT", "IMMEDIATE");
  private static final Set<String> STATUS = Set.of("OPEN", "CLOSED");
  private static final Set<String> KINDS =
      Set.of("NOTE", "ACTION", "MEETING", "DECISION", "REFERRAL");
  private static final Set<String> DUTIES = Set.of("LEAD", "DEPUTY", "COMMITTEE");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  SafeguardingService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  private boolean has(String feature) {
    return entitlements.hasFeature(MODULE, feature);
  }

  private void require(String feature) {
    entitlements.requireModule(MODULE);
    if (!has(feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "feature_not_in_plan",
          "This feature is available on the Standard plan.");
    }
  }

  private static UUID me() {
    return TenantContext.userId()
        .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Sign in."));
  }

  private static boolean administrator() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("school:manage"));
  }

  private String duty(UUID user) {
    return jdbc.sql("select duty from safeguarding_member where user_id = ?")
        .param(user)
        .query(String.class)
        .optional()
        .orElse(null);
  }

  private String myName() {
    return jdbc.sql("select display_name from app_user where id = ?")
        .param(me())
        .query(String.class)
        .optional()
        .orElse("Staff");
  }

  private static ApiException notFound() {
    // The same answer whether the case does not exist or may not be opened.
    return ApiException.notFound("Case");
  }

  // ------------------------------------------------------------------ everyone on the staff

  public Home home() {
    require("concerns");
    UUID me = me();
    List<Contact> contacts =
        jdbc.sql(
                "select u.display_name, m.duty, s.phone from safeguarding_member m join app_user u on u.id = m.user_id"
                    + " left join staff s on s.user_id = u.id and s.organization_id = m.organization_id"
                    + " where m.duty in ('LEAD', 'DEPUTY') order by m.duty desc, u.display_name")
            .query((rs, i) -> new Contact(rs.getString(1), rs.getString(2), rs.getString(3)))
            .list();
    List<Mine> mine =
        jdbc.sql(
                "select c.id, c.number, coalesce(st.name, c.child_named), c.reported_at, c.urgency, c.status"
                    + " from safeguarding_concern c left join student st on st.id = c.student_id"
                    + " where c.reported_by = ? order by c.reported_at desc limit 20")
            .param(me)
            .query((rs, i) ->
                new Mine(
                    rs.getObject(1, UUID.class),
                    number(rs.getInt(2)),
                    rs.getString(3),
                    rs.getTimestamp(4).toInstant(),
                    rs.getString(5),
                    switch (rs.getString(6)) {
                      case "NEW" -> "Received";
                      case "OPEN" -> "Being handled";
                      default -> "Closed";
                    }))
            .list();
    return new Home(
        duty(me),
        administrator(),
        has("safeguarding_cases"),
        has("referrals"),
        has("named_access"),
        has("policy_ack"),
        contacts,
        mine,
        has("policy_ack") ? policy(me) : null);
  }

  private static String number(int n) {
    return String.format("SG-%04d", n);
  }

  public Home report(ConcernInput in) {
    require("concerns");
    UUID me = me();
    UUID student = in.studentId();
    String named = Inputs.opt(in.childNamed(), 200, "Child's name");
    if (student == null && named == null) {
      throw ApiException.badRequest("missing_field", "Say which child this is about.");
    }
    if (student != null
        && jdbc.sql("select count(*) from student where id = ?")
                .param(student)
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.notFound("Student");
    }
    Instant seen =
        in.observedAt() == null ? Instant.now() : in.observedAt().atZone(Inputs.IST).toInstant();
    if (seen.isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) {
      throw ApiException.badRequest("invalid_value", "The time cannot be in the future.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql("select pg_advisory_xact_lock(hashtext('sg' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      UUID id =
          jdbc.sql(
                  "insert into safeguarding_concern (organization_id, number, student_id, child_named, category, urgency, account, observed_at, place, about_user_id, reported_by, reporter_name)"
                      + " values (?, (select coalesce(max(number), 0) + 1 from safeguarding_concern), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  student,
                  student == null ? named : null,
                  Inputs.oneOf(in.category(), CATEGORIES, "kind of concern"),
                  Inputs.oneOf(in.urgency(), URGENCY, "urgency"),
                  Inputs.req(in.account(), 4000, "What you saw or heard"),
                  Timestamp.from(seen),
                  Inputs.opt(in.place(), 120, "Place"),
                  in.aboutUserId(),
                  me,
                  myName())
              .query(UUID.class)
              .single();
      // The audit log says that a concern was made, never about whom.
      audit.record("safeguarding.reported", "safeguarding_concern", id.toString(), null, null);
    });
    return home();
  }

  // ------------------------------------------------------------------ cases

  private static final String ROW =
      "select c.id, c.number, coalesce(st.name, c.child_named), "
          + Inputs.CLASS_LABEL
              .replace("c.id", "k.id")
              .replace("c.grade", "k.grade")
              .replace("c.section", "k.section")
          + ", c.category, c.urgency, c.status, c.pocso, c.reported_at, a.display_name,"
          + " (select count(*) from safeguarding_entry x where x.concern_id = c.id and x.done_at is null and x.due_on < current_date)"
          + " from safeguarding_concern c left join student st on st.id = c.student_id"
          + " left join sis_settings y on y.organization_id = c.organization_id"
          + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
          + " left join class_section k on k.id = e.class_section_id"
          + " left join app_user a on a.id = c.assigned_to";

  /** Only the cases the signed-in person may open. */
  private List<CaseRow> rows(String and, Map<String, Object> params) {
    UUID me = me();
    return jdbc.sql(
            ROW
                + " where c.about_user_id is distinct from :me"
                + " and (:team or exists (select 1 from safeguarding_access g where g.concern_id = c.id and g.user_id = :me and g.ends_at > now()))"
                + and
                + " order by (c.status = 'CLOSED'), case c.urgency when 'IMMEDIATE' then 0 when 'URGENT' then 1 else 2 end, c.reported_at desc")
        .param("me", me)
        .param("team", duty(me) != null)
        .params(params)
        .query((rs, i) ->
            new CaseRow(
                rs.getObject(1, UUID.class),
                number(rs.getInt(2)),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getBoolean(8),
                rs.getTimestamp(9).toInstant(),
                rs.getString(10),
                rs.getLong(11)))
        .list();
  }

  public List<CaseRow> cases() {
    require("safeguarding_cases");
    return rows("", Map.of());
  }

  /** The case row, or "not found" when this person may not open it. */
  private CaseRow guard(UUID id) {
    require("safeguarding_cases");
    UUID me = me();
    var facts =
        jdbc.sql(
                "select c.about_user_id, exists (select 1 from safeguarding_access g where g.concern_id = c.id and g.user_id = ? and g.ends_at > now())"
                    + " from safeguarding_concern c where c.id = ?")
            .params(me, id)
            .query((rs, i) -> new Object[] {rs.getObject(1, UUID.class), rs.getBoolean(2)})
            .optional()
            .orElseThrow(SafeguardingService::notFound);
    if (!AccessRules.mayOpen(me, duty(me) != null, (Boolean) facts[1], (UUID) facts[0])) {
      throw notFound();
    }
    return rows(" and c.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(SafeguardingService::notFound);
  }

  public Case open(UUID id) {
    guard(id);
    audit.record("safeguarding.case_opened", "safeguarding_concern", id.toString(), null, null);
    return view(id);
  }

  private Case view(UUID id) {
    CaseRow row = guard(id);
    boolean team = duty(me()) != null;
    List<Entry> chronology =
        jdbc.sql(
                "select id, kind, body, agency, reference, due_on, done_at, author_name, written_at from safeguarding_entry where concern_id = ? order by written_at")
            .param(id)
            .query((rs, i) -> {
              var due = rs.getDate(6);
              Timestamp done = rs.getTimestamp(7);
              return new Entry(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  rs.getString(5),
                  due == null ? null : due.toLocalDate(),
                  done == null ? null : done.toInstant(),
                  rs.getString(8),
                  rs.getTimestamp(9).toInstant());
            })
            .list();
    List<Grant> access =
        team
            ? jdbc.sql(
                    "select g.user_id, u.display_name, g.reason, g.emergency, g.ends_at from safeguarding_access g join app_user u on u.id = g.user_id"
                        + " where g.concern_id = ? and g.ends_at > now() order by g.granted_at")
                .param(id)
                .query((rs, i) ->
                    new Grant(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getBoolean(4),
                        rs.getTimestamp(5).toInstant()))
                .list()
            : List.of();
    List<CaseRow> others =
        team
            ? rows(
                " and c.id <> :id and c.student_id = (select student_id from safeguarding_concern where id = :id)",
                Map.of("id", id))
            : List.of();
    return jdbc.sql(
            "select c.account, c.observed_at, c.place, c.reporter_name, u.display_name, c.assigned_to, c.closing_reason"
                + " from safeguarding_concern c left join app_user u on u.id = c.about_user_id where c.id = ?")
        .param(id)
        .query((rs, i) ->
            new Case(
                row,
                rs.getString(1),
                rs.getTimestamp(2).toInstant(),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getObject(6, UUID.class),
                rs.getString(7),
                team,
                chronology,
                access,
                others))
        .single();
  }

  private void write(
      UUID concern, String kind, String body, String agency, String reference, LocalDate due) {
    jdbc.sql(
            "insert into safeguarding_entry (organization_id, concern_id, kind, body, agency, reference, due_on, author_id, author_name)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            concern,
            kind,
            body,
            agency,
            reference,
            due,
            me(),
            myName())
        .update();
  }

  public Case addEntry(UUID id, EntryInput in) {
    guard(id);
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind of entry");
    String agency = Inputs.opt(in.agency(), 120, "Agency");
    if (kind.equals("REFERRAL")) {
      require("referrals");
      Inputs.need(agency, "Who it was referred to");
    }
    write(
        id,
        kind,
        Inputs.req(in.body(), 4000, "What happened"),
        agency,
        Inputs.opt(in.reference(), 80, "Reference"),
        kind.equals("ACTION") ? in.dueOn() : null);
    return view(id);
  }

  public Case done(UUID id, UUID entryId) {
    guard(id);
    int n =
        jdbc.sql(
                "update safeguarding_entry set done_at = now() where id = ? and concern_id = ? and kind = 'ACTION' and done_at is null")
            .params(entryId, id)
            .update();
    if (n == 0) {
      throw ApiException.conflict("already_done", "This action is already marked as done.");
    }
    audit.record("safeguarding.action_done", "safeguarding_concern", id.toString(), null, null);
    return view(id);
  }

  public Case update(UUID id, CaseUpdate in) {
    CaseRow row = guard(id);
    requireTeam();
    String status = in.status() == null ? null : Inputs.oneOf(in.status(), STATUS, "status");
    String urgency = in.urgency() == null ? null : Inputs.oneOf(in.urgency(), URGENCY, "urgency");
    String reason = Inputs.opt(in.reason(), 500, "Reason");
    if ("CLOSED".equals(status) && reason == null) {
      throw ApiException.badRequest("missing_field", "Say why the case is being closed.");
    }
    if (in.assignedTo() != null && duty(in.assignedTo()) == null) {
      throw ApiException.badRequest("invalid_value", "Assign someone on the safeguarding team.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql(
              "update safeguarding_concern set status = coalesce(:status, status), urgency = coalesce(:urgency, urgency),"
                  + " pocso = coalesce(:pocso, pocso), assigned_to = coalesce(:assigned, assigned_to),"
                  + " closed_at = case when :status = 'CLOSED' then now() when :status = 'OPEN' then null else closed_at end,"
                  + " closing_reason = case when :status = 'CLOSED' then :reason when :status = 'OPEN' then null else closing_reason end"
                  + " where id = :id")
          .param("status", status, java.sql.Types.VARCHAR)
          .param("urgency", urgency, java.sql.Types.VARCHAR)
          .param("pocso", in.pocso(), java.sql.Types.BOOLEAN)
          .param("assigned", in.assignedTo(), java.sql.Types.OTHER)
          .param("reason", reason, java.sql.Types.VARCHAR)
          .param("id", id)
          .update();
      if (status != null && !status.equals(row.status())) {
        write(
            id,
            "STATUS",
            status.equals("CLOSED") ? "Case closed: " + reason : "Case opened",
            null,
            null,
            null);
      }
      if (Boolean.TRUE.equals(in.pocso()) && !row.pocso()) {
        write(id, "STATUS", "Marked as a POCSO matter", null, null, null);
      }
      audit.record("safeguarding.case_changed", "safeguarding_concern", id.toString(), null, null);
    });
    return view(id);
  }

  private void requireTeam() {
    if (duty(me()) == null) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "not_allowed", "Only the safeguarding team can do this.");
    }
  }

  public Case grant(UUID id, UUID userId, String reason, Integer days) {
    require("named_access");
    guard(id);
    requireTeam();
    UUID user = Inputs.need(userId, "Person");
    String why = Inputs.req(reason, 300, "Reason");
    int length = Inputs.between(days, 1, 90, "Days");
    String name =
        staffUsers().stream()
            .filter(p -> p.userId().equals(user))
            .map(Person::name)
            .findFirst()
            .orElseThrow(() -> ApiException.badRequest("invalid_value", "Choose a staff member."));
    tx.executeWithoutResult(t -> {
      give(id, user, why, false, Instant.now().plus(length, ChronoUnit.DAYS));
      write(id, "ACCESS", name + " given access for " + length + " days: " + why, null, null, null);
      audit.record(
          "safeguarding.access_granted",
          "safeguarding_concern",
          id.toString(),
          null,
          Map.of("user", user.toString()));
    });
    return view(id);
  }

  private void give(UUID concern, UUID user, String reason, boolean emergency, Instant until) {
    jdbc.sql(
            "insert into safeguarding_access (organization_id, concern_id, user_id, reason, emergency, ends_at) values (?, ?, ?, ?, ?, ?)"
                + " on conflict (concern_id, user_id) do update set reason = excluded.reason, emergency = excluded.emergency,"
                + " granted_at = now(), ends_at = excluded.ends_at")
        .params(
            TenantContext.requireOrganizationId(),
            concern,
            user,
            reason,
            emergency,
            Timestamp.from(until))
        .update();
  }

  public Case revoke(UUID id, UUID userId) {
    guard(id);
    requireTeam();
    tx.executeWithoutResult(t -> {
      if (jdbc.sql("delete from safeguarding_access where concern_id = ? and user_id = ?")
              .params(id, userId)
              .update()
          > 0) {
        write(id, "ACCESS", "Access ended", null, null, null);
        audit.record(
            "safeguarding.access_ended", "safeguarding_concern", id.toString(), null, null);
      }
    });
    return view(id);
  }

  // ------------------------------------------------------------------ administrators

  private static void requireAdministrator() {
    if (!administrator()) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "not_allowed", "Only a school administrator can do this.");
    }
  }

  public List<Register> register() {
    require("safeguarding_cases");
    requireAdministrator();
    return jdbc.sql(
            "select id, number, status, urgency, reported_at from safeguarding_concern where about_user_id is distinct from ? order by reported_at desc limit 200")
        .param(me())
        .query((rs, i) ->
            new Register(
                rs.getObject(1, UUID.class),
                number(rs.getInt(2)),
                rs.getString(3),
                rs.getString(4),
                rs.getTimestamp(5).toInstant()))
        .list();
  }

  /** One hour's access for an administrator, written into the case where the team will see it. */
  public Case emergency(UUID id, String reason) {
    require("safeguarding_cases");
    requireAdministrator();
    String why = Inputs.req(reason, 300, "Reason");
    UUID me = me();
    if (register().stream().noneMatch(r -> r.id().equals(id))) {
      throw notFound();
    }
    tx.executeWithoutResult(t -> {
      give(id, me, why, true, Instant.now().plus(1, ChronoUnit.HOURS));
      write(id, "ACCESS", "Emergency access for one hour: " + why, null, null, null);
      audit.record(
          "safeguarding.emergency_access", "safeguarding_concern", id.toString(), null, null);
    });
    return view(id);
  }

  public List<Person> staffUsers() {
    require("concerns");
    return jdbc.sql(
            "select u.id, u.display_name, m.duty from role_assignment r join app_user u on u.id = r.user_id"
                + " left join safeguarding_member m on m.user_id = u.id and m.organization_id = r.organization_id"
                + " where r.organization_id = ? and r.role <> 'VIEWER' group by u.id, u.display_name, m.duty order by u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list();
  }

  public List<Person> appoint(UUID userId, String duty) {
    require("concerns");
    requireAdministrator();
    appointUnchecked(userId, Inputs.oneOf(duty, DUTIES, "duty"));
    return staffUsers();
  }

  /** Used by the demo data, which has no signed-in administrator. */
  public void appointUnchecked(UUID userId, String duty) {
    UUID user = Inputs.need(userId, "Person");
    if (staffUsers().stream().noneMatch(p -> p.userId().equals(user))) {
      throw ApiException.badRequest("invalid_value", "Choose a staff member.");
    }
    jdbc.sql(
            "insert into safeguarding_member (organization_id, user_id, duty) values (?, ?, ?)"
                + " on conflict (organization_id, user_id) do update set duty = excluded.duty")
        .params(TenantContext.requireOrganizationId(), user, duty)
        .update();
    audit.record("safeguarding.appointed", "app_user", user.toString(), null, Map.of("duty", duty));
  }

  public List<Person> remove(UUID userId) {
    require("concerns");
    requireAdministrator();
    if (jdbc.sql("delete from safeguarding_member where user_id = ?").param(userId).update() > 0) {
      audit.record("safeguarding.removed", "app_user", userId.toString(), null, null);
    }
    return staffUsers();
  }

  // ------------------------------------------------------------------ policy

  private Policy policy(UUID me) {
    return jdbc.sql(
            "select p.version, p.title, p.body, exists (select 1 from safeguarding_ack a where a.version = p.version and a.user_id = ?)"
                + " from safeguarding_policy p order by p.version desc limit 1")
        .param(me)
        .query(
            (rs, i) -> new Policy(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)))
        .optional()
        .orElse(null);
  }

  public Home publishPolicy(String title, String body) {
    require("policy_ack");
    if (!administrator() && duty(me()) == null) {
      throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Only the team can do this.");
    }
    String t = Inputs.req(title, 120, "Title");
    String b = Inputs.req(body, 20000, "Policy");
    jdbc.sql(
            "insert into safeguarding_policy (organization_id, version, title, body)"
                + " values (?, (select coalesce(max(version), 0) + 1 from safeguarding_policy), ?, ?)")
        .params(TenantContext.requireOrganizationId(), t, b)
        .update();
    audit.record("safeguarding.policy_published", "safeguarding_policy", t, null, null);
    return home();
  }

  public Home acknowledge(int version) {
    require("policy_ack");
    Policy current = policy(me());
    if (current == null || current.version() != version) {
      throw ApiException.conflict("changed", "The policy has changed. Read the latest one.");
    }
    jdbc.sql(
            "insert into safeguarding_ack (organization_id, version, user_id) values (?, ?, ?) on conflict do nothing")
        .params(TenantContext.requireOrganizationId(), version, me())
        .update();
    return home();
  }

  public List<Acknowledgement> acknowledgements() {
    require("policy_ack");
    if (!administrator() && duty(me()) == null) {
      throw new ApiException(HttpStatus.FORBIDDEN, "not_allowed", "Only the team can see this.");
    }
    return jdbc.sql(
            "select u.id, u.display_name, a.acknowledged_at from role_assignment r join app_user u on u.id = r.user_id"
                + " left join safeguarding_ack a on a.user_id = u.id and a.organization_id = r.organization_id"
                + "   and a.version = (select max(version) from safeguarding_policy)"
                + " where r.organization_id = ? and r.role <> 'VIEWER' group by u.id, u.display_name, a.acknowledged_at"
                + " order by a.acknowledged_at nulls first, u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> {
          Timestamp at = rs.getTimestamp(3);
          return new Acknowledgement(
              rs.getObject(1, UUID.class), rs.getString(2), at == null ? null : at.toInstant());
        })
        .list();
  }
}
