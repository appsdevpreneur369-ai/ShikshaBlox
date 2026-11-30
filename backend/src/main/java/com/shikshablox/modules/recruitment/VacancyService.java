package com.shikshablox.modules.recruitment;

import static com.shikshablox.modules.recruitment.RecruitmentSupport.oneOf;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.opt;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.req;

import com.shikshablox.modules.website.SiteChanged;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Vacancies and their approval, plus the recruitment settings. */
@Service
public class VacancyService {

  private static final Set<String> TYPES =
      Set.of("PERMANENT", "PROBATION", "CONTRACT", "PART_TIME", "VISITING");
  private static final Set<String> STAGES = Set.of("PRE_JOINING", "ONBOARDING");
  private static final Set<String> CHECKS =
      Set.of("POLICE", "MEDICAL", "SAFEGUARDING", "REFERENCE", "OTHER");

  public record Input(
      String title,
      String department,
      String location,
      String employmentType,
      Boolean teaching,
      Integer openings,
      String description,
      String requirements,
      LocalDate closesOn,
      Boolean onWebsite) {}

  public record Vacancy(
      UUID id,
      String reference,
      String title,
      String department,
      String location,
      String employmentType,
      boolean teaching,
      int openings,
      String description,
      String requirements,
      LocalDate closesOn,
      boolean onWebsite,
      String status,
      String reviewNote,
      String requestedBy,
      String approvedBy,
      int applications,
      int fresh,
      int joined) {}

  public record ChecklistItem(String label, String stage, Boolean required, String checkKind) {}

  public record SettingsView(
      List<String> criteria, List<ChecklistItem> checklist, String offerTemplate) {}

  public record Overview(SettingsView settings, List<String> features) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final RecruitmentSupport support;
  private final ApplicationEventPublisher events;

