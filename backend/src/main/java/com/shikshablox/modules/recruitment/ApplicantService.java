package com.shikshablox.modules.recruitment;

import static com.shikshablox.modules.recruitment.RecruitmentSupport.oneOf;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.opt;
import static com.shikshablox.modules.recruitment.RecruitmentSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.notification.NotificationService;
import com.shikshablox.platform.shared.RateLimiter;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.TenantContext;
import com.shikshablox.platform.tenancy.TenantResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** The careers page, applications with their files, and the hiring pipeline. */
@Service
public class ApplicantService {

  private static final Logger log = LoggerFactory.getLogger(ApplicantService.class);
  static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
  private static final Set<String> SOURCES =
      Set.of("WEBSITE", "WALK_IN", "REFERRAL", "AGENCY", "OTHER");

  /** A vacancy as the public sees it. */
  public record PublicVacancy(
      UUID id,
      String reference,
      String title,
      String department,
      String location,
      String employmentType,
      int openings,
      String description,
      String requirements,
      LocalDate closesOn) {}

  public record Careers(String school, long maxFileBytes, List<PublicVacancy> vacancies) {}

  public record Details(
      String name,
      String phone,
      String email,
      String qualification,
      BigDecimal experienceYears,
      String currentEmployer,
      String message,
      String source,
      Boolean consent) {}

  public record IncomingFile(String label, String filename, byte[] content) {}

  public record Submitted(String reference) {}

  public record Row(
      UUID id,
      UUID vacancyId,
      String vacancy,
      String reference,
      String name,
      String phone,
      String qualification,
      BigDecimal experienceYears,
      String source,
      String stage,
      boolean repeat,
      Instant createdAt) {}

  public record File(UUID id, String label, String filename, long sizeBytes) {}

  public record Event(String text, String by, Instant at) {}

  public record Application(
      UUID id,
      UUID vacancyId,
      String vacancy,
      String reference,
      String name,
      String phone,
      String email,
      String qualification,
      BigDecimal experienceYears,
      String currentEmployer,
      String message,
      String source,
      String stage,
      UUID staffId,
      Instant createdAt,
      List<File> files,
      List<Event> events) {}

  /** Sent after commit to alert the school and acknowledge the applicant. */
  record Received(UUID organizationId, UUID applicationId) {}

  private final TenantResolver resolver;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final RateLimiter limiter;
  private final AuditService audit;
  private final MediaService media;
  private final NotificationService notifications;
  private final ApplicationEventPublisher events;
  private final RecruitmentSupport support;
  private final String adminBaseUrl;

  ApplicantService(
      TenantResolver resolver,
      JdbcClient jdbc,
      TransactionTemplate tx,
      RateLimiter limiter,
      AuditService audit,
      MediaService media,
      NotificationService notifications,
      ApplicationEventPublisher events,
      RecruitmentSupport support,
      @Value("${shikshablox.admin-base-url:http://admin.shikshablox.localhost}")
          String adminBaseUrl) {
    this.resolver = resolver;
    this.jdbc = jdbc;
    this.tx = tx;
    this.limiter = limiter;
    this.audit = audit;
    this.media = media;
    this.notifications = notifications;
    this.events = events;
    this.support = support;
    this.adminBaseUrl = adminBaseUrl;
  }

  // ------------------------------------------------------------------ the careers page

  private static final String OPEN =
      "select * from vacancy where status = 'OPEN' and on_website and (closes_on is null or closes_on >= ?)";

  private static PublicVacancy publicVacancy(ResultSet rs, int i) throws SQLException {
    return new PublicVacancy(
        rs.getObject("id", UUID.class),
        rs.getString("reference"),
        rs.getString("title"),
        rs.getString("department"),
        rs.getString("location"),
        rs.getString("employment_type"),
        rs.getInt("openings"),
        rs.getString("description"),
        rs.getString("requirements"),
        rs.getObject("closes_on", LocalDate.class));
  }

  private Organization school(String host) {
    return resolver.resolve(host).orElseThrow(() -> ApiException.notFound("School"));
  }

  /** Open positions for a school's website; empty when the school does not recruit here. */
  public Careers careers(String host) {
    Organization org = school(host);
    return TenantContext.callInTenant(
        org.id(),
        () ->
            new Careers(
                org.name(),
                MAX_FILE_BYTES,
                support.has("careers_apply")
                    ? jdbc.sql(OPEN + " order by created_at desc")
                        .param(RecruitmentSupport.today())
                        .query(ApplicantService::publicVacancy)
                        .list()
                    : List.of()));
  }

