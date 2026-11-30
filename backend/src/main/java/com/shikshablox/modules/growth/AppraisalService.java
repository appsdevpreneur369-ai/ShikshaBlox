package com.shikshablox.modules.growth;

import static com.shikshablox.modules.growth.GrowthSupport.opt;
import static com.shikshablox.modules.growth.GrowthSupport.req;

import com.fasterxml.jackson.core.type.TypeReference;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Appraisal cycles. Who sees what: the reviewer sees the self-assessment once it is sent; the staff
 * member sees the review once it is sent, and peer comments only without names and only when at
 * least two peers have written.
 */
@Service
public class AppraisalService {

  static final int MIN_PEERS_TO_SHOW = 2;

  public record Criterion(String name, Integer weight) {}

  public record CycleInput(
      String name,
      LocalDate startsOn,
      LocalDate endsOn,
      LocalDate selfDue,
      LocalDate reviewDue,
      List<Criterion> criteria,
      Boolean peerReviews) {}

  public record Cycle(
      UUID id,
      String name,
      LocalDate startsOn,
      LocalDate endsOn,
      LocalDate selfDue,
      LocalDate reviewDue,
      List<GrowthRules.Criterion> criteria,
      boolean peerReviews,
      String status,
      int people,
      int selfDone,
      int reviewed,
      int signedOff) {}

  public record Row(
      UUID id,
      UUID staffId,
      String staffName,
      String designation,
      UUID reviewerId,
      String reviewer,
      String stage,
      BigDecimal overall,
      int peers,
      int peersDone) {}

  public record Goal(
      UUID id, String title, String measure, int progress, String staffNote, String reviewerNote) {}

  public record Assessment(Map<String, Integer> scores, String summary, Instant submittedAt) {}

  public record Peer(String name, String strengths, String suggestions, Instant submittedAt) {}

  public record Observation(
      LocalDate date, String observer, Map<String, Integer> scores, String strengths) {}

  /** One appraisal, trimmed to what the person asking may see. */
  public record Appraisal(
      UUID id,
      String cycle,
      String cycleStatus,
      LocalDate selfDue,
      LocalDate reviewDue,
      List<GrowthRules.Criterion> criteria,
      boolean peerReviews,
      UUID staffId,
      String staffName,
      String reviewer,
      String stage,
      List<Goal> goals,
      Assessment self,
      Assessment review,
      String developmentPlan,
      BigDecimal overall,
      Instant acknowledgedAt,
      String staffComment,
      List<Peer> peers,
      List<Observation> observations) {}

  public record GoalInput(String title, String measure) {}

  public record Progress(Integer progress, String note) {}

  public record SelfInput(Map<String, Integer> scores, String summary, boolean submit) {}

  public record ReviewInput(
      Map<String, Integer> scores, String summary, String developmentPlan, boolean submit) {}

  public record PeerInput(String strengths, String suggestions) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final GrowthSupport support;

  AppraisalService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, GrowthSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  // ------------------------------------------------------------------ cycles

  private static final String CYCLES =
      "select c.*, c.criteria::text criteria_text, count(a.id) people, count(a.self_submitted_at) self_done,"
          + " count(a.review_submitted_at) reviewed, count(a.acknowledged_at) signed_off"
          + " from appraisal_cycle c left join appraisal a on a.cycle_id = c.id";

  private Cycle mapCycle(ResultSet rs, int i) throws SQLException {
    return new Cycle(
        rs.getObject("id", UUID.class),
        rs.getString("name"),
        rs.getObject("starts_on", LocalDate.class),
        rs.getObject("ends_on", LocalDate.class),
        rs.getObject("self_due", LocalDate.class),
        rs.getObject("review_due", LocalDate.class),
        criteria(rs.getString("criteria_text")),
        rs.getBoolean("peer_reviews"),
        rs.getString("status"),
        rs.getInt("people"),
        rs.getInt("self_done"),
        rs.getInt("reviewed"),
        rs.getInt("signed_off"));
  }

