package com.shikshablox.modules.growth;

import com.shikshablox.platform.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** A person's own training and appraisals, and what others have asked them to write. */
@Service
public class MyGrowthService {

  public record Ref(UUID id, String cycle, String cycleStatus, String person, String stage) {}

  public record Me(
      boolean staffRecord,
      BigDecimal targetHours,
      BigDecimal verifiedHours,
      LocalDate yearFrom,
      List<TrainingService.Training> records,
      List<TrainingService.Due> due,
      List<TrainingService.Course> courses,
      List<Ref> appraisals,
      List<Ref> reviews,
      List<Ref> peerRequests) {}

  private final JdbcClient jdbc;
  private final GrowthSupport support;
  private final TrainingService training;
  private final AppraisalService appraisals;

  MyGrowthService(
      JdbcClient jdbc,
      GrowthSupport support,
      TrainingService training,
      AppraisalService appraisals) {
    this.jdbc = jdbc;
    this.support = support;
    this.training = training;
    this.appraisals = appraisals;
  }

  private static final String REFS =
      "select a.id, c.name, c.status, s.name, a.self_submitted_at is not null, a.review_submitted_at is not null, a.acknowledged_at is not null"
          + " from appraisal a join appraisal_cycle c on c.id = a.cycle_id join staff s on s.id = a.staff_id";

  private List<Ref> refs(String where, UUID parameter) {
    return jdbc.sql(REFS + where + " order by c.starts_on desc, s.name")
        .param(parameter)
        .query((rs, i) ->
            new Ref(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                GrowthRules.stage(rs.getBoolean(5), rs.getBoolean(6), rs.getBoolean(7))))
        .list();
  }

  public Me me() {
    support.requireModule();
    UUID user = support.me();
    UUID staff = support.myStaffId();
    GrowthSupport.Settings s = support.settings();
    LocalDate from = GrowthRules.yearStart(GrowthSupport.today(), s.yearStart());
    List<Ref> mine =
        staff == null ? List.of() : refs(" where c.status <> 'DRAFT' and a.staff_id = ?", staff);
    List<Ref> reviews = refs(" where c.status = 'OPEN' and a.reviewer_id = ?", user);
    List<Ref> peers =
        refs(
            " join appraisal_peer p on p.appraisal_id = a.id and p.submitted_at is null"
                + " where c.status = 'OPEN' and a.review_submitted_at is null and p.user_id = ?",
            user);
    return new Me(
        staff != null,
        s.targetHours(),
        staff == null ? BigDecimal.ZERO : training.verifiedHours(staff, from),
        from,
        staff == null ? List.of() : training.of(staff),
        staff == null || !support.has("certification_alerts") ? List.of() : training.due(staff),
        support.has("training_catalogue")
            ? training.courses().stream().filter(TrainingService.Course::active).toList()
            : List.of(),
        mine,
        reviews,
        peers);
  }

  private UUID myStaff() {
    UUID staff = support.myStaffId();
    if (staff == null) {
      throw ApiException.conflict(
          "no_staff_record",
          "Your sign-in is not linked to a staff record. Ask the HR office to link it.");
    }
    return staff;
  }

  private TrainingService.Training own(UUID recordId) {
    TrainingService.Training r = training.one(recordId);
    if (!r.staffId().equals(support.myStaffId())) {
      throw ApiException.notFound("Training record");
    }
    return r;
  }

  public Me addTraining(TrainingService.RecordInput in) {
    training.addOwn(myStaff(), in);
    return me();
  }

  public Me removeTraining(UUID recordId) {
    support.require("cpd_records");
    TrainingService.Training r = own(recordId);
    if (r.status().equals("VERIFIED")) {
      throw ApiException.conflict(
          "verified", "A verified record can only be removed by the HR office.");
    }
    training.delete(r);
    return me();
  }

  public Me upload(UUID recordId, String filename, byte[] content) {
    support.require("cpd_records");
    if (own(recordId).status().equals("VERIFIED")) {
      throw ApiException.conflict(
          "verified", "This record is already verified. Ask the HR office to change it.");
    }
    training.attach(recordId, filename, content);
    return me();
  }

  public String certificate(UUID recordId) {
    support.require("cpd_records");
    own(recordId);
    return training.url(recordId);
  }

  // The appraisal service checks that the caller takes part in the appraisal.

  public AppraisalService.Appraisal appraisal(UUID id) {
    return appraisals.mine(id);
  }

  public AppraisalService.Appraisal review(UUID id) {
    return appraisals.toReview(id);
  }

  public AppraisalService.Appraisal saveSelf(UUID id, AppraisalService.SelfInput in) {
    return appraisals.saveSelf(id, in);
  }

  public AppraisalService.Appraisal saveReview(UUID id, AppraisalService.ReviewInput in) {
    return appraisals.saveReview(id, in);
  }

  public AppraisalService.Appraisal addGoal(UUID id, AppraisalService.GoalInput in) {
    return appraisals.addGoal(id, in);
  }

  public AppraisalService.Appraisal updateGoal(UUID goalId, AppraisalService.Progress in) {
    return appraisals.updateGoal(goalId, in);
  }

  public AppraisalService.Appraisal acknowledge(UUID id, String comment) {
    return appraisals.acknowledge(id, comment);
  }

  public Me peerComment(UUID id, AppraisalService.PeerInput in) {
    appraisals.peerComment(id, in);
    return me();
  }
}