  /** A public application. Honeypot hits are accepted and dropped. */
  public Submitted apply(
      String host,
      UUID vacancyId,
      Details in,
      String honeypot,
      List<IncomingFile> files,
      String clientIp) {
    Organization org = school(host);
    String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
    if (!limiter.tryAcquire("careers:" + org.id() + ":" + ip, 5, Duration.ofMinutes(30))
        || !limiter.tryAcquire("careers:" + org.id(), 100, Duration.ofHours(1))) {
      throw ApiException.tooManyRequests();
    }
    if (honeypot != null && !honeypot.isBlank()) {
      log.info("Job application honeypot triggered for {}", org.slug());
      return new Submitted("—");
    }
    return TenantContext.callInTenant(
        org.id(),
        () -> {
          if (!support.has("careers_apply")
              || jdbc.sql(OPEN + " and id = ?")
                  .params(RecruitmentSupport.today(), vacancyId)
                  .query(ApplicantService::publicVacancy)
                  .optional()
                  .isEmpty()) {
            throw ApiException.notFound("Vacancy");
          }
          if (!Boolean.TRUE.equals(in.consent())) {
            throw ApiException.badRequest(
                "consent_required",
                "Please agree that the school may use these details to consider your application.");
          }
          if (files.stream().noneMatch(f -> f.label().equals("Résumé"))) {
            throw ApiException.badRequest("missing_document", "Please attach your résumé.");
          }
          return create(vacancyId, in, "WEBSITE", files);
        });
  }

  // ------------------------------------------------------------------ studio

  /** Records an application the school received in person, by referral or from an agency. */
  public Application add(UUID vacancyId, Details in) {
    support.require("applicant_tracking");
    long open =
        jdbc.sql("select count(*) from vacancy where id = ? and status <> 'CLOSED'")
            .param(vacancyId)
            .query(Long.class)
            .single();
    if (open == 0) {
      throw ApiException.badRequest("invalid_value", "Choose a vacancy that is not closed.");
    }
    String source = in.source() == null ? "WALK_IN" : oneOf(in.source(), SOURCES, "source");
    Submitted s = create(vacancyId, in, source, List.of());
    return get(
        jdbc.sql("select id from job_application where reference = ?")
            .param(s.reference())
            .query(UUID.class)
            .single());
  }

