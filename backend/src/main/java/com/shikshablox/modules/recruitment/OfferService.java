package com.shikshablox.modules.recruitment;

import static com.shikshablox.modules.recruitment.RecruitmentSupport.oneOf;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.opt;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.req;

import com.shikshablox.modules.staffhr.StaffService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Offer letters, the joining checklist and turning an accepted candidate into a staff record. */
@Service
public class OfferService {

  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
  private static final long MAX_PAISE = 1_000_000_000L;

  public record Offer(
      UUID id,
      UUID applicationId,
      String applicant,
      String reference,
      String designation,
      LocalDate joiningDate,
      Long monthlyGross,
      LocalDate respondBy,
      String letter,
      String status,
      String preparedBy,
      String approvedBy,
      Instant approvedAt) {}

  /** A null letter writes it again from the school's template. */
  public record Input(
      String designation,
      LocalDate joiningDate,
      Long monthlyGross,
      LocalDate respondBy,
      String letter) {}

  public record JoiningItem(
      UUID id,
      String label,
      String stage,
      boolean required,
      String status,
      String note,
      String doneBy) {}

  public record Joining(List<Offer> offers, List<JoiningItem> items) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final RecruitmentSupport support;
  private final ApplicantService applicants;
  private final StaffService staff;
  private final EntitlementService entitlements;

