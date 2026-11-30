package com.shikshablox.modules.recruitment;

import static com.shikshablox.modules.recruitment.RecruitmentSupport.oneOf;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.opt;

import com.fasterxml.jackson.core.type.TypeReference;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Interviews and panel scorecards. A panellist sees only their own scores here. */
@Service
public class InterviewService {

  private static final Set<String> KINDS = Set.of("IN_PERSON", "ONLINE", "PHONE", "DEMO_CLASS");
  private static final Set<String> VERDICTS = Set.of("STRONG_YES", "YES", "NO", "STRONG_NO");

  public record Person(UUID userId, String name) {}

  public record Card(
      UUID userId,
      String name,
      Map<String, Integer> scores,
      String recommendation,
      String comments,
      Instant submittedAt) {}

  public record Interview(
      UUID id,
      UUID applicationId,
      String applicant,
      String vacancy,
      Instant startsAt,
      String kind,
      String place,
      boolean cancelled,
      List<Card> panel,
      Map<String, Double> averages) {}

  public record Input(Instant startsAt, String kind, String place, List<UUID> panel) {}

  public record ScoreInput(Map<String, Integer> scores, String recommendation, String comments) {}

  /** What a panellist needs: the candidate, the criteria and their own scorecard. */
  public record Mine(
      UUID id,
      String applicant,
      String vacancy,
      String qualification,
      Instant startsAt,
      String kind,
      String place,
      List<ApplicantService.File> files,
      List<String> criteria,
      Card card) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final MediaService media;
  private final RecruitmentSupport support;
  private final ApplicantService applicants;

