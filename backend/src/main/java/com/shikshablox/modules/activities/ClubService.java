package com.shikshablox.modules.activities;

import com.shikshablox.platform.audit.AuditService;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Clubs and teams: places, waiting lists, attendance, fixtures and results. */
@Service
public class ClubService {

  public record Club(
      UUID id,
      String name,
      String kind,
      String description,
      UUID leaderUserId,
      String leader,
      String meets,
      String venue,
      Integer capacity,
      boolean signupOpen,
      boolean active,
      long enrolled,
      long waiting,
      boolean mine) {}

  public record ClubInput(
      String name,
      String kind,
      String description,
      UUID leaderUserId,
      String meets,
      String venue,
      Integer capacity,
      boolean signupOpen,
      Boolean active) {}

  public record Member(
      UUID studentId,
      String name,
      String classLabel,
      String status,
      boolean byFamily,
      Boolean presentToday,
      long attended,
      long sessions) {}

  public record Fixture(
      UUID id,
      UUID clubId,
      String club,
      String title,
      String opponent,
      String venue,
      Instant startsAt,
      String status,
      String result,
      String score,
      String note) {}

  public record FixtureInput(
      String title,
      String opponent,
      String venue,
      LocalDateTime startsAt,
      String status,
      String result,
      String score,
      String note) {}

  public record Detail(Club club, LocalDate date, List<Member> members, List<Fixture> fixtures) {}

  public record Leader(UUID id, String name) {}

  private static final Set<String> KINDS = Set.of("CLUB", "TEAM");
  private static final Set<String> STATUSES = Set.of("SCHEDULED", "PLAYED", "CANCELLED");
  private static final Set<String> RESULTS = Set.of("WON", "LOST", "DRAW", "PLACED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final ActivitySupport support;

  ClubService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, ActivitySupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  public List<Club> clubs() {
    support.require("clubs");
    return load("", Map.of());
  }

  private List<Club> load(String where, Map<String, Object> params) {
    UUID me = support.me();
    boolean manager = support.manager();
    return jdbc.sql(
            "select k.id, k.name, k.kind, k.description, k.leader_user_id, u.display_name, k.meets, k.venue,"
                + " k.capacity, k.signup_open, k.active,"
                + " (select count(*) from activity_member m where m.club_id = k.id and m.status = 'ENROLLED'),"
                + " (select count(*) from activity_member m where m.club_id = k.id and m.status = 'WAITING')"
                + " from activity_club k left join app_user u on u.id = k.leader_user_id"
                + where
                + " order by k.active desc, k.name")
        .params(params)
        .query((rs, i) -> {
          UUID leader = rs.getObject(5, UUID.class);
          return new Club(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              leader,
              rs.getString(6),
              rs.getString(7),
              rs.getString(8),
              (Integer) rs.getObject(9),
              rs.getBoolean(10),
              rs.getBoolean(11),
              rs.getLong(12),
              rs.getLong(13),
              manager || (me != null && me.equals(leader)));
        })
        .list();
  }

  private Club club(UUID id) {
    return load(" where k.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Club"));
  }

  /** The club, refused to a teacher who does not lead it. */
  private Club own(UUID id) {
    support.require("clubs");
    Club c = club(id);
    if (!c.mine()) {
      throw ApiException.conflict("not_yours", "Only the person who leads this group can do this.");
    }
    return c;
  }

