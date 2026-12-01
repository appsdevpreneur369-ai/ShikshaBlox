package com.shikshablox.modules.activities;

import com.shikshablox.modules.sis.SisService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Houses, house points, achievements and their certificates. */
@Service
public class HouseService {

  public record House(
      UUID id, String name, String colour, String motto, long members, long points) {}

  public record HouseInput(String name, String colour, String motto) {}

  public record Point(
      UUID id,
      String house,
      String colour,
      String studentName,
      int points,
      String reason,
      String awardedBy,
      Instant awardedAt,
      boolean cancelled,
      boolean canCancel) {}

  public record PointInput(UUID houseId, UUID studentId, Integer points, String reason) {}

  public record Achievement(
      UUID id,
      UUID studentId,
      String studentName,
      String classLabel,
      UUID clubId,
      String club,
      String title,
      String level,
      String award,
      LocalDate achievedOn,
      String number) {}

  public record AchievementInput(
      UUID studentId,
      UUID clubId,
      String title,
      String level,
      String award,
      LocalDate achievedOn) {}

  public record Certificate(String school, Achievement achievement) {}

  public record Overview(
      boolean manager,
      boolean clubs,
      boolean certificates,
      String year,
      List<House> houses,
      List<Point> recent) {}

  static final Set<String> LEVELS =
      Set.of("SCHOOL", "INTER_SCHOOL", "DISTRICT", "STATE", "NATIONAL", "INTERNATIONAL");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final SisService sis;
  private final ActivitySupport support;

