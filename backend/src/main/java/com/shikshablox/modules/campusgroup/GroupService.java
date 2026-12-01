package com.shikshablox.modules.campusgroup;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.modules.sis.SisService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * A group of schools. Every method here may only cross from one school to another through the few
 * "reach" helpers, each with a condition that ties it to the caller's own group; nothing in this
 * class is wrapped in a transaction across schools.
 */
@Service
public class GroupService {

  static final String MODULE = "MULTI_CAMPUS";

  public record Group(UUID id, String name) {}

  public record Member(
      UUID id,
      UUID organizationId,
      String school,
      String status,
      boolean shareStudents,
      boolean shareAttendance,
      boolean shareFees) {}

  public record Membership(
      UUID id,
      UUID groupId,
      String groupName,
      String leadName,
      String status,
      boolean shareStudents,
      boolean shareAttendance,
      boolean shareFees) {}

  public record Policy(
      UUID id,
      UUID groupId,
      String title,
      String body,
      int version,
      Integer adoptedVersion,
      String localNote,
      long adoptions) {}

  public record Details(
      String name,
      String gender,
      LocalDate dateOfBirth,
      String grade,
      String previousSchool,
      List<Contact> guardians) {}

  public record Contact(String name, String phone, String email, String relation) {}

  public record Transfer(
      UUID id,
      boolean incoming,
      String studentName,
      String from,
      String to,
      String status,
      String reply,
      Details details,
      Instant offeredAt) {}

  public record Campus(UUID organizationId, String name) {}

  public record Home(
      String school,
      String code,
      boolean entitled,
      Group group,
      List<Member> members,
      List<Membership> memberships,
      List<Policy> policies,
      List<Campus> campuses,
      List<Transfer> transfers) {}

  public record Row(
      String school,
      boolean lead,
      Long students,
      Long staff,
      Double attendancePercent,
      Long collectedPaise,
      Long overduePaise) {}

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final OrganizationService organizations;
  private final SisService sis;
  private final ObjectMapper json;