  InterviewService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      MediaService media,
      RecruitmentSupport support,
      ApplicantService applicants) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.media = media;
    this.support = support;
    this.applicants = applicants;
  }

  /** Staff of this school who can sit on a panel. */
  public List<Person> interviewers() {
    support.require("interviews");
    return jdbc.sql(
            "select distinct u.id, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                + " where r.organization_id = ? and r.role <> 'VIEWER' and u.status = 'ACTIVE' order by u.display_name")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)))
        .list();
  }

  private List<Card> panel(UUID interviewId) {
    return jdbc.sql(
            "select p.user_id, u.display_name, p.scores::text, p.recommendation, p.comments, p.submitted_at from interview_panelist p"
                + " join app_user u on u.id = p.user_id where p.interview_id = ? order by u.display_name")
        .param(interviewId)
        .query((rs, i) -> {
          String scores = rs.getString(3);
          return new Card(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              scores == null
                  ? Map.of()
                  : support.read(scores, new TypeReference<LinkedHashMap<String, Integer>>() {}),
              rs.getString(4),
              rs.getString(5),
              rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant());
        })
        .list();
  }

  /** Interviews of one application, or every one from the last 30 days onwards. */
  public List<Interview> list(UUID applicationId) {
    support.require("interviews");
    String sql =
        "select i.*, j.name applicant, v.title vacancy from interview i join job_application j on j.id = i.application_id"
            + " join vacancy v on v.id = j.vacancy_id where ";
    var query =
        applicationId != null
            ? jdbc.sql(sql + "i.application_id = ? order by i.starts_at").param(applicationId)
            : jdbc.sql(
                sql
                    + "not i.cancelled and i.starts_at > now() - interval '30 days' order by i.starts_at");
    record Head(
        UUID id,
        UUID application,
        String applicant,
        String vacancy,
        Instant at,
        String kind,
        String place,
        boolean cancelled) {}
    return query
        .query((rs, i) ->
            new Head(
                rs.getObject("id", UUID.class),
                rs.getObject("application_id", UUID.class),
                rs.getString("applicant"),
                rs.getString("vacancy"),
                rs.getTimestamp("starts_at").toInstant(),
                rs.getString("kind"),
                rs.getString("place"),
                rs.getBoolean("cancelled")))
        .list()
        .stream()
        .map(h -> {
          List<Card> cards = panel(h.id());
          return new Interview(
              h.id(),
              h.application(),
              h.applicant(),
              h.vacancy(),
              h.at(),
              h.kind(),
              h.place(),
              h.cancelled(),
              cards,
              HiringRules.averages(
                  cards.stream().filter(c -> c.submittedAt() != null).map(Card::scores).toList()));
        })
        .toList();
  }

  public List<Interview> schedule(UUID applicationId, Input in) {
    support.require("interviews");
    if (in.startsAt() == null
        || in.startsAt().isBefore(Instant.now().minus(Duration.ofDays(30)))
        || in.startsAt().isAfter(Instant.now().plus(Duration.ofDays(365)))) {
      throw ApiException.badRequest("invalid_date", "Choose the date and time of the interview.");
    }
    String kind = oneOf(in.kind(), KINDS, "kind of interview");
    String place = opt(in.place(), 200, "Place or link");
    Set<UUID> panel = new LinkedHashSet<>(in.panel() == null ? List.of() : in.panel());
    if (panel.isEmpty() || panel.size() > 8) {
      throw ApiException.badRequest("invalid_value", "Choose between 1 and 8 interviewers.");
    }
    Set<UUID> allowed = new LinkedHashSet<>();
    interviewers().forEach(p -> allowed.add(p.userId()));
    if (!allowed.containsAll(panel)) {
      throw ApiException.badRequest("invalid_value", "Choose interviewers from your staff.");
    }
    tx.executeWithoutResult(t -> {
      String stage = applicants.lockStage(applicationId);
      if (!Set.of("NEW", "SHORTLISTED", "INTERVIEW", "SELECTED").contains(stage)) {
        throw ApiException.conflict("wrong_stage", "Interviews cannot be added at this stage.");
      }
      UUID id =
          jdbc.sql(
                  "insert into interview (organization_id, application_id, starts_at, kind, place) values (?, ?, ?, ?, ?) returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  applicationId,
                  OffsetDateTime.ofInstant(in.startsAt(), ZoneOffset.UTC),
                  kind,
                  place)
              .query(UUID.class)
              .single();
      for (UUID user : panel) {
        jdbc.sql(
                "insert into interview_panelist (organization_id, interview_id, user_id) values (?, ?, ?)")
            .params(TenantContext.requireOrganizationId(), id, user)
            .update();
      }
      if (stage.equals("NEW") || stage.equals("SHORTLISTED")) {
        applicants.setStage(applicationId, "INTERVIEW");
      }
      support.event(applicationId, "Interview scheduled");
      audit.record("recruitment.interview_scheduled", "interview", id.toString(), null, null);
    });
    return list(applicationId);
  }

  public List<Interview> cancel(UUID interviewId) {
    support.require("interviews");
    UUID application =
        jdbc.sql(
                "update interview set cancelled = true where id = ? and not cancelled returning application_id")
            .param(interviewId)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Interview"));
    support.event(application, "Interview cancelled");
    audit.record(
        "recruitment.interview_cancelled", "interview", interviewId.toString(), null, null);
    return list(application);
  }

  // ------------------------------------------------------------------ the panellist

  private UUID me() {
    return TenantContext.userId().orElseThrow(ApiException::forbidden);
  }

  /** The signed-in person's current panel duties; empty when the school does not recruit here. */
  public List<Mine> mine() {
    if (!support.has("interviews")) {
      return List.of();
    }
    UUID user = me();
    List<String> criteria = support.settings().criteria();
    record Head(
        UUID id,
        UUID application,
        String applicant,
        String vacancy,
        String qualification,
        Instant at,
        String kind,
        String place) {}
    return jdbc
        .sql(
            "select i.id, i.application_id, j.name, v.title, j.qualification, i.starts_at, i.kind, i.place from interview i"
                + " join interview_panelist p on p.interview_id = i.id and p.user_id = ?"
                + " join job_application j on j.id = i.application_id join vacancy v on v.id = j.vacancy_id"
                + " where not i.cancelled and j.stage not in ('JOINED', 'REJECTED', 'WITHDRAWN')"
                + " and i.starts_at > now() - interval '30 days' order by i.starts_at")
        .param(user)
        .query((rs, i) ->
            new Head(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getTimestamp(6).toInstant(),
                rs.getString(7),
                rs.getString(8)))
        .list()
        .stream()
        .map(h -> {
          List<ApplicantService.File> files = new ArrayList<>();
          jdbc.sql(
                  "select id, label, original_filename, size_bytes from job_application_file where application_id = ? order by created_at")
              .param(h.application())
              .query((rs, i) ->
                  files.add(
                      new ApplicantService.File(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getLong(4))))
              .list();
          Card card =
              panel(h.id()).stream().filter(c -> c.userId().equals(user)).findFirst().orElse(null);
          return new Mine(
              h.id(),
              h.applicant(),
              h.vacancy(),
              h.qualification(),
              h.at(),
              h.kind(),
              h.place(),
              files,
              criteria,
              card);
        })
        .toList();
  }

  public List<Mine> score(UUID interviewId, ScoreInput in) {
    support.require("interviews");
    UUID user = me();
    if (mine().stream().noneMatch(m -> m.id().equals(interviewId))) {
      throw ApiException.notFound("Interview");
    }
    List<String> criteria = support.settings().criteria();
    Map<String, Integer> scores = new LinkedHashMap<>();
    if (in.scores() != null) {
      for (String c : criteria) {
        Integer s = in.scores().get(c);
        if (s != null) {
          if (s < 1 || s > 5) {
            throw ApiException.badRequest("invalid_value", "Scores run from 1 to 5.");
          }
          scores.put(c, s);
        }
      }
    }
    if (scores.isEmpty()) {
      throw ApiException.badRequest("missing_field", "Score at least one point.");
    }
    String verdict = oneOf(in.recommendation(), VERDICTS, "recommendation");
    jdbc.sql(
            "update interview_panelist set scores = ?::jsonb, recommendation = ?, comments = ?, submitted_at = now()"
                + " where interview_id = ? and user_id = ?")
        .params(
            support.write(scores), verdict, opt(in.comments(), 2000, "Comments"), interviewId, user)
        .update();
    audit.record(
        "recruitment.scorecard_submitted", "interview", interviewId.toString(), null, null);
    return mine();
  }

  /** A candidate's file, only for someone on one of their current panels. */
  public String myFileUrl(UUID fileId) {
    support.require("interviews");
    boolean mine =
        mine().stream().flatMap(m -> m.files().stream()).anyMatch(f -> f.id().equals(fileId));
    if (!mine) {
      throw ApiException.notFound("File");
    }
    return applicants.fileUrl(fileId);
  }
}