  private List<GrowthRules.Criterion> criteria(String json) {
    return support.read(json, new TypeReference<>() {});
  }

  private Map<String, Integer> scoreMap(String json) {
    return json == null
        ? Map.of()
        : support.read(json, new TypeReference<LinkedHashMap<String, Integer>>() {});
  }

  public List<Cycle> cycles() {
    support.require("appraisal_cycles");
    return jdbc.sql(CYCLES + " group by c.id order by c.starts_on desc, c.name")
        .query(this::mapCycle)
        .list();
  }

  public Cycle cycle(UUID id) {
    support.require("appraisal_cycles");
    return jdbc.sql(CYCLES + " where c.id = ? group by c.id")
        .param(id)
        .query(this::mapCycle)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Appraisal cycle"));
  }

  public Cycle saveCycle(UUID id, CycleInput in) {
    support.require("appraisal_cycles");
    String name = req(in.name(), 80, "Name");
    if (in.startsOn() == null || in.endsOn() == null || in.endsOn().isBefore(in.startsOn())) {
      throw ApiException.badRequest("invalid_date", "Choose the period being appraised.");
    }
    Map<String, GrowthRules.Criterion> criteria = new LinkedHashMap<>();
    for (Criterion c : in.criteria() == null ? List.<Criterion>of() : in.criteria()) {
      if (c.name() == null || c.name().isBlank()) {
        continue;
      }
      int weight = c.weight() == null ? 1 : c.weight();
      if (weight < 0 || weight > 100) {
        throw ApiException.badRequest("invalid_value", "A weight runs from 0 to 100.");
      }
      String label = req(c.name(), 80, "Criterion");
      criteria.put(label, new GrowthRules.Criterion(label, weight));
    }
    if (criteria.isEmpty()
        || criteria.size() > 12
        || criteria.values().stream().allMatch(c -> c.weight() == 0)) {
      throw ApiException.badRequest(
          "invalid_value", "Give 1 to 12 criteria, at least one with a weight.");
    }
    String body = support.write(List.copyOf(criteria.values()));
    boolean peers = Boolean.TRUE.equals(in.peerReviews()) && support.has("peer_reviews");
    UUID saved;
    try {
      if (id == null) {
        saved =
            jdbc.sql(
                    "insert into appraisal_cycle (organization_id, name, starts_on, ends_on, self_due, review_due, criteria, peer_reviews)"
                        + " values (?, ?, ?, ?, ?, ?, ?::jsonb, ?) returning id")
                .params(
                    TenantContext.requireOrganizationId(),
                    name,
                    in.startsOn(),
                    in.endsOn(),
                    in.selfDue(),
                    in.reviewDue(),
                    body,
                    peers)
                .query(UUID.class)
                .single();
      } else {
        Cycle now = cycle(id);
        // Once people are scoring against the criteria they cannot change underneath them.
        boolean fixed = !now.status().equals("DRAFT");
        jdbc.sql(
                "update appraisal_cycle set name = ?, starts_on = ?, ends_on = ?, self_due = ?, review_due = ?,"
                    + " criteria = case when ? then criteria else ?::jsonb end, peer_reviews = case when ? then peer_reviews else ? end where id = ?")
            .params(
                name,
                in.startsOn(),
                in.endsOn(),
                in.selfDue(),
                in.reviewDue(),
                fixed,
                body,
                fixed,
                peers,
                id)
            .update();
        saved = id;
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a cycle with that name.");
    }
    audit.record("growth.cycle_saved", "appraisal_cycle", saved.toString(), null, null);
    return cycle(saved);
  }

  public Cycle setStatus(UUID id, String status) {
    support.require("appraisal_cycles");
    String to = GrowthSupport.oneOf(status, Set.of("OPEN", "CLOSED"), "status");
    Cycle c = cycle(id);
    if (to.equals("OPEN") && c.people() == 0) {
      throw ApiException.conflict("nobody", "Add the people to be appraised first.");
    }
    if (to.equals("CLOSED") && !c.status().equals("OPEN")) {
      throw ApiException.conflict("wrong_status", "Only an open cycle can be closed.");
    }
    jdbc.sql("update appraisal_cycle set status = ? where id = ?").params(to, id).update();
    audit.record(
        "growth.cycle_status", "appraisal_cycle", id.toString(), null, Map.of("status", to));
    return cycle(id);
  }

  /**
   * Deletes a draft. A closed cycle holds people's records, so only a school administrator may
   * delete it, by typing its name.
   */
  public void deleteCycle(UUID id, String confirm, boolean administrator) {
    support.require("appraisal_cycles");
    Cycle c = cycle(id);
    if (!c.status().equals("DRAFT")) {
      if (!c.status().equals("CLOSED")) {
        throw ApiException.conflict("has_history", "Close the cycle first.");
      }
      if (!administrator) {
        throw ApiException.forbidden();
      }
      if (confirm == null || !confirm.trim().equals(c.name())) {
        throw ApiException.badRequest(
            "confirm_name", "Type the cycle's name exactly to delete its records.");
      }
    }
    jdbc.sql("delete from appraisal_cycle where id = ?").param(id).update();
    audit.record(
        "growth.cycle_deleted",
        "appraisal_cycle",
        id.toString(),
        Map.of("name", c.name(), "status", c.status(), "people", c.people()),
        null);
  }

  // ------------------------------------------------------------------ people in a cycle

  public record Colleague(UUID userId, String name) {}

  public record Employee(UUID id, String name, String designation) {}

  /** Sign-ins of this school that can review or comment. */
  public List<Colleague> reviewers() {
    support.requireModule();
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role <> 'VIEWER' and u.status = 'ACTIVE' order by u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> new Colleague(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  /** Current staff, to choose who is appraised or who attended a course. */
  public List<Employee> staff() {
    support.requireModule();
    return jdbc.sql("select id, name, designation from staff where status = 'ACTIVE' order by name")
        .query(
            (rs, i) -> new Employee(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list();
  }

  public List<Row> people(UUID cycleId) {
    support.require("appraisal_cycles");
    return jdbc.sql(
            "select a.*, s.name staff_name, s.designation, u.display_name reviewer_name,"
                + " (select count(*) from appraisal_peer p where p.appraisal_id = a.id) peers,"
                + " (select count(p.submitted_at) from appraisal_peer p where p.appraisal_id = a.id) peers_done"
                + " from appraisal a join staff s on s.id = a.staff_id left join app_user u on u.id = a.reviewer_id"
                + " where a.cycle_id = ? order by s.name")
        .param(cycleId)
        .query((rs, i) ->
            new Row(
                rs.getObject("id", UUID.class),
                rs.getObject("staff_id", UUID.class),
                rs.getString("staff_name"),
                rs.getString("designation"),
                rs.getObject("reviewer_id", UUID.class),
                rs.getString("reviewer_name"),
                GrowthRules.stage(
                    rs.getTimestamp("self_submitted_at") != null,
                    rs.getTimestamp("review_submitted_at") != null,
                    rs.getTimestamp("acknowledged_at") != null),
                rs.getBigDecimal("overall"),
                rs.getInt("peers"),
                rs.getInt("peers_done")))
        .list();
  }

  /** A user of this school who is not the person being appraised. */
  private void checkOther(UUID user, UUID staffId, String what) {
    long ok =
        jdbc.sql(
                "select count(*) from role_assignment r where r.user_id = ? and r.organization_id = ? and r.role <> 'VIEWER'"
                    + " and not exists (select 1 from staff s where s.id = ? and s.user_id = r.user_id)")
            .params(user, TenantContext.requireOrganizationId(), staffId)
            .query(Long.class)
            .single();
    if (ok == 0) {
      throw ApiException.badRequest(
          "invalid_reviewer", "Choose a " + what + " from your staff, other than the person.");
    }
  }

  public List<Row> add(UUID cycleId, List<UUID> staffIds, UUID reviewerId) {
    support.require("appraisal_cycles");
    if (cycle(cycleId).status().equals("CLOSED")) {
      throw ApiException.conflict("closed", "This cycle is closed.");
    }
    Set<UUID> chosen = new LinkedHashSet<>(staffIds == null ? List.of() : staffIds);
    if (chosen.isEmpty() || chosen.size() > 500) {
      throw ApiException.badRequest("missing_field", "Choose the people to appraise.");
    }
    tx.executeWithoutResult(t -> {
      for (UUID staff : chosen) {
        if (jdbc.sql("select count(*) from staff where id = ? and status = 'ACTIVE'")
                .param(staff)
                .query(Long.class)
                .single()
            == 0) {
          throw ApiException.notFound("Staff member");
        }
        // Nobody is their own reviewer, and nobody picks the reviewer of their own appraisal.
        boolean own =
            reviewerId != null
                && jdbc.sql("select count(*) from staff where id = ? and user_id in (?, ?)")
                        .params(staff, reviewerId, support.me())
                        .query(Long.class)
                        .single()
                    > 0;
        // Adding everyone with one reviewer leaves the reviewer's own record without one.
        if (reviewerId != null && !own) {
          checkOther(reviewerId, staff, "reviewer");
        }
        jdbc.sql(
                "insert into appraisal (organization_id, cycle_id, staff_id, reviewer_id) values (?, ?, ?, ?) on conflict (cycle_id, staff_id) do nothing")
            .params(TenantContext.requireOrganizationId(), cycleId, staff, own ? null : reviewerId)
            .update();
      }
      audit.record(
          "growth.people_added",
          "appraisal_cycle",
          cycleId.toString(),
          null,
          Map.of("count", chosen.size()));
    });
    return people(cycleId);
  }

  private record Head(
      UUID id,
      UUID cycle,
      UUID staff,
      UUID staffUser,
      UUID reviewer,
      String cycleStatus,
      boolean self,
      boolean review,
      boolean acknowledged) {}

  private Head head(UUID id) {
    return jdbc.sql(
            "select a.id, a.cycle_id, a.staff_id, s.user_id, a.reviewer_id, c.status, a.self_submitted_at is not null,"
                + " a.review_submitted_at is not null, a.acknowledged_at is not null from appraisal a"
                + " join appraisal_cycle c on c.id = a.cycle_id join staff s on s.id = a.staff_id where a.id = ? for update of a")
        .param(id)
        .query((rs, i) ->
            new Head(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class),
                rs.getObject(5, UUID.class),
                rs.getString(6),
                rs.getBoolean(7),
                rs.getBoolean(8),
                rs.getBoolean(9)))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Appraisal"));
  }

  /** People never choose their own reviewer or peers, whatever their role. */
  private void notMine(Head h) {
    if (h.staffUser() != null && h.staffUser().equals(support.me())) {
      throw ApiException.conflict(
          "own_appraisal", "Someone else has to manage your own appraisal.");
    }
  }

  public List<Row> setReviewer(UUID id, UUID reviewerId) {
    support.require("appraisal_cycles");
    UUID cycle =
        tx.execute(t -> {
          Head h = head(id);
          notMine(h);
          if (h.review()) {
            throw ApiException.conflict("reviewed", "The review has already been sent.");
          }
          if (reviewerId != null) {
            checkOther(reviewerId, h.staff(), "reviewer");
            jdbc.sql(
                    "delete from appraisal_peer where appraisal_id = ? and user_id = ? and submitted_at is null")
                .params(id, reviewerId)
                .update();
          }
          jdbc.sql(
                  "update appraisal set reviewer_id = ?, review_scores = null, review_summary = null, development_plan = null where id = ?")
              .params(reviewerId, id)
              .update();
          audit.record("growth.reviewer_set", "appraisal", id.toString(), null, null);
          return h.cycle();
        });
    return people(cycle);
  }

  public List<Row> setPeers(UUID id, List<UUID> users) {
    support.require("peer_reviews");
    Set<UUID> chosen = new LinkedHashSet<>(users == null ? List.of() : users);
    if (chosen.size() > 6) {
      throw ApiException.badRequest("too_many", "Choose up to 6 peers.");
    }
    UUID cycle =
        tx.execute(t -> {
          Head h = head(id);
          notMine(h);
          if (!cycle(h.cycle()).peerReviews()) {
            throw ApiException.conflict("no_peers", "This cycle does not collect peer comments.");
          }
          for (UUID u : chosen) {
            if (u.equals(h.reviewer())) {
              throw ApiException.badRequest(
                  "invalid_reviewer", "The reviewer cannot also be a peer.");
            }
            checkOther(u, h.staff(), "peer");
          }
          // Comments already sent are kept.
          jdbc.sql("delete from appraisal_peer where appraisal_id = ? and submitted_at is null")
              .param(id)
              .update();
          for (UUID u : chosen) {
            jdbc.sql(
                    "insert into appraisal_peer (organization_id, appraisal_id, user_id) values (?, ?, ?) on conflict do nothing")
                .params(TenantContext.requireOrganizationId(), id, u)
                .update();
          }
          audit.record("growth.peers_set", "appraisal", id.toString(), null, null);
          return h.cycle();
        });
    return people(cycle);
  }

  public List<Row> remove(UUID id) {
    support.require("appraisal_cycles");
    UUID cycle =
        tx.execute(t -> {
          Head h = head(id);
          notMine(h);
          if (h.self() || h.review()) {
            throw ApiException.conflict(
                "has_history", "This appraisal has been started and stays on record.");
          }
          jdbc.sql("delete from appraisal where id = ?").param(id).update();
          audit.record("growth.person_removed", "appraisal", id.toString(), null, null);
          return h.cycle();
        });
    return people(cycle);
  }

  // ------------------------------------------------------------------ reading one appraisal

  enum Viewer {
    OFFICE,
    STAFF,
    REVIEWER
  }

  /** The whole appraisal for the HR office, which audits the access. */
  public Appraisal forOffice(UUID id) {
    support.require("appraisal_cycles");
    Head h = head(id);
    if (h.staffUser() != null && h.staffUser().equals(support.me())) {
      // HR people see their own appraisal only as the person being appraised.
      return view(id, Viewer.STAFF);
    }
    audit.record("growth.appraisal_viewed", "appraisal", id.toString(), null, null);
    return view(id, Viewer.OFFICE);
  }

  Appraisal view(UUID id, Viewer who) {
    List<Goal> goals =
        jdbc.sql("select * from appraisal_goal where appraisal_id = ? order by created_at")
            .param(id)
            .query((rs, i) ->
                new Goal(
                    rs.getObject("id", UUID.class),
                    rs.getString("title"),
                    rs.getString("measure"),
                    rs.getInt("progress"),
                    rs.getString("staff_note"),
                    rs.getString("reviewer_note")))
            .list();
    return jdbc.sql(
            "select a.*, a.self_scores::text self_text, a.review_scores::text review_text, c.name cycle_name, c.status cycle_status, c.self_due, c.review_due,"
                + " c.criteria::text criteria_text, c.peer_reviews, c.starts_on, c.ends_on, s.name staff_name, s.user_id staff_user, u.display_name reviewer_name"
                + " from appraisal a join appraisal_cycle c on c.id = a.cycle_id join staff s on s.id = a.staff_id"
                + " left join app_user u on u.id = a.reviewer_id where a.id = ?")
        .param(id)
        .query((rs, i) -> {
          Instant selfAt = instant(rs, "self_submitted_at");
          Instant reviewAt = instant(rs, "review_submitted_at");
          Instant ack = instant(rs, "acknowledged_at");
          // A draft is visible only to the person writing it.
          Assessment self =
              who == Viewer.STAFF || selfAt != null
                  ? new Assessment(
                      scoreMap(rs.getString("self_text")), rs.getString("self_summary"), selfAt)
                  : null;
          boolean showReview = who == Viewer.REVIEWER || reviewAt != null;
          Assessment review =
              showReview
                  ? new Assessment(
                      scoreMap(rs.getString("review_text")),
                      rs.getString("review_summary"),
                      reviewAt)
                  : null;
          List<Goal> shown =
              showReview
                  ? goals
                  : goals.stream()
                      .map(g ->
                          new Goal(
                              g.id(), g.title(), g.measure(), g.progress(), g.staffNote(), null))
                      .toList();
          return new Appraisal(
              id,
              rs.getString("cycle_name"),
              rs.getString("cycle_status"),
              rs.getObject("self_due", LocalDate.class),
              rs.getObject("review_due", LocalDate.class),
              criteria(rs.getString("criteria_text")),
              rs.getBoolean("peer_reviews"),
              rs.getObject("staff_id", UUID.class),
              rs.getString("staff_name"),
              rs.getString("reviewer_name"),
              GrowthRules.stage(selfAt != null, reviewAt != null, ack != null),
              shown,
              self,
              review,
              showReview ? rs.getString("development_plan") : null,
              showReview ? rs.getBigDecimal("overall") : null,
              ack,
              rs.getString("staff_comment"),
              peers(id, who, reviewAt != null),
              observations(
                  rs.getObject("staff_user", UUID.class),
                  rs.getObject("starts_on", LocalDate.class),
                  rs.getObject("ends_on", LocalDate.class)));
        })
        .single();
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getTimestamp(column) == null ? null : rs.getTimestamp(column).toInstant();
  }

  private List<Peer> peers(UUID id, Viewer who, boolean reviewSent) {
    List<Peer> sent =
        jdbc.sql(
                "select u.display_name, p.strengths, p.suggestions, p.submitted_at from appraisal_peer p join app_user u on u.id = p.user_id"
                    // An order that does not follow who was asked first.
                    + " where p.appraisal_id = ? and p.submitted_at is not null order by md5(p.user_id::text || p.appraisal_id::text)")
            .param(id)
            .query((rs, i) ->
                new Peer(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getTimestamp(4).toInstant()))
            .list();
    if (who != Viewer.STAFF) {
      return sent;
    }
    if (!reviewSent || sent.size() < MIN_PEERS_TO_SHOW) {
      return List.of();
    }
    return sent.stream().map(p -> new Peer(null, p.strengths(), p.suggestions(), null)).toList();
  }

  /** Classroom observations from the curriculum module within the period, if the school has it. */
  private List<Observation> observations(UUID teacher, LocalDate from, LocalDate to) {
    if (teacher == null || !support.hasModule("CURRICULUM")) {
      return List.of();
    }
    return jdbc.sql(
            "select o.observed_on, u.display_name, o.scores::text, o.strengths from classroom_observation o"
                + " left join app_user u on u.id = o.observer_id where o.teacher_id = ? and o.observed_on between ? and ? order by o.observed_on")
        .params(teacher, from, to)
        .query((rs, i) ->
            new Observation(
                rs.getObject(1, LocalDate.class),
                rs.getString(2),
                scoreMap(rs.getString(3)),
                rs.getString(4)))
        .list();
  }

  // ------------------------------------------------------------------ the people taking part

  private static void requireOpen(Head h) {
    if (!h.cycleStatus().equals("OPEN")) {
      throw ApiException.conflict("not_open", "This appraisal cycle is not open.");
    }
  }

  private Head mineAsStaff(UUID id) {
    Head h = head(id);
    if (h.staffUser() == null || !h.staffUser().equals(support.me())) {
      throw ApiException.notFound("Appraisal");
    }
    return h;
  }

  private Head mineAsReviewer(UUID id) {
    Head h = head(id);
    if (h.reviewer() == null || !h.reviewer().equals(support.me())) {
      throw ApiException.notFound("Appraisal");
    }
    return h;
  }

  private Map<String, Integer> scores(UUID cycleId, Map<String, Integer> given) {
    Map<String, Integer> out = new LinkedHashMap<>();
    for (GrowthRules.Criterion c : cycle(cycleId).criteria()) {
      Integer s = given == null ? null : given.get(c.name());
      if (s != null) {
        if (s < 1 || s > 5) {
          throw ApiException.badRequest("invalid_value", "Scores run from 1 to 5.");
        }
        out.put(c.name(), s);
      }
    }
    return out;
  }

  Appraisal mine(UUID id) {
    support.require("appraisal_cycles");
    mineAsStaff(id);
    return view(id, Viewer.STAFF);
  }

  Appraisal toReview(UUID id) {
    support.require("appraisal_cycles");
    Head h = mineAsReviewer(id);
    if (h.cycleStatus().equals("DRAFT")) {
      throw ApiException.notFound("Appraisal");
    }
    return view(id, Viewer.REVIEWER);
  }

  Appraisal saveSelf(UUID id, SelfInput in) {
    support.require("appraisal_cycles");
    tx.executeWithoutResult(t -> {
      Head h = mineAsStaff(id);
      requireOpen(h);
      if (h.self() || h.review()) {
        throw ApiException.conflict("sent", "Your self-assessment has already been sent.");
      }
      Map<String, Integer> s = scores(h.cycle(), in.scores());
      String summary = opt(in.summary(), 4000, "Summary");
      if (in.submit() && (s.size() < cycle(h.cycle()).criteria().size() || summary == null)) {
        throw ApiException.badRequest(
            "incomplete", "Score every point and write a summary before sending.");
      }
      jdbc.sql(
              "update appraisal set self_scores = ?::jsonb, self_summary = ?, self_submitted_at = case when ? then now() end where id = ?")
          .params(support.write(s), summary, in.submit(), id)
          .update();
      if (in.submit()) {
        audit.record("growth.self_sent", "appraisal", id.toString(), null, null);
      }
    });
    return view(id, Viewer.STAFF);
  }

  Appraisal addGoal(UUID id, GoalInput in) {
    support.require("staff_goals");
    String title = req(in.title(), 200, "Goal");
    String measure = opt(in.measure(), 300, "How it will be measured");
    boolean staff =
        tx.execute(t -> {
          Head h = head(id);
          UUID me = support.me();
          boolean self = me.equals(h.staffUser());
          if (!self && !me.equals(h.reviewer())) {
            throw ApiException.notFound("Appraisal");
          }
          requireOpen(h);
          if (h.review()) {
            throw ApiException.conflict("reviewed", "The review has already been sent.");
          }
          if (jdbc.sql("select count(*) from appraisal_goal where appraisal_id = ?")
                  .param(id)
                  .query(Long.class)
                  .single()
              >= 10) {
            throw ApiException.badRequest("too_many", "Keep to 10 goals or fewer.");
          }
          jdbc.sql(
                  "insert into appraisal_goal (organization_id, appraisal_id, title, measure) values (?, ?, ?, ?)")
              .params(TenantContext.requireOrganizationId(), id, title, measure)
              .update();
          return self;
        });
    return view(id, staff ? Viewer.STAFF : Viewer.REVIEWER);
  }

  private UUID appraisalOfGoal(UUID goalId) {
    return jdbc.sql("select appraisal_id from appraisal_goal where id = ?")
        .param(goalId)
        .query(UUID.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Goal"));
  }

  /** Progress and notes: the staff member writes their side, the reviewer theirs. */
  Appraisal updateGoal(UUID goalId, Progress in) {
    support.require("staff_goals");
    UUID id = appraisalOfGoal(goalId);
    String note = opt(in.note(), 1000, "Note");
    boolean staff =
        tx.execute(t -> {
          Head h = head(id);
          UUID me = support.me();
          requireOpen(h);
          if (me.equals(h.staffUser())) {
            int p = in.progress() == null ? 0 : in.progress();
            if (p < 0 || p > 100) {
              throw ApiException.badRequest("invalid_value", "Progress runs from 0 to 100.");
            }
            if (h.acknowledged()) {
              throw ApiException.conflict("signed_off", "This appraisal is signed off.");
            }
            jdbc.sql("update appraisal_goal set progress = ?, staff_note = ? where id = ?")
                .params(p, note, goalId)
                .update();
            return true;
          }
          if (!me.equals(h.reviewer())) {
            throw ApiException.notFound("Appraisal");
          }
          if (h.review()) {
            throw ApiException.conflict("reviewed", "The review has already been sent.");
          }
          jdbc.sql("update appraisal_goal set reviewer_note = ? where id = ?")
              .params(note, goalId)
              .update();
          return false;
        });
    return view(id, staff ? Viewer.STAFF : Viewer.REVIEWER);
  }

  Appraisal saveReview(UUID id, ReviewInput in) {
    support.require("appraisal_cycles");
    tx.executeWithoutResult(t -> {
      Head h = mineAsReviewer(id);
      requireOpen(h);
      if (h.review()) {
        throw ApiException.conflict("reviewed", "The review has already been sent.");
      }
      Map<String, Integer> s = scores(h.cycle(), in.scores());
      String summary = opt(in.summary(), 4000, "Summary");
      String plan = opt(in.developmentPlan(), 4000, "Development plan");
      BigDecimal overall = GrowthRules.overall(cycle(h.cycle()).criteria(), s);
      if (in.submit()) {
        if (!h.self()) {
          throw ApiException.conflict(
              "no_self", "Wait for the self-assessment before sending the review.");
        }
        if (overall == null || summary == null) {
          throw ApiException.badRequest(
              "incomplete", "Score every weighted point and write a summary before sending.");
        }
      }
      jdbc.sql(
              "update appraisal set review_scores = ?::jsonb, review_summary = ?, development_plan = ?, overall = case when ? then ?::numeric end,"
                  + " review_submitted_at = case when ? then now() end where id = ?")
          .params(support.write(s), summary, plan, in.submit(), overall, in.submit(), id)
          .update();
      if (in.submit()) {
        audit.record("growth.review_sent", "appraisal", id.toString(), null, null);
      }
    });
    return view(id, Viewer.REVIEWER);
  }

  /** The staff member records that they have read the review, with a comment if they wish. */
  Appraisal acknowledge(UUID id, String comment) {
    support.require("appraisal_cycles");
    String text = opt(comment, 2000, "Comment");
    tx.executeWithoutResult(t -> {
      Head h = mineAsStaff(id);
      if (!h.review()) {
        throw ApiException.conflict("not_reviewed", "There is no review to sign off yet.");
      }
      if (h.acknowledged()) {
        throw ApiException.conflict("signed_off", "You have already signed this off.");
      }
      jdbc.sql("update appraisal set acknowledged_at = now(), staff_comment = ? where id = ?")
          .params(text, id)
          .update();
      audit.record("growth.signed_off", "appraisal", id.toString(), null, null);
    });
    return view(id, Viewer.STAFF);
  }

  void peerComment(UUID id, PeerInput in) {
    support.require("peer_reviews");
    String strengths = opt(in.strengths(), 2000, "Strengths");
    String suggestions = opt(in.suggestions(), 2000, "Suggestions");
    if (strengths == null && suggestions == null) {
      throw ApiException.badRequest("missing_field", "Write a comment before sending.");
    }
    tx.executeWithoutResult(t -> {
      Head h = head(id);
      requireOpen(h);
      if (h.review()) {
        throw ApiException.conflict("reviewed", "The review has already been sent.");
      }
      int n =
          jdbc.sql(
                  "update appraisal_peer set strengths = ?, suggestions = ?, submitted_at = now() where appraisal_id = ? and user_id = ? and submitted_at is null")
              .params(strengths, suggestions, id, support.me())
              .update();
      if (n == 0) {
        throw ApiException.notFound("Peer request");
      }
      audit.record("growth.peer_sent", "appraisal", id.toString(), null, null);
    });
  }

  List<UUID> ids(String sql, UUID parameter) {
    List<UUID> out = new ArrayList<>();
    jdbc.sql(sql).param(parameter).query((rs, i) -> out.add(rs.getObject(1, UUID.class))).list();
    return out;
  }
}