  GroupService(
      JdbcClient jdbc,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      OrganizationService organizations,
      SisService sis,
      ObjectMapper json) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.entitlements = entitlements;
    this.organizations = organizations;
    this.sis = sis;
    this.json = json;
  }

  private static UUID here() {
    return TenantContext.requireOrganizationId();
  }

  /** A read across schools; every query given here must be limited to the caller's group. */
  private static <T> T across(String why, Supplier<T> work) {
    return TenantContext.callAsSystem("school group: " + why, work);
  }

  private static <T> T inSchool(UUID school, Supplier<T> work) {
    return TenantContext.callInTenant(school, work::get);
  }

  private String schoolName() {
    return jdbc.sql("select name from organization where id = ?")
        .param(here())
        .query(String.class)
        .single();
  }

  private Group myGroup() {
    return jdbc.sql("select id, name from grp_group where organization_id = ?")
        .param(here())
        .query((rs, i) -> new Group(rs.getObject(1, UUID.class), rs.getString(2)))
        .optional()
        .orElse(null);
  }

  private Group leading() {
    entitlements.requireModule(MODULE);
    Group g = myGroup();
    if (g == null) {
      throw ApiException.conflict("no_group", "Start a group first.");
    }
    return g;
  }

  private List<Membership> memberships() {
    return jdbc.sql(
            "select id, group_id, group_name, lead_name, status, share_students, share_attendance, share_fees from grp_member where organization_id = ? and status <> 'LEFT' order by invited_at")
        .param(here())
        .query((rs, i) ->
            new Membership(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getBoolean(6),
                rs.getBoolean(7),
                rs.getBoolean(8)))
        .list();
  }

  /** The schools invited to or in the caller's group. */
  private List<Member> members(UUID group) {
    return across(
        "members",
        () ->
            jdbc.sql(
                    "select id, organization_id, school_name, status, share_students, share_attendance, share_fees from grp_member where group_id = ? and status <> 'LEFT' order by school_name")
                .param(group)
                .query((rs, i) ->
                    new Member(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getBoolean(5),
                        rs.getBoolean(6),
                        rs.getBoolean(7)))
                .list());
  }

  /** The groups this school belongs to: the one it leads and those it has joined. */
  private List<UUID> myGroupIds(Group mine, List<Membership> memberships) {
    List<UUID> ids = new ArrayList<>();
    if (mine != null) {
      ids.add(mine.id());
    }
    memberships.stream()
        .filter(m -> m.status().equals("JOINED"))
        .forEach(m -> ids.add(m.groupId()));
    return ids;
  }

  private List<Policy> policies(List<UUID> groups) {
    if (groups.isEmpty()) {
      return List.of();
    }
    UUID me = here();
    return across(
        "policies",
        () ->
            jdbc.sql(
                    "select p.id, p.group_id, p.title, p.body, p.version, a.version, a.local_note,"
                        + " (select count(*) from grp_adoption x where x.policy_id = p.id and x.version = p.version)"
                        + " from grp_policy p left join grp_adoption a on a.policy_id = p.id and a.organization_id = :me"
                        + " where p.group_id in (:groups) order by p.title")
                .param("me", me)
                .param("groups", groups)
                .query((rs, i) ->
                    new Policy(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getInt(5),
                        (Integer) rs.getObject(6),
                        rs.getString(7),
                        rs.getLong(8)))
                .list());
  }

  /** The other campuses of this school's groups, as destinations for a transfer. */
  private List<Campus> campuses(List<UUID> groups) {
    if (groups.isEmpty()) {
      return List.of();
    }
    UUID me = here();
    return across(
        "campuses",
        () ->
            jdbc.sql(
                    "select distinct o.id, o.name from organization o where o.id <> :me and ("
                        + " o.id in (select organization_id from grp_group where id in (:groups))"
                        + " or o.id in (select organization_id from grp_member where group_id in (:groups) and status = 'JOINED')) order by o.name")
                .param("me", me)
                .param("groups", groups)
                .query((rs, i) -> new Campus(rs.getObject(1, UUID.class), rs.getString(2)))
                .list());
  }

  private Details parse(String s) {
    try {
      return json.readValue(s, Details.class);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private List<Transfer> transfers() {
    UUID me = here();
    return across(
        "transfers",
        () ->
            jdbc.sql(
                    "select id, to_organization = :me, student_name, from_name, to_name, status, reply, details, offered_at from grp_transfer"
                        // A withdrawn offer disappears from the receiving school.
                        + " where organization_id = :me or (to_organization = :me and status <> 'WITHDRAWN') order by offered_at desc limit 100")
                .param("me", me)
                .query((rs, i) -> {
                  boolean incoming = rs.getBoolean(2);
                  String status = rs.getString(6);
                  return new Transfer(
                      rs.getObject(1, UUID.class),
                      incoming,
                      rs.getString(3),
                      rs.getString(4),
                      rs.getString(5),
                      status,
                      rs.getString(7),
                      // Details are open to the receiver only while the offer stands.
                      incoming && !status.equals("OFFERED") ? null : parse(rs.getString(8)),
                      rs.getTimestamp(9).toInstant());
                })
                .list());
  }

  public Home home() {
    Group mine = myGroup();
    List<Membership> memberships = memberships();
    List<UUID> groups = myGroupIds(mine, memberships);
    Organization org = organizations.findByIds(List.of(here())).get(0);
    return new Home(
        org.name(),
        org.slug(),
        entitlements.hasModule(MODULE),
        mine,
        mine == null ? List.of() : members(mine.id()),
        memberships,
        policies(groups),
        campuses(groups),
        transfers());
  }

  // ------------------------------------------------------------------ the group

  public Home create(String name) {
    entitlements.requireModule(MODULE);
    if (myGroup() != null) {
      throw ApiException.conflict("exists", "This school already leads a group.");
    }
    jdbc.sql("insert into grp_group (organization_id, name) values (?, ?)")
        .params(here(), Inputs.req(name, 80, "Group name"))
        .update();
    audit.record("group.created", "grp_group", name, null, null);
    return home();
  }

  /** Invites a school by its code. The answer is the same whether or not the code exists. */
  public Home invite(String code) {
    Group group = leading();
    String slug = Inputs.req(code, 63, "School code").toLowerCase(java.util.Locale.ROOT);
    UUID me = here();
    String leadName = schoolName();
    organizations
        .findBySlug(slug)
        .filter(o -> o.active() && !o.id().equals(me))
        .ifPresent(o ->
            inSchool(
                o.id(),
                () ->
                    jdbc.sql(
                            "insert into grp_member (organization_id, group_id, group_name, lead_name, school_name) values (?, ?, ?, ?, ?)"
                                + " on conflict (organization_id, group_id) do update set status = 'INVITED', share_students = false, share_attendance = false,"
                                + " share_fees = false, invited_at = now(), answered_at = null where grp_member.status = 'LEFT'")
                        .params(o.id(), group.id(), group.name(), leadName, o.name())
                        .update()));
    audit.record("group.invited", "grp_group", group.id().toString(), null, Map.of("code", slug));
    return home();
  }

  public Home removeMember(UUID memberId) {
    Group group = leading();
    Member m =
        members(group.id()).stream()
            .filter(x -> x.id().equals(memberId))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Member"));
    end(m.organizationId(), group.id());
    audit.record("group.removed", "grp_group", group.id().toString(), null, null);
    return home();
  }

  /** Ends a school's membership and withdraws open transfers to or from it. */
  private void end(UUID school, UUID group) {
    inSchool(
        school,
        () ->
            jdbc.sql(
                    "update grp_member set status = 'LEFT', answered_at = now() where organization_id = ? and group_id = ?")
                .params(school, group)
                .update());
    across(
        "end transfers",
        () ->
            jdbc.sql(
                    "update grp_transfer set status = 'WITHDRAWN', answered_at = now() where group_id = ? and status = 'OFFERED' and (organization_id = ? or to_organization = ?)")
                .params(group, school, school)
                .update());
  }

  // ------------------------------------------------------------------ the invited school

  private Membership membership(UUID id) {
    return memberships().stream()
        .filter(m -> m.id().equals(id))
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Invitation"));
  }

  public Home answer(
      UUID membershipId, boolean accept, boolean students, boolean attendance, boolean fees) {
    Membership m = membership(membershipId);
    if (accept) {
      jdbc.sql(
              "update grp_member set status = 'JOINED', share_students = ?, share_attendance = ?, share_fees = ?, answered_at = now() where id = ?")
          .params(students, attendance, fees, m.id())
          .update();
      audit.record(
          "group.joined",
          "grp_group",
          m.groupId().toString(),
          null,
          Map.of("students", students, "attendance", attendance, "fees", fees));
    } else {
      end(here(), m.groupId());
      audit.record("group.left", "grp_group", m.groupId().toString(), null, null);
    }
    return home();
  }

  // ------------------------------------------------------------------ shared totals

  private Row row(UUID school, String name, boolean lead, boolean s, boolean a, boolean f) {
    LocalDate today = Inputs.today();
    return inSchool(
        school,
        () ->
            new Row(
                name,
                lead,
                s
                    ? jdbc.sql("select count(*) from student where status = 'ENROLLED'")
                        .query(Long.class)
                        .single()
                    : null,
                s
                    ? jdbc.sql("select count(*) from staff where status = 'ACTIVE'")
                        .query(Long.class)
                        .single()
                    : null,
                a
                    ? jdbc.sql(
                            "select (round(count(*) filter (where m.status in ('P', 'L')) * 100.0 / nullif(count(*), 0), 1))::float8"
                                + " from attendance_mark m join attendance_session x on x.id = m.session_id where x.date > ?")
                        .param(today.minusDays(30))
                        .query((rs, i) -> new Double[] {(Double) rs.getObject(1)})
                        .single()[0]
                    : null,
                f
                    ? jdbc.sql(
                            "select coalesce(sum(amount_paise), 0) from fee_payment where status = 'VALID' and paid_on >= ?")
                        .param(today.withDayOfMonth(1))
                        .query(Long.class)
                        .single()
                    : null,
                f
                    ? jdbc.sql(
                            "select coalesce(sum(amount_paise - concession_paise - paid_paise), 0) from fee_charge where not cancelled and due_date < ?")
                        .param(today)
                        .query(Long.class)
                        .single()
                    : null));
  }

  /** Totals only, and only what each school has chosen to share. */
  public List<Row> report() {
    Group group = leading();
    require("group_reports");
    UUID me = here();
    String name = schoolName();
    List<Member> joined =
        members(group.id()).stream().filter(m -> m.status().equals("JOINED")).toList();
    List<Row> rows = new ArrayList<>();
    rows.add(row(me, name, true, true, true, true));
    for (Member m : joined) {
      rows.add(
          row(
              m.organizationId(),
              m.school(),
              false,
              m.shareStudents(),
              m.shareAttendance(),
              m.shareFees()));
    }
    audit.record("group.report", "grp_group", group.id().toString(), null, null);
    return rows;
  }

  private void require(String feature) {
    if (!entitlements.hasFeature(MODULE, feature)) {
      throw new ApiException(
          HttpStatus.FORBIDDEN, "feature_not_in_plan", "This is not part of your plan.");
    }
  }

  // ------------------------------------------------------------------ policies

  public Home publish(UUID policyId, String title, String body) {
    Group group = leading();
    require("group_policies");
    String text = Inputs.req(body, 10000, "Policy");
    if (policyId == null) {
      if (jdbc.sql(
                  "insert into grp_policy (organization_id, group_id, title, body) values (?, ?, ?, ?) on conflict (group_id, title) do nothing")
              .params(here(), group.id(), Inputs.req(title, 120, "Title"), text)
              .update()
          == 0) {
        throw ApiException.conflict("duplicate", "There is already a policy with this title.");
      }
    } else if (jdbc.sql(
                "update grp_policy set body = ?, version = version + 1, published_at = now() where id = ? and organization_id = ?")
            .params(text, policyId, here())
            .update()
        == 0) {
      throw ApiException.notFound("Policy");
    }
    audit.record("group.policy_published", "grp_group", group.id().toString(), null, null);
    return home();
  }

  public Home adopt(UUID policyId, String localNote) {
    Policy p =
        policies(myGroupIds(myGroup(), memberships())).stream()
            .filter(x -> x.id().equals(policyId))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Policy"));
    jdbc.sql(
            "insert into grp_adoption (organization_id, policy_id, version, local_note, adopted_by) values (?, ?, ?, ?, ?)"
                + " on conflict (organization_id, policy_id) do update set version = excluded.version, local_note = excluded.local_note, adopted_by = excluded.adopted_by, adopted_at = now()")
        .params(
            here(),
            p.id(),
            p.version(),
            Inputs.opt(localNote, 2000, "Local note"),
            TenantContext.userId().orElse(null))
        .update();
    audit.record("group.policy_adopted", "grp_policy", p.id().toString(), null, null);
    return home();
  }

  // ------------------------------------------------------------------ transfers

  public Home offer(UUID studentId, UUID toOrganization) {
    Group mine = myGroup();
    List<Membership> memberships = memberships();
    List<UUID> groups = myGroupIds(mine, memberships);
    Campus to =
        campuses(groups).stream()
            .filter(c -> c.organizationId().equals(toOrganization))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Campus"));
    var student = sis.student(Inputs.need(studentId, "Student"));
    var s = student.student();
    if (!"ENROLLED".equals(s.status())) {
      throw ApiException.conflict("not_enrolled", "Only an enrolled student can be transferred.");
    }
    String grade =
        jdbc.sql("select c.grade from student st" + Inputs.CURRENT_CLASS + " where st.id = ?")
            .param(studentId)
            .query((rs, i) -> rs.getString(1) == null ? "" : rs.getString(1))
            .single();
    List<Contact> contacts =
        jdbc.sql(
                "select g.name, g.phone, g.email, sg.relation from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = ? order by sg.is_primary desc, g.name")
            .param(studentId)
            .query((rs, i) ->
                new Contact(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
            .list();
    String from = schoolName();
    Details details = new Details(s.name(), s.gender(), s.dateOfBirth(), grade, from, contacts);
    // The group that holds both schools.
    UUID group =
        groups.stream()
            .filter(g -> campuses(List.of(g)).stream().anyMatch(c -> c.equals(to)))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Campus"));
    try {
      jdbc.sql(
              "insert into grp_transfer (organization_id, group_id, student_id, student_name, from_name, to_organization, to_name, details) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              here(),
              group,
              studentId,
              s.name(),
              from,
              to.organizationId(),
              to.name(),
              json.writeValueAsString(details))
          .update();
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    } catch (org.springframework.dao.DuplicateKeyException e) {
      throw ApiException.conflict("open", "A transfer for this student is already waiting.");
    }
    audit.record("group.transfer_offered", "student", studentId.toString(), null, null);
    return home();
  }

  public Home withdrawOffer(UUID transferId) {
    if (jdbc.sql(
                "update grp_transfer set status = 'WITHDRAWN', answered_at = now() where id = ? and organization_id = ? and status = 'OFFERED'")
            .params(transferId, here())
            .update()
        == 0) {
      throw ApiException.conflict("closed", "This offer is no longer open.");
    }
    audit.record("group.transfer_withdrawn", "grp_transfer", transferId.toString(), null, null);
    return home();
  }

  /**
   * The receiving school's answer. Accepting creates the student here and then marks them as having
   * left the sending school.
   */
  public Home respond(UUID transferId, boolean accept, UUID sectionId, String reply) {
    UUID me = here();
    record Open(UUID source, UUID student, String details, Timestamp at) {}
    Open open =
        across(
                "transfer answer",
                () ->
                    jdbc.sql(
                            "select organization_id, student_id, details, offered_at from grp_transfer where id = ? and to_organization = ? and status = 'OFFERED'")
                        .params(transferId, me)
                        .query((rs, i) ->
                            new Open(
                                rs.getObject(1, UUID.class),
                                rs.getObject(2, UUID.class),
                                rs.getString(3),
                                rs.getTimestamp(4)))
                        .optional())
            .orElseThrow(() -> ApiException.conflict("closed", "This offer is no longer open."));
    String text = Inputs.opt(reply, 300, "Reply");
    if (accept) {
      Inputs.need(sectionId, "Class");
      Inputs.need(open.student(), "Student");
    } else {
      Inputs.need(text, "Reason");
    }
    // Claim the offer first, so that it cannot be accepted twice.
    int claimed =
        across(
            "transfer claim",
            () ->
                jdbc.sql(
                        "update grp_transfer set status = ?, reply = ?, answered_at = now() where id = ? and to_organization = ? and status = 'OFFERED'")
                    .params(accept ? "ACCEPTED" : "DECLINED", text, transferId, me)
                    .update());
    if (claimed == 0) {
      throw ApiException.conflict("closed", "This offer is no longer open.");
    }
    if (accept) {
      Details d = parse(open.details());
      try {
        sis.create(
            new SisService.StudentInput(
                null,
                d.name(),
                d.dateOfBirth(),
                d.gender(),
                null,
                Inputs.today(),
                d.previousSchool(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                sectionId,
                null,
                d.guardians().stream()
                    .map(c ->
                        new SisService.GuardianInput(
                            null,
                            c.name(),
                            c.phone(),
                            c.email(),
                            null,
                            null,
                            c.relation(),
                            null,
                            null,
                            null))
                    .toList()));
      } catch (RuntimeException e) {
        // The student could not be created here: the offer stays open.
        across(
            "transfer reopen",
            () ->
                jdbc.sql(
                        "update grp_transfer set status = 'OFFERED', reply = null, answered_at = null where id = ?")
                    .param(transferId)
                    .update());
        throw e;
      }
      inSchool(
          open.source(),
          () -> {
            try {
              sis.withdraw(
                  open.student(), Inputs.today(), "Transferred within the school group", false);
            } catch (ApiException e) {
              // Already withdrawn there, or the sending school's plan changed: nothing more to do.
            }
            return null;
          });
    }
    audit.record(
        accept ? "group.transfer_accepted" : "group.transfer_declined",
        "grp_transfer",
        transferId.toString(),
        null,
        null);
    return home();
  }
}
