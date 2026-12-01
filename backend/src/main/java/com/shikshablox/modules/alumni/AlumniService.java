package com.shikshablox.modules.alumni;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.RateLimiter;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.TenantContext;
import com.shikshablox.platform.tenancy.TenantResolver;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Alumni records, events and replies, mentoring and gifts. */
@Service
public class AlumniService {

  static final String MODULE = "ALUMNI";

  public record Alum(
      UUID id,
      String name,
      int batchYear,
      String phone,
      String email,
      String city,
      String occupation,
      String mentoringAreas,
      boolean mayContact,
      String status,
      String source,
      UUID studentId,
      String match) {}

  public record AlumInput(
      String name,
      Integer batchYear,
      String phone,
      String email,
      String city,
      String occupation,
      String mentoringAreas,
      Boolean mayContact) {}

  public record Event(
      UUID id,
      String title,
      Instant startsAt,
      String venue,
      String details,
      Integer capacity,
      boolean published,
      long coming) {}

  public record EventInput(
      String title,
      LocalDateTime startsAt,
      String venue,
      String details,
      Integer capacity,
      boolean published) {}

  public record Reply(String name, String phone, int guests) {}

  public record Mentoring(
      UUID id,
      String alumnus,
      String student,
      String topic,
      LocalDate startedOn,
      LocalDate endedOn,
      String note) {}

  public record Gift(
      UUID id,
      String donor,
      long amountPaise,
      String purpose,
      String status,
      LocalDate receivedOn,
      String reference) {}

  public record GiftInput(
      UUID alumId,
      String donor,
      Long amountPaise,
      String purpose,
      String status,
      String reference) {}

  public record Home(
      List<Alum> alumni,
      List<Event> events,
      List<Mentoring> mentoring,
      List<Gift> gifts,
      long receivedPaise) {}

  public record PublicEvent(
      UUID id, String title, Instant startsAt, String venue, String details, boolean full) {}

  public record PublicPage(String school, List<PublicEvent> events) {}

  private static final Set<String> GIFT = Set.of("PLEDGED", "RECEIVED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final TenantResolver resolver;
  private final RateLimiter limiter;

  AlumniService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      TenantResolver resolver,
      RateLimiter limiter) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.resolver = resolver;
    this.limiter = limiter;
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static String phoneOf(String value) {
    String p = Inputs.opt(value, 20, "Phone");
    if (p != null && !p.matches("\\+?[0-9 ()-]{6,19}")) {
      throw ApiException.badRequest("invalid_value", "Check the telephone number.");
    }
    return p;
  }

  /** A number with its spacing removed, so that one person has one reply to an event. */
  static String dialled(String phone) {
    String digits = phone.replaceAll("[^0-9+]", "");
    if (digits.length() < 6) {
      throw ApiException.badRequest("invalid_value", "Check the telephone number.");
    }
    return digits;
  }

  private static String emailOf(String value) {
    String e = Inputs.opt(value, 200, "Email");
    if (e != null && !e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
      throw ApiException.badRequest("invalid_value", "Check the email address.");
    }
    return e;
  }

  // ------------------------------------------------------------------ the office

  private List<Alum> alumni() {
    return jdbc.sql(
            "select a.id, a.name, a.batch_year, a.phone, a.email, a.city, a.occupation, a.mentoring_areas, a.may_contact, a.status, a.source, a.student_id,"
                // A former student with the same name helps the office to check a registration.
                + " case when a.status = 'PENDING' then (select s.name || ' · ' || s.admission_no || coalesce(' · left ' || extract(year from s.leaving_date)::int, '')"
                + "   from student s where lower(s.name) = lower(a.name) and s.status <> 'ENROLLED' order by s.leaving_date desc nulls last limit 1) end"
                + " from alum a order by (a.status <> 'PENDING'), a.batch_year desc, a.name limit 1000")
        .query((rs, i) ->
            new Alum(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getInt(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8),
                rs.getBoolean(9),
                rs.getString(10),
                rs.getString(11),
                rs.getObject(12, UUID.class),
                rs.getString(13)))
        .list();
  }

  private List<Event> events(String where) {
    return jdbc.sql(
            "select e.id, e.title, e.starts_at, e.venue, e.details, e.capacity, e.published,"
                + " coalesce((select sum(1 + r.guests) from alum_reply r where r.event_id = e.id), 0) from alum_event e"
                + where
                + " order by e.starts_at desc limit 100")
        .query((rs, i) ->
            new Event(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getTimestamp(3).toInstant(),
                rs.getString(4),
                rs.getString(5),
                (Integer) rs.getObject(6),
                rs.getBoolean(7),
                rs.getLong(8)))
        .list();
  }