  private Submitted create(UUID vacancyId, Details in, String source, List<IncomingFile> files) {
    String name = req(in.name(), 120, "Name");
    String phone = req(in.phone(), 20, "Mobile number");
    if (!phone.matches("[+0-9 -]{8,20}")) {
      throw ApiException.badRequest("invalid_phone", "Check the mobile number.");
    }
    String email = opt(in.email(), 200, "Email");
    if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
      throw ApiException.badRequest("invalid_email", "Check the email address.");
    }
    BigDecimal years = in.experienceYears();
    if (years != null && (years.signum() < 0 || years.compareTo(BigDecimal.valueOf(60)) > 0)) {
      throw ApiException.badRequest("invalid_value", "Check the years of experience.");
    }
    BigDecimal experience = years == null ? null : years.setScale(1, RoundingMode.HALF_UP);
    String qualification = opt(in.qualification(), 200, "Qualification");
    String employer = opt(in.currentEmployer(), 160, "Current employer");
    String message = opt(in.message(), 2000, "Message");
    if (files.size() > 3) {
      throw ApiException.badRequest("too_many", "Attach up to 3 files.");
    }
    // Files first (outside the transaction), removed again if the database insert fails.
    List<MediaService.StoredFile> stored = new ArrayList<>();
    try {
      for (IncomingFile f : files) {
        stored.add(
            media.storePrivate(
                "recruitment/applications", f.filename(), f.content(), MAX_FILE_BYTES));
      }
      return tx.execute(t -> {
        String reference = support.nextReference("JOB-", "next_applicant_no");
        UUID id =
            jdbc.sql(
                    "insert into job_application (organization_id, vacancy_id, reference, name, phone, email, qualification,"
                        + " experience_years, current_employer, message, source, consent) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                .params(
                    TenantContext.requireOrganizationId(),
                    vacancyId,
                    reference,
                    name,
                    phone,
                    email,
                    qualification,
                    experience,
                    employer,
                    message,
                    source,
                    Boolean.TRUE.equals(in.consent()))
                .query(UUID.class)
                .single();
        for (int i = 0; i < stored.size(); i++) {
          insertFile(id, files.get(i).label(), stored.get(i));
        }
        support.event(
            id, source.equals("WEBSITE") ? "Applied on the careers page" : "Added by the school");
        audit.record(
            "recruitment.application_received",
            "job_application",
            id.toString(),
            null,
            Map.of("reference", reference, "source", source));
        if (source.equals("WEBSITE")) {
          events.publishEvent(new Received(TenantContext.requireOrganizationId(), id));
        }
        return new Submitted(reference);
      });
    } catch (RuntimeException e) {
      if (!stored.isEmpty()) {
        media.deletePrivate(stored.stream().map(MediaService.StoredFile::storageKey).toList());
      }
      throw e;
    }
  }

  private void insertFile(UUID applicationId, String label, MediaService.StoredFile f) {
    jdbc.sql(
            "insert into job_application_file (organization_id, application_id, label, original_filename, content_type, size_bytes, storage_key)"
                + " values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            applicationId,
            label,
            f.filename(),
            f.contentType(),
            f.sizeBytes(),
            f.storageKey())
        .update();
  }

  public Application addFile(UUID applicationId, String label, String filename, byte[] content) {
    support.require("applicant_tracking");
    String what = req(label, 80, "What the file is");
    if (get(applicationId).files().size() >= 10) {
      throw ApiException.badRequest("too_many", "An application can hold up to 10 files.");
    }
    MediaService.StoredFile f =
        media.storePrivate("recruitment/applications", filename, content, MAX_FILE_BYTES);
    insertFile(applicationId, what, f);
    audit.record("recruitment.file_added", "job_application", applicationId.toString(), null, null);
    return get(applicationId);
  }

  public List<Row> list(UUID vacancyId, String stage, String q) {
    support.require("applicant_tracking");
    StringBuilder sql =
        new StringBuilder(
            "select j.*, v.title vacancy, exists (select 1 from job_application o where o.id <> j.id and o.vacancy_id = j.vacancy_id"
                + " and right(regexp_replace(o.phone, '\\D', '', 'g'), 10) = right(regexp_replace(j.phone, '\\D', '', 'g'), 10)) as seen_before"
                + " from job_application j join vacancy v on v.id = j.vacancy_id where true");
    List<Object> params = new ArrayList<>();
    if (vacancyId != null) {
      sql.append(" and j.vacancy_id = ?");
      params.add(vacancyId);
    }
    if (stage != null && !stage.isBlank()) {
      sql.append(" and j.stage = ?");
      params.add(oneOf(stage, Set.copyOf(HiringRules.STAGES), "stage"));
    }
    if (q != null && !q.isBlank()) {
      sql.append(" and (j.name ilike ? or j.reference ilike ? or j.phone like ?)");
      String like =
          "%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
      params.add(like);
      params.add(like);
      params.add(like);
    }
    sql.append(" order by j.created_at desc limit 500");
    return jdbc.sql(sql.toString())
        .params(params)
        .query((rs, i) ->
            new Row(
                rs.getObject("id", UUID.class),
                rs.getObject("vacancy_id", UUID.class),
                rs.getString("vacancy"),
                rs.getString("reference"),
                rs.getString("name"),
                rs.getString("phone"),
                rs.getString("qualification"),
                rs.getBigDecimal("experience_years"),
                rs.getString("source"),
                rs.getString("stage"),
                rs.getBoolean("seen_before"),
                rs.getTimestamp("created_at").toInstant()))
        .list();
  }

  public Application get(UUID id) {
    support.require("applicant_tracking");
    return load(id);
  }

  private Application load(UUID id) {
    List<File> files =
        jdbc.sql("select * from job_application_file where application_id = ? order by created_at")
            .param(id)
            .query((rs, i) ->
                new File(
                    rs.getObject("id", UUID.class),
                    rs.getString("label"),
                    rs.getString("original_filename"),
                    rs.getLong("size_bytes")))
            .list();
    List<Event> history =
        jdbc.sql(
                "select e.text, u.display_name, e.created_at from job_application_event e left join app_user u on u.id = e.actor_id"
                    + " where e.application_id = ? order by e.created_at")
            .param(id)
            .query((rs, i) ->
                new Event(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
            .list();
    return jdbc.sql(
            "select j.*, v.title vacancy from job_application j join vacancy v on v.id = j.vacancy_id where j.id = ?")
        .param(id)
        .query((rs, i) ->
            new Application(
                id,
                rs.getObject("vacancy_id", UUID.class),
                rs.getString("vacancy"),
                rs.getString("reference"),
                rs.getString("name"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getString("qualification"),
                rs.getBigDecimal("experience_years"),
                rs.getString("current_employer"),
                rs.getString("message"),
                rs.getString("source"),
                rs.getString("stage"),
                rs.getObject("staff_id", UUID.class),
                rs.getTimestamp("created_at").toInstant(),
                files,
                history))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Application"));
  }

  /** Locks the application and returns its stage. */
  String lockStage(UUID id) {
    return jdbc.sql("select stage from job_application where id = ? for update")
        .param(id)
        .query(String.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Application"));
  }

  void setStage(UUID id, String stage) {
    jdbc.sql("update job_application set stage = ?, updated_at = now() where id = ?")
        .params(stage, id)
        .update();
  }

  public Application move(UUID id, String stage, String note) {
    support.require("applicant_tracking");
    String to = oneOf(stage, Set.copyOf(HiringRules.STAGES), "stage");
    String why = opt(note, 300, "Note");
    tx.executeWithoutResult(t -> {
      String from = lockStage(id);
      if (!HiringRules.canMove(from, to)) {
        throw ApiException.conflict(
            "wrong_stage", "Offers and joining move the application on; change the offer instead.");
      }
      setStage(id, to);
      support.event(
          id,
          "Moved to " + to.toLowerCase(java.util.Locale.ROOT) + (why == null ? "" : ": " + why));
      audit.record(
          "recruitment.stage_changed",
          "job_application",
          id.toString(),
          Map.of("stage", from),
          Map.of("stage", to));
    });
    return load(id);
  }

  public Application note(UUID id, String text) {
    support.require("applicant_tracking");
    load(id);
    support.event(id, req(text, 500, "Note"));
    return load(id);
  }

  public String fileUrl(UUID fileId) {
    support.requireModule();
    record F(String key, String name) {}
    F f =
        jdbc.sql("select storage_key, original_filename from job_application_file where id = ?")
            .param(fileId)
            .query((rs, i) -> new F(rs.getString(1), rs.getString(2)))
            .optional()
            .orElseThrow(() -> ApiException.notFound("File"));
    audit.record(
        "recruitment.file_downloaded", "job_application_file", fileId.toString(), null, null);
    return media.signedPrivateUrl(f.key(), f.name());
  }

  /**
   * Erases an applicant with every file: someone who was not hired, or whose staff record has since
   * been removed.
   */
  public void delete(UUID id) {
    support.require("applicant_tracking");
    List<String> keys =
        tx.execute(t -> {
          String stage = lockStage(id);
          boolean noRecord =
              stage.equals("JOINED")
                  && jdbc.sql("select staff_id is null from job_application where id = ?")
                      .param(id)
                      .query(Boolean.class)
                      .single();
          if (!noRecord
              && !Set.of("NEW", "SHORTLISTED", "INTERVIEW", "REJECTED", "WITHDRAWN")
                  .contains(stage)) {
            throw ApiException.conflict(
                "in_progress",
                "This person has an offer or a staff record. Reject or withdraw them first.");
          }
          List<String> k =
              jdbc.sql("select storage_key from job_application_file where application_id = ?")
                  .param(id)
                  .query(String.class)
                  .list();
          jdbc.sql("delete from job_application where id = ?").param(id).update();
          audit.record(
              "recruitment.application_erased", "job_application", id.toString(), null, null);
          return k;
        });
    media.deletePrivate(keys);
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void notify(Received e) {
    Thread.ofVirtual()
        .start(() -> {
          try (var ignored = TenantContext.forTenant(e.organizationId(), null)) {
            Application a = load(e.applicationId());
            String school = support.schoolName();
            List<String> staff =
                TenantContext.callAsSystem(
                    "job application alert recipients",
                    () ->
                        jdbc.sql(
                                "select distinct u.email from role_assignment r join app_user u on u.id = r.user_id"
                                    + " where r.organization_id = ? and r.role in ('SCHOOL_ADMIN', 'HR_MANAGER') and u.status = 'ACTIVE'")
                            .param(e.organizationId())
                            .query(String.class)
                            .list());
            Map<String, String> vars =
                Map.of(
                    "school",
                    school,
                    "reference",
                    a.reference(),
                    "vacancy",
                    a.vacancy(),
                    "link",
                    adminBaseUrl + "/recruitment");
            notifications.email(NotificationService.Template.JOB_APPLICATION_RECEIVED, staff, vars);
            if (a.email() != null) {
              notifications.email(
                  NotificationService.Template.JOB_APPLICATION_ACKNOWLEDGED,
                  List.of(a.email()),
                  vars);
            }
          } catch (RuntimeException ex) {
            log.warn("Job application notification failed: {}", ex.getMessage());
          }
        });
  }
}