  /** Studio users who can lead a club. */
  public List<Leader> leaders() {
    support.require("clubs");
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role in ('TEACHER', 'SCHOOL_ADMIN') order by u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> new Leader(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  public Detail save(UUID id, ClubInput in) {
    support.require("clubs");
    String name = Inputs.req(in.name(), 80, "Name");
    String kind = Inputs.oneOf(in.kind(), KINDS, "kind");
    Integer capacity =
        in.capacity() == null ? null : Inputs.between(in.capacity(), 1, 500, "Places");
    if (in.leaderUserId() != null
        && leaders().stream().noneMatch(l -> l.id().equals(in.leaderUserId()))) {
      throw ApiException.badRequest("invalid_value", "Choose a leader from the list.");
    }
    if (in.signupOpen()) {
      support.require("club_signup");
    }
    UUID saved = id == null ? UUID.randomUUID() : id;
    try {
      tx.executeWithoutResult(t -> {
        if (id != null) {
          club(id);
        }
        jdbc.sql(
                "insert into activity_club (id, organization_id, name, kind, description, leader_user_id, meets, venue, capacity, signup_open, active)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do update set name = excluded.name, kind = excluded.kind,"
                    + " description = excluded.description, leader_user_id = excluded.leader_user_id, meets = excluded.meets,"
                    + " venue = excluded.venue, capacity = excluded.capacity, signup_open = excluded.signup_open, active = excluded.active")
            .params(
                saved,
                TenantContext.requireOrganizationId(),
                name,
                kind,
                Inputs.opt(in.description(), 500, "Description"),
                in.leaderUserId(),
                Inputs.opt(in.meets(), 120, "Meets"),
                Inputs.opt(in.venue(), 80, "Venue"),
                capacity,
                in.signupOpen(),
                in.active() == null || in.active())
            .update();
        promote(saved);
        audit.record("activities.club_saved", "activity_club", saved.toString(), null, null);
      });
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a group with this name.");
    }
    return detail(saved, null);
  }

  public void delete(UUID id) {
    support.require("clubs");
    club(id);
    long history =
        jdbc.sql(
                "select (select count(*) from activity_attendance where club_id = ?) + (select count(*) from activity_fixture where club_id = ?)")
            .params(id, id)
            .query(Long.class)
            .single();
    if (history > 0) {
      throw ApiException.conflict(
          "has_history", "This group has attendance or fixtures. Mark it as not running instead.");
    }
    jdbc.sql("delete from activity_club where id = ?").param(id).update();
    audit.record("activities.club_removed", "activity_club", id.toString(), null, null);
  }

  public Detail detail(UUID id, LocalDate date) {
    support.require("clubs");
    Club c = club(id);
    LocalDate on = date == null ? Inputs.today() : date;
    List<Member> members =
        jdbc.sql(
                "select st.id, st.name, "
                    + Inputs.CLASS_LABEL
                    + ", m.status, m.by_family,"
                    + " (select a.present from activity_attendance a where a.club_id = m.club_id and a.student_id = st.id and a.held_on = :on),"
                    + " (select count(*) from activity_attendance a where a.club_id = m.club_id and a.student_id = st.id and a.present),"
                    + " (select count(*) from activity_attendance a where a.club_id = m.club_id and a.student_id = st.id)"
                    + " from activity_member m join student st on st.id = m.student_id"
                    + Inputs.CURRENT_CLASS
                    + " where m.club_id = :club order by m.status, case when m.status = 'WAITING' then m.joined_at end, st.name")
            .param("club", id)
            .param("on", on)
            .query((rs, i) ->
                new Member(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getBoolean(5),
                    (Boolean) rs.getObject(6),
                    rs.getLong(7),
                    rs.getLong(8)))
            .list();
    return new Detail(c, on, members, fixtures(" where f.club_id = ?", id));
  }

  public Detail addMember(UUID clubId, UUID studentId) {
    own(clubId);
    support.studentName(Inputs.need(studentId, "Student"));
    join(clubId, studentId, false);
    return detail(clubId, null);
  }

  public Detail removeMember(UUID clubId, UUID studentId) {
    own(clubId);
    leave(clubId, studentId);
    return detail(clubId, null);
  }

  /** Adds a member, who waits when the group is full. */
  void join(UUID clubId, UUID studentId, boolean byFamily) {
    tx.executeWithoutResult(t -> {
      Integer capacity =
          jdbc.sql("select capacity from activity_club where id = ? for update")
              .param(clubId)
              .query((rs, i) -> new Integer[] {(Integer) rs.getObject(1)})
              .optional()
              .orElseThrow(() -> ApiException.notFound("Club"))[0];
      String status = ActivityRules.placeFor(capacity, enrolled(clubId));
      int n =
          jdbc.sql(
                  "insert into activity_member (organization_id, club_id, student_id, status, by_family) values (?, ?, ?, ?, ?)"
                      + " on conflict (club_id, student_id) do nothing")
              .params(TenantContext.requireOrganizationId(), clubId, studentId, status, byFamily)
              .update();
      if (n == 0) {
        throw ApiException.conflict("duplicate", "This student has already joined.");
      }
      audit.record(
          "activities.joined",
          "activity_club",
          clubId.toString(),
          null,
          Map.of("student", studentId.toString(), "status", status));
    });
  }

  void leave(UUID clubId, UUID studentId) {
    tx.executeWithoutResult(t -> {
      jdbc.sql("select id from activity_club where id = ? for update")
          .param(clubId)
          .query(UUID.class)
          .optional();
      int n =
          jdbc.sql("delete from activity_member where club_id = ? and student_id = ?")
              .params(clubId, studentId)
              .update();
      if (n == 0) {
        throw ApiException.notFound("Member");
      }
      promote(clubId);
      audit.record(
          "activities.left",
          "activity_club",
          clubId.toString(),
          null,
          Map.of("student", studentId.toString()));
    });
  }

  private long enrolled(UUID clubId) {
    return jdbc.sql(
            "select count(*) from activity_member where club_id = ? and status = 'ENROLLED'")
        .param(clubId)
        .query(Long.class)
        .single();
  }

  /** Gives free places to whoever has waited longest. */
  private void promote(UUID clubId) {
    jdbc.sql(
            "update activity_member m set status = 'ENROLLED' from (select w.student_id,"
                + " row_number() over (order by w.joined_at) n from activity_member w where w.club_id = :club and w.status = 'WAITING') q,"
                + " (select coalesce(k.capacity - (select count(*) from activity_member e where e.club_id = k.id and e.status = 'ENROLLED'), 100000) free"
                + " from activity_club k where k.id = :club) f"
                + " where m.club_id = :club and m.student_id = q.student_id and q.n <= f.free")
        .param("club", clubId)
        .update();
  }

  public Detail attendance(UUID clubId, LocalDate date, List<UUID> present) {
    own(clubId);
    LocalDate on = date == null ? Inputs.today() : date;
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "Attendance cannot be taken in advance.");
    }
    Set<UUID> here = present == null ? Set.of() : Set.copyOf(present);
    tx.executeWithoutResult(t -> {
      List<UUID> members =
          jdbc.sql(
                  "select student_id from activity_member where club_id = ? and status = 'ENROLLED'")
              .param(clubId)
              .query(UUID.class)
              .list();
      for (UUID s : members) {
        jdbc.sql(
                "insert into activity_attendance (organization_id, club_id, student_id, held_on, present) values (?, ?, ?, ?, ?)"
                    + " on conflict (club_id, held_on, student_id) do update set present = excluded.present")
            .params(TenantContext.requireOrganizationId(), clubId, s, on, here.contains(s))
            .update();
      }
      audit.record("activities.attendance", "activity_club", clubId.toString(), null, null);
    });
    return detail(clubId, on);
  }