  public Home home() {
    require();
    List<Mentoring> mentoring =
        jdbc.sql(
                "select m.id, a.name, s.name, m.topic, m.started_on, m.ended_on, m.note from alum_mentoring m join alum a on a.id = m.alum_id join student s on s.id = m.student_id order by (m.ended_on is not null), m.started_on desc")
            .query((rs, i) -> {
              var end = rs.getDate(6);
              return new Mentoring(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getString(3),
                  rs.getString(4),
                  rs.getDate(5).toLocalDate(),
                  end == null ? null : end.toLocalDate(),
                  rs.getString(7));
            })
            .list();
    List<Gift> gifts =
        jdbc.sql(
                "select id, donor, amount_paise, purpose, status, received_on, reference from alum_gift order by recorded_at desc limit 200")
            .query((rs, i) -> {
              var on = rs.getDate(6);
              return new Gift(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getLong(3),
                  rs.getString(4),
                  rs.getString(5),
                  on == null ? null : on.toLocalDate(),
                  rs.getString(7));
            })
            .list();
    long received =
        jdbc.sql("select coalesce(sum(amount_paise), 0) from alum_gift where status = 'RECEIVED'")
            .query(Long.class)
            .single();
    return new Home(alumni(), events(""), mentoring, gifts, received);
  }