  HouseService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      SisService sis,
      ActivitySupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.sis = sis;
    this.support = support;
  }

  public Overview overview() {
    support.require("houses");
    return new Overview(
        support.manager(),
        support.has("clubs"),
        support.has("activity_certificates"),
        support.year(),
        houses(),
        points(null, 30));
  }

  /** Houses with this year's totals, the leader first. */
  public List<House> houses() {
    return jdbc.sql(
            "select h.id, h.name, h.colour, h.motto,"
                + " (select count(*) from student s where s.status = 'ENROLLED' and s.house = h.name),"
                + " coalesce((select sum(p.points) from activity_point p where p.house_id = h.id"
                + "   and p.cancelled_at is null and p.academic_year = ?), 0) total"
                + " from activity_house h order by total desc, h.name")
        .param(support.year())
        .query((rs, i) ->
            new House(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getLong(5),
                rs.getLong(6)))
        .list();
  }

  private List<Point> points(UUID studentId, int limit) {
    boolean manager = support.manager();
    UUID me = support.me();
    var query =
        jdbc.sql(
            "select p.id, h.name, h.colour, st.name, p.points, p.reason, u.display_name,"
                + " p.awarded_at, p.cancelled_at is not null, p.awarded_by from activity_point p"
                + " join activity_house h on h.id = p.house_id"
                + " left join student st on st.id = p.student_id"
                + " left join app_user u on u.id = p.awarded_by"
                + (studentId == null
                    ? ""
                    : " where p.student_id = :student and p.cancelled_at is null")
                + " order by p.awarded_at desc limit "
                + limit);
    if (studentId != null) {
      query = query.param("student", studentId);
    }
    return query
        .query((rs, i) -> {
          Instant at = rs.getTimestamp(8).toInstant();
          boolean cancelled = rs.getBoolean(9);
          boolean mine = me != null && me.equals(rs.getObject(10, UUID.class));
          boolean today = at.atZone(Inputs.IST).toLocalDate().equals(Inputs.today());
          return new Point(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getInt(5),
              rs.getString(6),
              rs.getString(7),
              at,
              cancelled,
              !cancelled && (manager || (mine && today)));
        })
        .list();
  }

  public Overview saveHouse(UUID id, HouseInput in) {
    support.require("houses");
    String name = Inputs.req(in.name(), 40, "House name");
    String colour = in.colour() == null ? "#4f46e5" : in.colour().trim();
    if (!colour.matches("#[0-9a-fA-F]{6}")) {
      throw ApiException.badRequest("invalid_value", "Choose a colour.");
    }
    String motto = Inputs.opt(in.motto(), 120, "Motto");
    try {
      tx.executeWithoutResult(t -> {
        if (id == null) {
          jdbc.sql(
                  "insert into activity_house (organization_id, name, colour, motto) values (?, ?, ?, ?)")
              .params(TenantContext.requireOrganizationId(), name, colour, motto)
              .update();
        } else {
          String old = houseName(id);
          jdbc.sql("update activity_house set name = ?, colour = ?, motto = ? where id = ?")
              .params(name, colour, motto, id)
              .update();
          jdbc.sql("update student set house = ? where house = ?").params(name, old).update();
        }
        audit.record("activities.house_saved", "activity_house", name, null, null);
      });
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a house with this name.");
    }
    return overview();
  }

  public Overview deleteHouse(UUID id) {
    support.require("houses");
    String name = houseName(id);
    long used =
        jdbc.sql("select count(*) from activity_point where house_id = ?")
            .param(id)
            .query(Long.class)
            .single();
    if (used > 0) {
      throw ApiException.conflict("has_points", "This house has points, so it must be kept.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql("update student set house = null where house = ?").param(name).update();
      jdbc.sql("delete from activity_house where id = ?").param(id).update();
      audit.record("activities.house_removed", "activity_house", name, null, null);
    });
    return overview();
  }

  private String houseName(UUID id) {
    return jdbc.sql("select name from activity_house where id = ?")
        .param(id)
        .query(String.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("House"));
  }

  public Overview assign(UUID studentId, UUID houseId) {
    support.require("houses");
    sis.setHouse(studentId, houseId == null ? null : houseName(houseId));
    return overview();
  }

  /** Puts every student of a class who has no house into one, keeping the houses level. */
  public int shareOut(UUID sectionId) {
    support.require("houses");
    List<UUID> waiting =
        jdbc.sql(
                "select st.id from student st"
                    + Inputs.CURRENT_CLASS
                    + " where st.status = 'ENROLLED' and c.id = ?"
                    + " and (st.house is null or st.house not in (select name from activity_house))"
                    + " order by e.roll_no nulls last, st.name")
            .param(Inputs.need(sectionId, "Class"))
            .query(UUID.class)
            .list();
    List<House> houses = houses().stream().sorted((a, b) -> a.name().compareTo(b.name())).toList();
    Map<String, Long> sizes = new LinkedHashMap<>();
    houses.forEach(h -> sizes.put(h.name(), h.members()));
    List<String> picks = ActivityRules.share(sizes, List.copyOf(sizes.keySet()), waiting.size());
    for (int i = 0; i < waiting.size(); i++) {
      sis.setHouse(waiting.get(i), picks.get(i));
    }
    return waiting.size();
  }

  public Overview award(PointInput in) {
    support.require("house_points");
    int points = Inputs.need(in.points(), "Points");
    ActivityRules.checkPoints(points, support.manager());
    String reason = Inputs.req(in.reason(), 200, "What was it for");
    UUID house = in.houseId();
    if (in.studentId() != null) {
      support.studentName(in.studentId());
      house =
          jdbc.sql(
                  "select h.id from student s join activity_house h on h.name = s.house where s.id = ?")
              .param(in.studentId())
              .query(UUID.class)
              .optional()
              .orElseThrow(
                  () -> ApiException.conflict("no_house", "This student is not in a house yet."));
    } else if (!support.manager()) {
      throw ApiException.badRequest("missing_field", "Choose the student who earned the points.");
    }
    houseName(Inputs.need(house, "House"));
    jdbc.sql(
            "insert into activity_point (organization_id, house_id, student_id, points, reason, academic_year, awarded_by)"
                + " values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            house,
            in.studentId(),
            points,
            reason,
            support.year(),
            support.me())
        .update();
    audit.record(
        "activities.points", "activity_house", house.toString(), null, Map.of("points", points));
    return overview();
  }

  /**
   * House points that follow from a record elsewhere (M33 praise). Returns the entry, or empty when
   * the school has no houses or the student is in none.
   */
  public Optional<UUID> credit(UUID studentId, int points, String reason) {
    if (points < 1 || !support.has("house_points")) {
      return Optional.empty();
    }
    return jdbc.sql(
            "insert into activity_point (organization_id, house_id, student_id, points, reason, academic_year, awarded_by)"
                + " select ?, h.id, s.id, ?, ?, ?, ? from student s join activity_house h on h.name = s.house"
                + " where s.id = ? returning id")
        .params(
            TenantContext.requireOrganizationId(),
            Math.min(points, 10),
            reason,
            support.year(),
            support.me(),
            studentId)
        .query(UUID.class)
        .optional();
  }

  /** Takes back points given by {@link #credit} when the record behind them is cancelled. */
  public void withdraw(UUID pointId) {
    jdbc.sql(
            "update activity_point set cancelled_at = now(), cancelled_by = ? where id = ? and cancelled_at is null")
        .params(support.me(), pointId)
        .update();
  }

  public Overview cancelPoint(UUID id) {
    support.require("house_points");
    boolean allowed = points(null, 500).stream().anyMatch(p -> p.id().equals(id) && p.canCancel());
    if (!allowed) {
      throw ApiException.conflict(
          "cannot_cancel", "Only your own entries from today can be cancelled.");
    }
    jdbc.sql(
            "update activity_point set cancelled_at = now(), cancelled_by = ? where id = ? and cancelled_at is null")
        .params(support.me(), id)
        .update();
    audit.record("activities.points_cancelled", "activity_point", id.toString(), null, null);
    return overview();
  }

  // ------------------------------------------------------------------ achievements

  private static final String ACHIEVEMENT =
      "select a.id, st.id, st.name, "
          + Inputs.CLASS_LABEL
          + ", a.club_id, k.name, a.title, a.level, a.award, a.achieved_on, a.number"
          + " from activity_achievement a join student st on st.id = a.student_id"
          + " left join activity_club k on k.id = a.club_id"
          + Inputs.CURRENT_CLASS;

  private List<Achievement> achievements(String where, Object... params) {
    return jdbc.sql(ACHIEVEMENT + where + " order by a.achieved_on desc, a.number desc limit 200")
        .params(params)
        .query((rs, i) ->
            new Achievement(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, UUID.class),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9),
                rs.getDate(10).toLocalDate(),
                String.format("ACH-%05d", rs.getInt(11))))
        .list();
  }

  public List<Achievement> achievements() {
    support.require("achievements");
    return achievements("");
  }

  public List<Achievement> addAchievement(AchievementInput in) {
    support.require("achievements");
    support.studentName(Inputs.need(in.studentId(), "Student"));
    LocalDate on = in.achievedOn() == null ? Inputs.today() : in.achievedOn();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    tx.executeWithoutResult(t -> {
      // One number at a time per school.
      jdbc.sql("select pg_advisory_xact_lock(hashtext('ach' || ?))")
          .param(TenantContext.requireOrganizationId().toString())
          .query((rs, i) -> 0)
          .single();
      jdbc.sql(
              "insert into activity_achievement (organization_id, student_id, club_id, title, level, award, achieved_on, number, recorded_by)"
                  + " values (?, ?, ?, ?, ?, ?, ?, (select coalesce(max(number), 0) + 1 from activity_achievement), ?)")
          .params(
              TenantContext.requireOrganizationId(),
              in.studentId(),
              in.clubId(),
              Inputs.req(in.title(), 120, "Achievement"),
              Inputs.oneOf(in.level(), LEVELS, "level"),
              Inputs.opt(in.award(), 80, "Award"),
              on,
              support.me())
          .update();
      audit.record("activities.achievement", "student", in.studentId().toString(), null, null);
    });
    return achievements();
  }

  public List<Achievement> removeAchievement(UUID id) {
    support.require("achievements");
    int n =
        jdbc.sql(
                "delete from activity_achievement where id = :id and (:manager or recorded_by = :me)")
            .param("id", id)
            .param("manager", support.manager())
            .param("me", support.me())
            .update();
    if (n == 0) {
      throw ApiException.conflict("cannot_remove", "Only your own entries can be removed.");
    }
    audit.record(
        "activities.achievement_removed", "activity_achievement", id.toString(), null, null);
    return achievements();
  }

  public Certificate certificate(UUID id) {
    support.require("activity_certificates");
    Achievement a =
        achievements(" where a.id = ?", id).stream()
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Achievement"));
    String school =
        jdbc.sql("select name from organization where id = ?")
            .param(TenantContext.requireOrganizationId())
            .query(String.class)
            .single();
    return new Certificate(school, a);
  }

  // ------------------------------------------------------------------ for families

  public record Mine(
      String house, long points, List<Point> recent, List<Achievement> achievements) {}

  /** A student's house, own points this year and achievements. */
  Mine forStudent(UUID studentId) {
    String house =
        jdbc.sql("select house from student where id = ?")
            .param(studentId)
            .query((rs, i) -> rs.getString(1) == null ? "" : rs.getString(1))
            .single();
    long total =
        jdbc.sql(
                "select coalesce(sum(points), 0) from activity_point where student_id = ? and cancelled_at is null and academic_year = ?")
            .params(studentId, support.year())
            .query(Long.class)
            .single();
    return new Mine(
        house.isEmpty() ? null : house,
        total,
        points(studentId, 5),
        achievements(" where a.student_id = ?", studentId));
  }
}