  private List<Fixture> fixtures(String where, Object... params) {
    return jdbc.sql(
            "select f.id, k.id, k.name, f.title, f.opponent, f.venue, f.starts_at, f.status, f.result, f.score, f.note"
                + " from activity_fixture f join activity_club k on k.id = f.club_id"
                + where
                + " order by f.starts_at desc limit 100")
        .params(params)
        .query((rs, i) ->
            new Fixture(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getTimestamp(7).toInstant(),
                rs.getString(8),
                rs.getString(9),
                rs.getString(10),
                rs.getString(11)))
        .list();
  }

  public Detail saveFixture(UUID clubId, UUID id, FixtureInput in) {
    support.require("fixtures");
    own(clubId);
    String status =
        in.status() == null ? "SCHEDULED" : Inputs.oneOf(in.status(), STATUSES, "status");
    String result = in.result() == null ? null : Inputs.oneOf(in.result(), RESULTS, "result");
    Instant at = Inputs.need(in.startsAt(), "Date and time").atZone(Inputs.IST).toInstant();
    if (status.equals("PLAYED") && at.isAfter(Instant.now())) {
      throw ApiException.badRequest(
          "invalid_value", "A fixture still to come cannot have been played.");
    }
    if (result != null && !status.equals("PLAYED")) {
      throw ApiException.badRequest(
          "invalid_value", "Mark the fixture as played to give a result.");
    }
    UUID saved = id == null ? UUID.randomUUID() : id;
    if (id != null && fixtures(" where f.id = ? and f.club_id = ?", id, clubId).isEmpty()) {
      throw ApiException.notFound("Fixture");
    }
    jdbc.sql(
            "insert into activity_fixture (id, organization_id, club_id, title, opponent, venue, starts_at, status, result, score, note)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do update set title = excluded.title, opponent = excluded.opponent,"
                + " venue = excluded.venue, starts_at = excluded.starts_at, status = excluded.status, result = excluded.result,"
                + " score = excluded.score, note = excluded.note")
        .params(
            saved,
            TenantContext.requireOrganizationId(),
            clubId,
            Inputs.req(in.title(), 120, "Title"),
            Inputs.opt(in.opponent(), 120, "Opponent"),
            Inputs.opt(in.venue(), 120, "Venue"),
            Timestamp.from(at),
            status,
            result,
            Inputs.opt(in.score(), 60, "Score"),
            Inputs.opt(in.note(), 300, "Note"))
        .update();
    audit.record("activities.fixture_saved", "activity_fixture", saved.toString(), null, null);
    return detail(clubId, null);
  }

  // ------------------------------------------------------------------ for families

  public record FamilyClub(
      UUID id,
      String name,
      String kind,
      String description,
      String meets,
      String venue,
      String status,
      boolean full) {}

  /** The groups the child is in, and those the family may ask to join. */
  List<FamilyClub> forStudent(UUID studentId) {
    return jdbc.sql(
            "select k.id, k.name, k.kind, k.description, k.meets, k.venue, m.status,"
                + " k.capacity is not null and (select count(*) from activity_member x where x.club_id = k.id and x.status = 'ENROLLED') >= k.capacity"
                + " from activity_club k left join activity_member m on m.club_id = k.id and m.student_id = ?"
                + " where k.active and (m.student_id is not null or k.signup_open) order by m.status nulls last, k.name")
        .param(studentId)
        .query((rs, i) ->
            new FamilyClub(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getBoolean(8)))
        .list();
  }

  boolean signupOpen(UUID clubId) {
    return jdbc.sql("select signup_open and active from activity_club where id = ?")
        .param(clubId)
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  /** Coming fixtures of the groups the child belongs to. */
  List<Fixture> comingFor(UUID studentId) {
    return fixtures(
        " join activity_member m on m.club_id = k.id and m.student_id = ? and m.status = 'ENROLLED'"
            + " where f.status = 'SCHEDULED' and f.starts_at > now() - interval '1 day'",
        studentId);
  }
}