  private UUID insert(AlumInput in, String source, String status) {
    String phone = phoneOf(in.phone());
    String email = emailOf(in.email());
    if (phone == null && email == null) {
      throw ApiException.badRequest("missing_field", "Give a telephone number or an email.");
    }
    int year = Inputs.between(in.batchYear(), 1900, Inputs.today().getYear(), "Year of leaving");
    return jdbc.sql(
            "insert into alum (organization_id, name, batch_year, phone, email, city, occupation, mentoring_areas, may_contact, status, source)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
        .params(
            TenantContext.requireOrganizationId(),
            Inputs.req(in.name(), 120, "Name"),
            year,
            phone,
            email,
            Inputs.opt(in.city(), 80, "City"),
            Inputs.opt(in.occupation(), 120, "Occupation"),
            Inputs.opt(in.mentoringAreas(), 300, "Mentoring"),
            Boolean.TRUE.equals(in.mayContact()),
            status,
            source)
        .query(UUID.class)
        .single();
  }

  public Home add(AlumInput in) {
    require();
    UUID id = insert(in, "SCHOOL", "VERIFIED");
    audit.record("alumni.added", "alum", id.toString(), null, null);
    return home();
  }

  /** Brings in former students marked as alumni who are not yet on the list. */
  public Home importLeavers() {
    require();
    int n =
        jdbc.sql(
                "insert into alum (organization_id, name, batch_year, status, source, student_id, phone, email)"
                    + " select s.organization_id, s.name, extract(year from coalesce(s.leaving_date, current_date))::int, 'VERIFIED', 'SCHOOL', s.id, g.phone, g.email"
                    // Until the person registers, the only contact the school holds is a parent's.
                    + " from student s join lateral (select g.phone, g.email from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = s.id order by sg.is_primary desc limit 1) g on true"
                    + " where s.status = 'ALUMNI' and not exists (select 1 from alum a where a.student_id = s.id)")
            .update();
    audit.record("alumni.imported", "alum", "leavers", null, Map.of("count", n));
    return home();
  }

  public Home decide(UUID id, boolean verify) {
    require();
    if (jdbc.sql("update alum set status = ?, verified_by = ? where id = ?")
            .params(verify ? "VERIFIED" : "REJECTED", TenantContext.userId().orElse(null), id)
            .update()
        == 0) {
      throw ApiException.notFound("Person");
    }
    audit.record(verify ? "alumni.verified" : "alumni.rejected", "alum", id.toString(), null, null);
    return home();
  }

  public Home remove(UUID id) {
    require();
    jdbc.sql("delete from alum where id = ?").param(id).update();
    audit.record("alumni.removed", "alum", id.toString(), null, null);
    return home();
  }

  /** Verified people who agreed to be contacted, as CSV. */
  public String contacts() {
    require();
    StringBuilder out = new StringBuilder("Name,Year,Phone,Email,City\r\n");
    alumni().stream()
        .filter(a -> a.status().equals("VERIFIED") && a.mayContact())
        .forEach(a ->
            out.append(
                String.join(
                        ",",
                        cell(a.name()),
                        String.valueOf(a.batchYear()),
                        cell(a.phone()),
                        cell(a.email()),
                        cell(a.city()))
                    + "\r\n"));
    audit.record("alumni.contacts_exported", "alum", "contacts", null, null);
    return out.toString();
  }

  static String cell(String v) {
    if (v == null) {
      return "";
    }
    // A telephone number may start with "+"; anything else that a spreadsheet would run is quoted.
    boolean phone = v.matches("\\+[0-9 ()-]+");
    String s = !phone && v.matches("(?s)^[=+\\-@\\t\\r].*") ? "'" + v : v;
    return s.matches("(?s).*[\",\\r\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
  }

  public Home saveEvent(UUID id, EventInput in) {
    require();
    Instant at = Inputs.need(in.startsAt(), "Date and time").atZone(Inputs.IST).toInstant();
    Object[] values = {
      Inputs.req(in.title(), 120, "Title"),
      Timestamp.from(at),
      Inputs.opt(in.venue(), 200, "Venue"),
      Inputs.opt(in.details(), 2000, "Details"),
      in.capacity() == null ? null : Inputs.between(in.capacity(), 1, 100000, "Places"),
      in.published()
    };
    if (id == null) {
      jdbc.sql(
              "insert into alum_event (title, starts_at, venue, details, capacity, published, organization_id) values (?, ?, ?, ?, ?, ?, ?)")
          .params(values)
          .param(TenantContext.requireOrganizationId())
          .update();
    } else if (jdbc.sql(
                "update alum_event set title = ?, starts_at = ?, venue = ?, details = ?, capacity = ?, published = ? where id = ?")
            .params(values)
            .param(id)
            .update()
        == 0) {
      throw ApiException.notFound("Event");
    }
    audit.record("alumni.event_saved", "alum_event", String.valueOf(values[0]), null, null);
    return home();
  }

  public List<Reply> replies(UUID eventId) {
    require();
    return jdbc.sql(
            "select name, phone, guests from alum_reply where event_id = ? order by replied_at")
        .param(eventId)
        .query((rs, i) -> new Reply(rs.getString(1), rs.getString(2), rs.getInt(3)))
        .list();
  }

  public Home pair(UUID alumId, UUID studentId, String topic) {
    require();
    if (alumni().stream().noneMatch(a -> a.id().equals(alumId) && a.status().equals("VERIFIED"))) {
      throw ApiException.conflict("not_verified", "Choose a verified alumnus.");
    }
    if (jdbc.sql("select count(*) from student where id = ? and status = 'ENROLLED'")
            .param(Inputs.need(studentId, "Student"))
            .query(Long.class)
            .single()
        == 0) {
      throw ApiException.notFound("Student");
    }
    jdbc.sql(
            "insert into alum_mentoring (organization_id, alum_id, student_id, topic, started_on) values (?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            alumId,
            studentId,
            Inputs.req(topic, 200, "Topic"),
            Inputs.today())
        .update();
    audit.record("alumni.mentoring_started", "alum", alumId.toString(), null, null);
    return home();
  }

  public Home endMentoring(UUID id, String note) {
    require();
    if (jdbc.sql(
                "update alum_mentoring set ended_on = ?, note = ? where id = ? and ended_on is null")
            .params(Inputs.today(), Inputs.opt(note, 500, "Note"), id)
            .update()
        == 0) {
      throw ApiException.conflict("ended", "This pairing has already ended.");
    }
    return home();
  }

  public Home addGift(GiftInput in) {
    require();
    String status = Inputs.oneOf(in.status(), GIFT, "status");
    long amount = Inputs.paise(in.amountPaise(), "the gift");
    if (amount == 0) {
      throw ApiException.badRequest("invalid_amount", "Give the amount.");
    }
    jdbc.sql(
            "insert into alum_gift (organization_id, alum_id, donor, amount_paise, purpose, status, received_on, reference, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            in.alumId(),
            Inputs.req(in.donor(), 120, "Donor"),
            amount,
            Inputs.req(in.purpose(), 200, "Purpose"),
            status,
            status.equals("RECEIVED") ? Inputs.today() : null,
            Inputs.opt(in.reference(), 120, "Reference"),
            TenantContext.userId().orElse(null))
        .update();
    audit.record("alumni.gift", "alum_gift", status, null, Map.of("paise", amount));
    return home();
  }

  public Home moveGift(UUID id, String to) {
    require();
    int n =
        switch (to) {
          case "received" ->
              jdbc.sql(
                      "update alum_gift set status = 'RECEIVED', received_on = ? where id = ? and status = 'PLEDGED'")
                  .params(Inputs.today(), id)
                  .update();
          case "cancel" ->
              jdbc.sql(
                      "update alum_gift set status = 'CANCELLED' where id = ? and status <> 'CANCELLED'")
                  .param(id)
                  .update();
          default -> throw ApiException.notFound("Action");
        };
    if (n == 0) {
      throw ApiException.conflict("wrong_step", "This gift is not at that step.");
    }
    audit.record("alumni.gift_" + to, "alum_gift", id.toString(), null, null);
    return home();
  }

  // ------------------------------------------------------------------ the school website

  private <T> T publicly(
      String host, String clientIp, int limit, java.util.function.Supplier<T> work) {
    Organization org = resolver.resolve(host).orElseThrow(() -> ApiException.notFound("School"));
    if (limit > 0) {
      String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
      if (!limiter.tryAcquire("alumni:" + org.id() + ":" + ip, limit, Duration.ofMinutes(30))
          || !limiter.tryAcquire("alumni:" + org.id(), 100, Duration.ofHours(1))) {
        throw ApiException.tooManyRequests();
      }
    }
    return TenantContext.callInTenant(
        org.id(),
        () -> {
          if (!entitlements.hasModule(MODULE)) {
            throw ApiException.notFound("Page");
          }
          return work.get();
        });
  }

  public PublicPage page(String host) {
    return publicly(
        host,
        null,
        0,
        () ->
            new PublicPage(
                jdbc.sql("select name from organization where id = ?")
                    .param(TenantContext.requireOrganizationId())
                    .query(String.class)
                    .single(),
                events(" where e.published and e.starts_at > now()").stream()
                    .sorted((a, b) -> a.startsAt().compareTo(b.startsAt()))
                    .map(e ->
                        new PublicEvent(
                            e.id(),
                            e.title(),
                            e.startsAt(),
                            e.venue(),
                            e.details(),
                            e.capacity() != null && e.coming() >= e.capacity()))
                    .toList()));
  }

  /** A registration from the website waits for the office. Honeypot hits are dropped. */
  public void register(
      String host, AlumInput in, Boolean consent, String honeypot, String clientIp) {
    publicly(
        host,
        clientIp,
        5,
        () -> {
          if (honeypot != null && !honeypot.isBlank()) {
            return null;
          }
          if (!Boolean.TRUE.equals(consent)) {
            throw ApiException.badRequest(
                "consent_required",
                "Please agree that the school may keep these details for its alumni records.");
          }
          UUID id = insert(in, "WEBSITE", "PENDING");
          audit.record("alumni.registered", "alum", id.toString(), null, null);
          return null;
        });
  }

  /** Replying again from the same number changes the reply; the answer never says who is coming. */
  public void reply(
      String host,
      UUID eventId,
      String name,
      String phone,
      Integer guests,
      String honeypot,
      String clientIp) {
    publicly(
        host,
        clientIp,
        10,
        () -> {
          if (honeypot != null && !honeypot.isBlank()) {
            return null;
          }
          String who = Inputs.req(name, 120, "Name");
          String number = dialled(Inputs.need(phoneOf(phone), "Telephone"));
          int extra = guests == null ? 0 : Inputs.between(guests, 0, 5, "Guests");
          tx.executeWithoutResult(t -> {
            var facts =
                jdbc.sql(
                        "select capacity from alum_event where id = ? and published and starts_at > now() for update")
                    .param(eventId)
                    .query((rs, i) -> new Integer[] {(Integer) rs.getObject(1)})
                    .optional()
                    .orElseThrow(() -> ApiException.notFound("Event"));
            long others =
                jdbc.sql(
                        "select coalesce(sum(1 + guests), 0) from alum_reply where event_id = ? and phone <> ?")
                    .params(eventId, number)
                    .query(Long.class)
                    .single();
            if (facts[0] != null && others + 1 + extra > facts[0]) {
              throw ApiException.conflict("full", "There are not enough places left.");
            }
            jdbc.sql(
                    "insert into alum_reply (organization_id, event_id, name, phone, guests) values (?, ?, ?, ?, ?)"
                        + " on conflict (event_id, phone) do update set name = excluded.name, guests = excluded.guests, replied_at = clock_timestamp()")
                .params(TenantContext.requireOrganizationId(), eventId, who, number, extra)
                .update();
          });
          return null;
        });
  }
}