  OfferService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      RecruitmentSupport support,
      ApplicantService applicants,
      StaffService staff,
      @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.applicants = applicants;
    this.staff = staff;
    this.entitlements = entitlements;
  }

  private static final String SELECT =
      "select o.*, j.name applicant, j.reference, c.display_name preparer, a.display_name approver from job_offer o"
          + " join job_application j on j.id = o.application_id left join app_user c on c.id = o.created_by"
          + " left join app_user a on a.id = o.approved_by";

  private static Offer map(ResultSet rs, int i) throws SQLException {
    return new Offer(
        rs.getObject("id", UUID.class),
        rs.getObject("application_id", UUID.class),
        rs.getString("applicant"),
        rs.getString("reference"),
        rs.getString("designation"),
        rs.getObject("joining_date", LocalDate.class),
        (Long) rs.getObject("monthly_gross"),
        rs.getObject("respond_by", LocalDate.class),
        rs.getString("letter"),
        rs.getString("status"),
        rs.getString("preparer"),
        rs.getString("approver"),
        rs.getTimestamp("approved_at") == null ? null : rs.getTimestamp("approved_at").toInstant());
  }

  public Offer get(UUID offerId) {
    support.require("offers");
    return jdbc.sql(SELECT + " where o.id = ?")
        .param(offerId)
        .query(OfferService::map)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Offer"));
  }

  public Joining forApplication(UUID applicationId) {
    support.require("offers");
    return new Joining(
        jdbc.sql(SELECT + " where o.application_id = ? order by o.created_at desc")
            .param(applicationId)
            .query(OfferService::map)
            .list(),
        jdbc.sql(
                "select i.*, u.display_name from joining_item i left join app_user u on u.id = i.done_by where i.application_id = ? order by i.stage desc, i.sort_order, i.label")
            .param(applicationId)
            .query((rs, i) ->
                new JoiningItem(
                    rs.getObject("id", UUID.class),
                    rs.getString("label"),
                    rs.getString("stage"),
                    rs.getBoolean("required"),
                    rs.getString("status"),
                    rs.getString("note"),
                    rs.getString("display_name")))
            .list());
  }

  private static String rupees(Long paise) {
    if (paise == null) {
      return "";
    }
    NumberFormat f = NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN"));
    return "Rs. " + f.format(BigDecimal.valueOf(paise, 2));
  }

  private record Terms(
      String designation, LocalDate joining, Long gross, LocalDate respondBy, String letter) {}

  private Terms terms(Input in, String applicant) {
    String designation = req(in.designation(), 80, "Designation");
    LocalDate joining = in.joiningDate();
    if (joining == null
        || joining.isBefore(RecruitmentSupport.today().minusDays(30))
        || joining.isAfter(RecruitmentSupport.today().plusYears(1))) {
      throw ApiException.badRequest("invalid_date", "Choose the joining date.");
    }
    Long gross = in.monthlyGross();
    if (gross != null && (gross <= 0 || gross > MAX_PAISE)) {
      throw ApiException.badRequest("invalid_amount", "Check the monthly salary.");
    }
    if (in.respondBy() != null && in.respondBy().isAfter(joining)) {
      throw ApiException.badRequest(
          "invalid_date", "The reply date should not be after the joining date.");
    }
    String letter = opt(in.letter(), 10_000, "Letter");
    if (letter == null) {
      Map<String, String> values = new HashMap<>();
      values.put("name", applicant);
      values.put("designation", designation);
      values.put("school", support.schoolName());
      values.put("joiningDate", joining.format(DATE));
      values.put("monthlyPay", rupees(gross));
      values.put("respondBy", in.respondBy() == null ? "" : in.respondBy().format(DATE));
      values.put("today", RecruitmentSupport.today().format(DATE));
      letter = HiringRules.letter(support.settings().offerTemplate(), values);
    }
    return new Terms(designation, joining, gross, in.respondBy(), letter);
  }

  public Joining create(UUID applicationId, Input in) {
    support.require("offers");
    tx.executeWithoutResult(t -> {
      if (!applicants.lockStage(applicationId).equals("SELECTED")) {
        throw ApiException.conflict("wrong_stage", "Mark the person as selected first.");
      }
      Terms terms = terms(in, applicants.get(applicationId).name());
      try {
        jdbc.sql(
                "insert into job_offer (organization_id, application_id, designation, joining_date, monthly_gross, respond_by, letter, created_by)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                applicationId,
                terms.designation(),
                terms.joining(),
                terms.gross(),
                terms.respondBy(),
                terms.letter(),
                TenantContext.userId().orElse(null))
            .update();
      } catch (DuplicateKeyException e) {
        throw ApiException.conflict("duplicate", "There is already an offer for this person.");
      }
      support.event(applicationId, "Offer prepared");
      audit.record(
          "recruitment.offer_prepared", "job_application", applicationId.toString(), null, null);
    });
    return forApplication(applicationId);
  }

  private Offer locked(UUID offerId) {
    jdbc.sql("select id from job_offer where id = ? for update")
        .param(offerId)
        .query(UUID.class)
        .list();
    return get(offerId);
  }

  public Joining edit(UUID offerId, Input in) {
    Offer o = get(offerId);
    tx.executeWithoutResult(t -> {
      if (!locked(offerId).status().equals("DRAFT")) {
        throw ApiException.conflict("not_draft", "Only a draft offer can be changed.");
      }
      Terms terms = terms(in, o.applicant());
      jdbc.sql(
              "update job_offer set designation = ?, joining_date = ?, monthly_gross = ?, respond_by = ?, letter = ? where id = ?")
          .params(
              terms.designation(),
              terms.joining(),
              terms.gross(),
              terms.respondBy(),
              terms.letter(),
              offerId)
          .update();
      audit.record("recruitment.offer_changed", "job_offer", offerId.toString(), null, null);
    });
    return forApplication(o.applicationId());
  }

  public Joining approve(UUID offerId) {
    UUID application = get(offerId).applicationId();
    tx.executeWithoutResult(t -> {
      String stage = applicants.lockStage(application);
      if (!locked(offerId).status().equals("DRAFT") || !stage.equals("SELECTED")) {
        throw ApiException.conflict("not_draft", "This offer is not waiting for approval.");
      }
      jdbc.sql(
              "update job_offer set status = 'APPROVED', approved_by = ?, approved_at = now() where id = ?")
          .params(TenantContext.userId().orElse(null), offerId)
          .update();
      applicants.setStage(application, "OFFERED");
      support.event(application, "Offer approved");
      audit.record("recruitment.offer_approved", "job_offer", offerId.toString(), null, null);
    });
    return forApplication(application);
  }

  /** Records the candidate's reply to an approved offer. */
  public Joining answer(UUID offerId, boolean accepted) {
    UUID application = get(offerId).applicationId();
    tx.executeWithoutResult(t -> {
      applicants.lockStage(application);
      if (!locked(offerId).status().equals("APPROVED")) {
        throw ApiException.conflict("not_approved", "The offer has to be approved first.");
      }
      jdbc.sql("update job_offer set status = ?, answered_at = now() where id = ?")
          .params(accepted ? "ACCEPTED" : "DECLINED", offerId)
          .update();
      applicants.setStage(application, accepted ? "ACCEPTED" : "WITHDRAWN");
      support.event(application, accepted ? "Offer accepted" : "Offer declined");
      if (accepted) {
        int order = 0;
        for (RecruitmentSupport.Item i : support.settings().checklist()) {
          insertItem(application, i.label(), i.stage(), i.required(), i.checkKind(), ++order);
        }
      }
      audit.record(
          "recruitment.offer_answered",
          "job_offer",
          offerId.toString(),
          null,
          Map.of("accepted", accepted));
    });
    return forApplication(application);
  }

  /** Takes an offer back. Once approved, only an approver may do it. */
  public Joining withdraw(UUID offerId, String reason, boolean approver) {
    String why = req(reason, 200, "Reason");
    UUID application = get(offerId).applicationId();
    tx.executeWithoutResult(t -> {
      String stage = applicants.lockStage(application);
      String status = locked(offerId).status();
      if (!Set.of("DRAFT", "APPROVED", "ACCEPTED").contains(status) || stage.equals("JOINED")) {
        throw ApiException.conflict("wrong_status", "This offer can no longer be withdrawn.");
      }
      if (!status.equals("DRAFT") && !approver) {
        throw ApiException.forbidden();
      }
      jdbc.sql("update job_offer set status = 'WITHDRAWN', answered_at = now() where id = ?")
          .param(offerId)
          .update();
      jdbc.sql("delete from joining_item where application_id = ?").param(application).update();
      applicants.setStage(application, "SELECTED");
      support.event(application, "Offer withdrawn: " + why);
      audit.record("recruitment.offer_withdrawn", "job_offer", offerId.toString(), null, null);
    });
    return forApplication(application);
  }

  // ------------------------------------------------------------------ joining

  private void insertItem(
      UUID application, String label, String stage, boolean required, String checkKind, int order) {
    jdbc.sql(
            "insert into joining_item (organization_id, application_id, label, stage, required, check_kind, sort_order) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            application,
            label,
            stage,
            required,
            checkKind,
            order)
        .update();
  }

  public Joining addItem(UUID applicationId, String label, String stage, boolean required) {
    support.require("joining_checklist");
    String what = req(label, 120, "Checklist item");
    String when = oneOf(stage, Set.of("PRE_JOINING", "ONBOARDING"), "checklist stage");
    String now = applicants.get(applicationId).stage();
    if (!(now.equals("ACCEPTED") || now.equals("JOINED") && when.equals("ONBOARDING"))) {
      throw ApiException.conflict(
          "wrong_stage", "The checklist starts when the offer is accepted.");
    }
    insertItem(applicationId, what, when, required, null, 100);
    return forApplication(applicationId);
  }

  /** Ticks off, waives or reopens a checklist item. */
  public Joining setItem(UUID itemId, String status, String note, boolean approver) {
    support.require("joining_checklist");
    String to = oneOf(status, Set.of("OPEN", "DONE", "WAIVED"), "status");
    String why = opt(note, 200, "Note");
    record Item(UUID application, String stage, boolean required, String label, String status) {}
    Item item =
        jdbc.sql(
                "select application_id, stage, required, label, status from joining_item where id = ?")
            .param(itemId)
            .query((rs, i) ->
                new Item(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getBoolean(3),
                    rs.getString(4),
                    rs.getString(5)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("Checklist item"));
    boolean guarded = item.required() && item.stage().equals("PRE_JOINING");
    if (to.equals("WAIVED") && why == null) {
      throw ApiException.badRequest("missing_field", "Say why it is waived.");
    }
    tx.executeWithoutResult(t -> {
      String stage = applicants.lockStage(item.application());
      if (stage.equals("JOINED") && item.stage().equals("PRE_JOINING")) {
        throw ApiException.conflict(
            "joined", "Joining checks cannot change after the person has joined.");
      }
      // Skipping a required check, or undoing a waiver, is the approver's decision.
      if (guarded && (to.equals("WAIVED") || item.status().equals("WAIVED")) && !approver) {
        throw ApiException.forbidden();
      }
      jdbc.sql(
              "update joining_item set status = ?, note = ?, done_by = case when ? = 'OPEN' then null else ? end,"
                  + " done_at = case when ? = 'OPEN' then null else now() end where id = ?")
          .params(to, why, to, TenantContext.userId().orElse(null), to, itemId)
          .update();
      if (!to.equals(item.status())) {
        support.event(
            item.application(),
            item.label()
                + ": "
                + to.toLowerCase(Locale.ROOT)
                + (why == null ? "" : " (" + why + ")"));
      }
      audit.record(
          "recruitment.checklist_changed",
          "joining_item",
          itemId.toString(),
          Map.of("status", item.status()),
          Map.of("status", to));
    });
    return forApplication(item.application());
  }

  /** Creates the staff record once every required joining check is done or waived. */
  public ApplicantService.Application hire(
      UUID applicationId, LocalDate joinDate, String department) {
    support.require("joining_checklist");
    tx.executeWithoutResult(t -> {
      if (!applicants.lockStage(applicationId).equals("ACCEPTED")) {
        throw ApiException.conflict("wrong_stage", "The offer has to be accepted first.");
      }
      long open =
          jdbc.sql(
                  "select count(*) from joining_item where application_id = ? and required and stage = 'PRE_JOINING' and status = 'OPEN'")
              .param(applicationId)
              .query(Long.class)
              .single();
      if (open > 0) {
        throw ApiException.conflict(
            "checks_open", open + " required joining check(s) are still open.");
      }
      Offer offer =
          forApplication(applicationId).offers().stream()
              .filter(o -> o.status().equals("ACCEPTED"))
              .findFirst()
              .orElseThrow(() -> ApiException.conflict("no_offer", "No accepted offer."));
      LocalDate joined = joinDate == null ? offer.joiningDate() : joinDate;
      if (joined.isAfter(RecruitmentSupport.today().plusDays(60))
          || joined.isBefore(RecruitmentSupport.today().minusDays(90))) {
        throw ApiException.badRequest(
            "invalid_date", "Record the person as joined within 60 days of the joining date.");
      }
      record Who(
          String name,
          String phone,
          String email,
          UUID vacancy,
          String department,
          String type,
          boolean teaching) {}
      Who who =
          jdbc.sql(
                  "select j.name, j.phone, j.email, v.id, v.department, v.employment_type, v.teaching from job_application j"
                      + " join vacancy v on v.id = j.vacancy_id where j.id = ?")
              .param(applicationId)
              .query((rs, i) ->
                  new Who(
                      rs.getString(1),
                      rs.getString(2),
                      rs.getString(3),
                      rs.getObject(4, UUID.class),
                      rs.getString(5),
                      rs.getString(6),
                      rs.getBoolean(7)))
              .single();
      StaffService.Detail person =
          staff.save(
              null,
              new StaffService.StaffInput(
                  null,
                  null,
                  who.name(),
                  offer.designation(),
                  department == null || department.isBlank() ? who.department() : department,
                  who.type(),
                  who.teaching(),
                  joined,
                  null,
                  who.phone(),
                  who.email(),
                  null,
                  null,
                  null,
                  null));
      if (entitlements.hasFeature("STAFF_HR", "verifications")) {
        record Check(String kind, String label, LocalDate on) {}
        jdbc.sql(
                "select check_kind, label, (done_at at time zone 'Asia/Kolkata')::date from joining_item"
                    + " where application_id = ? and check_kind is not null and status = 'DONE'")
            .param(applicationId)
            .query((rs, i) ->
                new Check(rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class)))
            .list()
            .forEach(
                c -> staff.addCheck(person.id(), c.kind(), "CLEARED", c.on(), null, c.label()));
      }
      jdbc.sql(
              "update job_application set stage = 'JOINED', staff_id = ?, updated_at = now() where id = ?")
          .params(person.id(), applicationId)
          .update();
      support.event(applicationId, "Joined as " + person.employeeCode());
      // A vacancy with every opening filled closes itself.
      jdbc.sql(
              "update vacancy set status = 'CLOSED', updated_at = now() where id = ? and status = 'OPEN'"
                  + " and openings <= (select count(*) from job_application where vacancy_id = vacancy.id and stage = 'JOINED')")
          .param(who.vacancy())
          .update();
      audit.record(
          "recruitment.hired",
          "job_application",
          applicationId.toString(),
          null,
          Map.of("staffId", person.id().toString()));
    });
    return applicants.get(applicationId);
  }
}