  VacancyService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      RecruitmentSupport support,
      ApplicationEventPublisher events) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.events = events;
  }

  // ------------------------------------------------------------------ settings

  public Overview overview() {
    support.requireModule();
    RecruitmentSupport.Settings s = support.settings();
    return new Overview(
        new SettingsView(
            s.criteria(),
            s.checklist().stream()
                .map(i -> new ChecklistItem(i.label(), i.stage(), i.required(), i.checkKind()))
                .toList(),
            s.offerTemplate()),
        java.util.stream.Stream.of(
                "vacancies",
                "careers_apply",
                "applicant_tracking",
                "interviews",
                "offers",
                "joining_checklist")
            .filter(support::has)
            .toList());
  }

  public Overview saveSettings(SettingsView in) {
    support.requireModule();
    Set<String> criteria = new LinkedHashSet<>();
    for (String c : in.criteria() == null ? List.<String>of() : in.criteria()) {
      if (c != null && !c.isBlank()) {
        criteria.add(req(c, 60, "Interview criterion"));
      }
    }
    if (criteria.isEmpty() || criteria.size() > 10) {
      throw ApiException.badRequest("invalid_value", "Give between 1 and 10 interview criteria.");
    }
    List<RecruitmentSupport.Item> items = new ArrayList<>();
    for (ChecklistItem i : in.checklist() == null ? List.<ChecklistItem>of() : in.checklist()) {
      items.add(
          new RecruitmentSupport.Item(
              req(i.label(), 120, "Checklist item"),
              oneOf(i.stage(), STAGES, "checklist stage"),
              Boolean.TRUE.equals(i.required()),
              i.checkKind() == null || i.checkKind().isBlank()
                  ? null
                  : oneOf(i.checkKind(), CHECKS, "verification")));
    }
    if (items.size() > 40) {
      throw ApiException.badRequest("too_many", "Keep the checklist to 40 items.");
    }
    String template = req(in.offerTemplate(), 8000, "Offer letter");
    List<String> unknown = HiringRules.unknownFields(template);
    if (!unknown.isEmpty()) {
      throw ApiException.badRequest(
          "unknown_field", "The offer letter uses an unknown field: " + unknown.get(0) + ".");
    }
    tx.executeWithoutResult(t -> {
      support.ensureSettings();
      jdbc.sql(
              "update recruitment_settings set criteria = ?::jsonb, checklist = ?::jsonb, offer_template = ?, updated_at = now()")
          .params(support.write(List.copyOf(criteria)), support.write(items), template)
          .update();
      audit.record("recruitment.settings_saved", "recruitment_settings", "settings", null, null);
    });
    return overview();
  }

  // ------------------------------------------------------------------ vacancies

  private static final String SELECT =
      "select v.*, r.display_name requester, a.display_name approver,"
          + " (select count(*) from job_application j where j.vacancy_id = v.id) applications,"
          + " (select count(*) from job_application j where j.vacancy_id = v.id and j.stage = 'NEW') fresh,"
          + " (select count(*) from job_application j where j.vacancy_id = v.id and j.stage = 'JOINED') joined"
          + " from vacancy v left join app_user r on r.id = v.requested_by left join app_user a on a.id = v.approved_by";

  private static Vacancy map(ResultSet rs, int i) throws SQLException {
    return new Vacancy(
        rs.getObject("id", UUID.class),
        rs.getString("reference"),
        rs.getString("title"),
        rs.getString("department"),
        rs.getString("location"),
        rs.getString("employment_type"),
        rs.getBoolean("teaching"),
        rs.getInt("openings"),
        rs.getString("description"),
        rs.getString("requirements"),
        rs.getObject("closes_on", LocalDate.class),
        rs.getBoolean("on_website"),
        rs.getString("status"),
        rs.getString("review_note"),
        rs.getString("requester"),
        rs.getString("approver"),
        rs.getInt("applications"),
        rs.getInt("fresh"),
        rs.getInt("joined"));
  }

  public List<Vacancy> list() {
    support.require("vacancies");
    return jdbc.sql(
            SELECT
                + " order by case v.status when 'PENDING' then 0 when 'OPEN' then 1 when 'DRAFT' then 2 else 3 end, v.created_at desc")
        .query(VacancyService::map)
        .list();
  }

  public Vacancy get(UUID id) {
    support.require("vacancies");
    return jdbc.sql(SELECT + " where v.id = ?")
        .param(id)
        .query(VacancyService::map)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Vacancy"));
  }

  private void changed() {
    events.publishEvent(new SiteChanged(TenantContext.requireOrganizationId()));
  }

  /** Creates or edits a vacancy. Only an approver may reword one that is already open. */
  public Vacancy save(UUID id, Input in, boolean approver) {
    support.require("vacancies");
    String title = req(in.title(), 120, "Job title");
    String description = req(in.description(), 5000, "Description");
    String type =
        in.employmentType() == null
            ? "PERMANENT"
            : oneOf(in.employmentType(), TYPES, "employment type");
    int openings = in.openings() == null ? 1 : in.openings();
    if (openings < 1 || openings > 100) {
      throw ApiException.badRequest("invalid_value", "Openings must be between 1 and 100.");
    }
    UUID saved =
        tx.execute(t -> {
          if (id == null) {
            String reference = support.nextReference("VAC-", "next_vacancy_no");
            UUID out =
                jdbc.sql(
                        "insert into vacancy (organization_id, reference, title, department, location, employment_type, teaching, openings,"
                            + " description, requirements, closes_on, on_website, requested_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                    .params(
                        TenantContext.requireOrganizationId(),
                        reference,
                        title,
                        opt(in.department(), 80, "Department"),
                        opt(in.location(), 120, "Location"),
                        type,
                        !Boolean.FALSE.equals(in.teaching()),
                        openings,
                        description,
                        opt(in.requirements(), 3000, "Requirements"),
                        in.closesOn(),
                        !Boolean.FALSE.equals(in.onWebsite()),
                        TenantContext.userId().orElse(null))
                    .query(UUID.class)
                    .single();
            audit.record("recruitment.vacancy_created", "vacancy", out.toString(), null, null);
            return out;
          }
          Vacancy now = get(id);
          if (now.status().equals("OPEN") && !approver) {
            throw ApiException.conflict(
                "vacancy_open",
                "This vacancy is published. Ask an approver to change it, or close it first.");
          }
          jdbc.sql(
                  "update vacancy set title = ?, department = ?, location = ?, employment_type = ?, teaching = ?, openings = ?, description = ?,"
                      + " requirements = ?, closes_on = ?, on_website = ?, updated_at = now() where id = ?")
              .params(
                  title,
                  opt(in.department(), 80, "Department"),
                  opt(in.location(), 120, "Location"),
                  type,
                  !Boolean.FALSE.equals(in.teaching()),
                  openings,
                  description,
                  opt(in.requirements(), 3000, "Requirements"),
                  in.closesOn(),
                  !Boolean.FALSE.equals(in.onWebsite()),
                  id)
              .update();
          audit.record("recruitment.vacancy_changed", "vacancy", id.toString(), null, null);
          changed();
          return id;
        });
    return get(saved);
  }

  /** Moves a vacancy on: submit, approve, reject (with a reason), close. */
  public Vacancy act(UUID id, String action, String note) {
    support.require("vacancies");
    String why = opt(note, 200, "Note");
    tx.executeWithoutResult(t -> {
      String from =
          jdbc.sql("select status from vacancy where id = ? for update")
              .param(id)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Vacancy"));
      String to =
          switch (action) {
            case "submit" -> expect(from, Set.of("DRAFT", "CLOSED"), "PENDING");
            case "approve" -> expect(from, Set.of("PENDING"), "OPEN");
            case "reject" -> {
              if (why == null) {
                throw ApiException.badRequest("missing_field", "Say why it is sent back.");
              }
              yield expect(from, Set.of("PENDING"), "DRAFT");
            }
            case "close" -> expect(from, Set.of("OPEN", "PENDING"), "CLOSED");
            default -> throw ApiException.notFound("Action");
          };
      jdbc.sql(
              "update vacancy set status = ?, review_note = ?, approved_by = case when ? = 'OPEN' then ? else approved_by end,"
                  + " approved_at = case when ? = 'OPEN' then now() else approved_at end, updated_at = now() where id = ?")
          .params(to, why, to, TenantContext.userId().orElse(null), to, id)
          .update();
      audit.record(
          "recruitment.vacancy_" + action,
          "vacancy",
          id.toString(),
          null,
          Map.of("from", from, "to", to));
      changed();
    });
    return get(id);
  }

  private static String expect(String from, Set<String> allowed, String to) {
    if (!allowed.contains(from)) {
      throw ApiException.conflict(
          "wrong_status", "That is not possible for a vacancy in its current state.");
    }
    return to;
  }

  public void delete(UUID id) {
    support.require("vacancies");
    Vacancy v = get(id);
    if (!Set.of("DRAFT", "CLOSED").contains(v.status()) || v.applications() > 0) {
      throw ApiException.conflict(
          "has_history", "Only a draft or closed vacancy without applications can be deleted.");
    }
    jdbc.sql("delete from vacancy where id = ?").param(id).update();
    audit.record("recruitment.vacancy_deleted", "vacancy", id.toString(), null, null);
  }
}
