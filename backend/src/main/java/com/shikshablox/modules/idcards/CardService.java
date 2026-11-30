package com.shikshablox.modules.idcards;

import static com.shikshablox.modules.idcards.CardSupport.oneOf;
import static com.shikshablox.modules.idcards.CardSupport.req;

import com.shikshablox.modules.comms.BroadcastService;
import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.RateLimiter;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.TenantContext;
import com.shikshablox.platform.tenancy.TenantResolver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Issuing, printing, checking, blocking and replacing cards. */
@Service
public class CardService {

  public record Card(
      UUID id,
      String holderType,
      UUID holderId,
      String name,
      String number,
      String group,
      String serial,
      String code,
      String rfid,
      String status,
      LocalDate issuedOn,
      LocalDate validUntil,
      String blockedReason,
      long feePaise,
      String feeStatus,
      String photoUrl,
      String birthDate,
      String bloodGroup,
      String phone,
      String problem,
      String verifyUrl) {}

  /** One person on the roster, with their working card if they have one. */
  public record Person(
      UUID id,
      String name,
      String number,
      String group,
      String photoUrl,
      UUID cardId,
      String serial,
      String rfid,
      String cardStatus) {}

  public record Group(String id, String label) {}

  public record Batch(
      UUID id, String holderType, String label, java.time.Instant createdAt, int cards) {}

  public record Sheet(String school, Batch batch, DesignService.Design design, List<Card> cards) {}

  public record IssueInput(
      String holderType, List<UUID> holderIds, String label, boolean withoutPhoto) {}

  public record Issued(UUID batchId, int issued, List<String> skipped) {}

  public record Digital(String school, DesignService.Design design, Card card) {}

  /** What anyone scanning a lost card learns: nothing about the holder. */
  public record Verification(String school, boolean valid, String message) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final CardSupport support;
  private final DesignService designs;
  private final FeeService fees;
  private final TenantResolver resolver;
  private final RateLimiter limiter;
  private final BroadcastService broadcasts;

  CardService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      CardSupport support,
      DesignService designs,
      @Lazy FeeService fees,
      TenantResolver resolver,
      RateLimiter limiter,
      @Lazy BroadcastService broadcasts) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.designs = designs;
    this.fees = fees;
    this.resolver = resolver;
    this.limiter = limiter;
    this.broadcasts = broadcasts;
  }

  private static final String CARDS =
      "select k.*, coalesce(st.name, sf.name) holder_name, coalesce(st.admission_no, sf.employee_code) number,"
          + " case when k.student_id is not null then c.grade || ' ' || c.section else sf.designation end grp,"
          + " coalesce(st.status = 'ENROLLED', sf.status = 'ACTIVE') holder_active, st.date_of_birth birth, st.blood_group blood,"
          + " case when k.student_id is not null then (select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id"
          + " where sg.student_id = k.student_id order by sg.is_primary desc, g.name limit 1) else sf.phone end contact, p.photo_key"
          + " from idcard_card k left join student st on st.id = k.student_id left join staff sf on sf.id = k.staff_id"
          + " left join sis_settings y on y.organization_id = k.organization_id"
          + " left join student_enrolment e on e.student_id = k.student_id and e.academic_year = y.current_year"
          + " left join class_section c on c.id = e.class_section_id"
          + " left join idcard_photo p on p.student_id = k.student_id or p.staff_id = k.staff_id";

  private Card card(ResultSet rs, int i) throws SQLException {
    UUID student = rs.getObject("student_id", UUID.class);
    LocalDate validUntil = rs.getObject("valid_until", LocalDate.class);
    LocalDate birth = rs.getObject("birth", LocalDate.class);
    String status = rs.getString("status");
    return new Card(
        rs.getObject("id", UUID.class),
        student == null ? "STAFF" : "STUDENT",
        student == null ? rs.getObject("staff_id", UUID.class) : student,
        rs.getString("holder_name"),
        rs.getString("number"),
        rs.getString("grp"),
        rs.getString("serial"),
        rs.getString("code"),
        rs.getString("rfid"),
        status,
        rs.getObject("issued_on", LocalDate.class),
        validUntil,
        rs.getString("blocked_reason"),
        rs.getLong("fee_paise"),
        rs.getString("fee_status"),
        designs.photoUrl(rs.getString("photo_key")),
        birth == null ? null : birth.toString(),
        rs.getString("blood"),
        rs.getString("contact"),
        CardRules.problem(status, validUntil, rs.getBoolean("holder_active"), CardSupport.today()),
        broadcasts.siteUrl() + "/id/" + rs.getString("code"));
  }

  private Card one(UUID id) {
    return jdbc.sql(CARDS + " where k.id = ?")
        .param(id)
        .query(this::card)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Card"));
  }

  private String school() {
    return jdbc.sql("select name from organization where id = ?")
        .param(TenantContext.requireOrganizationId())
        .query(String.class)
        .single();
  }

  // ------------------------------------------------------------------ roster and batches

  /** The classes to choose from; staff are one group. */
  public List<Group> groups() {
    support.require("id_batches");
    return jdbc.sql(
            "select c.id, c.grade || ' ' || c.section from class_section c join sis_settings y on y.organization_id = c.organization_id"
                + " and y.current_year = c.academic_year order by 2")
        .query((rs, i) -> new Group(rs.getString(1), rs.getString(2)))
        .list();
  }

  public List<Person> roster(String holderType, UUID sectionId) {
    support.require("id_batches");
    String type = CardSupport.type(holderType);
    boolean student = "STUDENT".equals(type);
    if (student && sectionId == null) {
      throw ApiException.badRequest("missing_field", "Choose a class.");
    }
    String sql =
        student
            ? "select st.id, st.name, st.admission_no, c.grade || ' ' || c.section, p.photo_key, k.id, k.serial, k.rfid,"
                + " coalesce(k.status, (select status from idcard_card o where o.student_id = st.id order by o.serial desc limit 1))"
                + " from student_enrolment e join student st on st.id = e.student_id join class_section c on c.id = e.class_section_id"
                + " join sis_settings y on y.organization_id = e.organization_id and y.current_year = e.academic_year"
                + " left join idcard_photo p on p.student_id = st.id"
                + " left join idcard_card k on k.student_id = st.id and k.status = 'ACTIVE'"
                + " where e.class_section_id = ? and st.status = 'ENROLLED' order by st.name"
            : "select s.id, s.name, s.employee_code, s.designation, p.photo_key, k.id, k.serial, k.rfid,"
                + " coalesce(k.status, (select status from idcard_card o where o.staff_id = s.id order by o.serial desc limit 1))"
                + " from staff s left join idcard_photo p on p.staff_id = s.id"
                + " left join idcard_card k on k.staff_id = s.id and k.status = 'ACTIVE'"
                + " where s.status = 'ACTIVE' order by s.name";
    var query = jdbc.sql(sql);
    if (student) {
      query = query.param(sectionId);
    }
    return query
        .query((rs, i) ->
            new Person(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                designs.photoUrl(rs.getString(5)),
                rs.getObject(6, UUID.class),
                rs.getString(7),
                rs.getString(8),
                rs.getString(9)))
        .list();
  }

  /** Takes the next serial number. Call inside a transaction. */
  private String nextSerial() {
    jdbc.sql("select pg_advisory_xact_lock(hashtext('idcard:' || ?::text))")
        .param(TenantContext.requireOrganizationId())
        .query((rs, i) -> 1)
        .list();
    long last =
        jdbc.sql(
                "select coalesce(max(substring(serial from '^ID-([0-9]{1,12})$')::bigint), 0) from idcard_card")
            .query(Long.class)
            .single();
    return String.format("ID-%06d", last + 1);
  }

  private UUID insert(
      CardSupport.Holder h, UUID batch, LocalDate validUntil, long fee, String serial) {
    return jdbc.sql(
            "insert into idcard_card (organization_id, batch_id, student_id, staff_id, serial, code, issued_on, valid_until, fee_paise, fee_status, issued_by)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
        .params(
            TenantContext.requireOrganizationId(),
            batch,
            h.student() ? h.id() : null,
            h.student() ? null : h.id(),
            serial,
            CardRules.code(),
            CardSupport.today(),
            validUntil,
            fee,
            fee > 0 ? "DUE" : "NONE",
            support.me())
        .query(UUID.class)
        .single();
  }

  private boolean hasPhoto(CardSupport.Holder h) {
    return jdbc.sql("select count(*) from idcard_photo where " + h.column() + " = ?")
            .param(h.id())
            .query(Long.class)
            .single()
        > 0;
  }

  /** Issues cards to the chosen people who do not hold a working one, as one print batch. */
  public Issued issue(IssueInput in) {
    support.require("id_batches");
    String type = CardSupport.type(in.holderType());
    if (in.holderIds() == null || in.holderIds().isEmpty() || in.holderIds().size() > 500) {
      throw ApiException.badRequest("invalid_value", "Choose from 1 to 500 people.");
    }
    String label = req(in.label(), 120, "Batch name");
    DesignService.Design design = designs.design(type);
    if (design.validUntil() != null && design.validUntil().isBefore(CardSupport.today())) {
      throw ApiException.conflict(
          "expired_design", "The validity date in the card design has passed. Change it first.");
    }
    return tx.execute(t -> {
      UUID batch =
          jdbc.sql(
                  "insert into idcard_batch (organization_id, holder_type, label, created_by) values (?, ?, ?, ?) returning id")
              .params(TenantContext.requireOrganizationId(), type, label, support.me())
              .query(UUID.class)
              .single();
      int issued = 0;
      List<String> skipped = new ArrayList<>();
      for (UUID id : in.holderIds().stream().distinct().toList()) {
        CardSupport.Holder h = support.holder(type, id);
        String serial = nextSerial();
        if (!h.active()) {
          skipped.add(h.name() + ": no longer on the rolls");
        } else if (jdbc.sql(
                    "select count(*) from idcard_card where "
                        + h.column()
                        + " = ? and status = 'ACTIVE'")
                .param(id)
                .query(Long.class)
                .single()
            > 0) {
          skipped.add(h.name() + ": already has a card");
        } else if (!in.withoutPhoto() && !hasPhoto(h)) {
          skipped.add(h.name() + ": no photograph");
        } else {
          insert(h, batch, design.validUntil(), 0, serial);
          issued++;
        }
      }
      if (issued == 0) {
        throw ApiException.conflict(
            "nothing_issued",
            "No card was issued. " + String.join("; ", skipped.stream().limit(5).toList()) + ".");
      }
      audit.record(
          "idcards.batch_issued", "idcard_batch", batch.toString(), null, Map.of("cards", issued));
      return new Issued(batch, issued, skipped);
    });
  }

  private static final String BATCHES =
      "select b.*, (select count(*) from idcard_card k where k.batch_id = b.id) cards from idcard_batch b";

  private static Batch batch(ResultSet rs, int i) throws SQLException {
    return new Batch(
        rs.getObject("id", UUID.class),
        rs.getString("holder_type"),
        rs.getString("label"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getInt("cards"));
  }

  public List<Batch> batches() {
    support.require("id_batches");
    return jdbc.sql(
            BATCHES
                + " where exists (select 1 from idcard_card k where k.batch_id = b.id) order by b.created_at desc limit 50")
        .query(CardService::batch)
        .list();
  }

  /** The cards of a batch that still work, ready to print. */
  public Sheet sheet(UUID batchId) {
    support.require("id_batches");
    Batch b =
        jdbc.sql(BATCHES + " where b.id = ?")
            .param(batchId)
            .query(CardService::batch)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Batch"));
    List<Card> cards =
        jdbc.sql(CARDS + " where k.batch_id = ? and k.status = 'ACTIVE' order by grp, holder_name")
            .param(batchId)
            .query(this::card)
            .list();
    audit.record("idcards.batch_opened", "idcard_batch", batchId.toString(), null, null);
    return new Sheet(school(), b, designs.design(b.holderType()), cards);
  }

  /** One card, ready to print. */
  public Sheet single(UUID cardId) {
    support.require("id_batches");
    Card c = one(cardId);
    return new Sheet(school(), null, designs.design(c.holderType()), List.of(c));
  }

  // ------------------------------------------------------------------ checking and replacing

  /** Finds a card from its QR code, web address, serial or chip number. */
  public Card lookup(String typed) {
    support.require("id_verification");
    String key = CardRules.lookupKey(typed);
    if (key.length() < 4) {
      throw ApiException.badRequest("invalid_value", "Scan or type the card.");
    }
    return jdbc.sql(
            CARDS
                + " where k.code = ? or k.serial = ? or k.rfid = ? order by k.status = 'ACTIVE' desc limit 1")
        .params(key, key, CardRules.chip(key))
        .query(this::card)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Card"));
  }

  /** Records the number read from the card's RFID or NFC chip; blank clears it. */
  public Card setChip(UUID cardId, String chip) {
    support.require("id_verification");
    Card c = one(cardId);
    String value = chip == null || chip.isBlank() ? null : CardRules.chip(chip);
    if (value != null && (value.length() < 4 || value.length() > 32)) {
      throw ApiException.badRequest("invalid_value", "A chip number has 4 to 32 characters.");
    }
    if (!"ACTIVE".equals(c.status())) {
      throw ApiException.conflict("not_active", "Only a working card can carry a chip number.");
    }
    if (value != null
        && jdbc.sql(
                    "select count(*) from idcard_card where rfid = ? and status = 'ACTIVE' and id <> ?")
                .params(value, cardId)
                .query(Long.class)
                .single()
            > 0) {
      throw ApiException.conflict("chip_in_use", "Another card already uses this chip number.");
    }
    jdbc.sql("update idcard_card set rfid = ? where id = ?").params(value, cardId).update();
    audit.record("idcards.chip_saved", "idcard_card", cardId.toString(), null, null);
    return one(cardId);
  }

  private void blockCard(UUID cardId, String reason) {
    int n =
        jdbc.sql(
                "update idcard_card set status = 'BLOCKED', blocked_reason = ?, blocked_at = now() where id = ? and status = 'ACTIVE'")
            .params(reason, cardId)
            .update();
    if (n == 0) {
      throw ApiException.conflict("not_active", "This card is not working already.");
    }
    audit.record("idcards.card_blocked", "idcard_card", cardId.toString(), null, null);
  }

  public Card block(UUID cardId, String reason) {
    support.require("id_replacement");
    one(cardId);
    blockCard(cardId, req(reason, 200, "Reason"));
    return one(cardId);
  }

  /** Issues a new card in place of an old one, charging the replacement fee unless waived. */
  public Card replace(UUID cardId, boolean charge) {
    support.require("id_replacement");
    UUID fresh =
        tx.execute(t -> {
          Card old = one(cardId);
          if ("REPLACED".equals(old.status())) {
            throw ApiException.conflict("replaced", "This card has already been replaced.");
          }
          CardSupport.Holder h = support.holder(old.holderType(), old.holderId());
          if (!h.active()) {
            throw ApiException.conflict("not_active", "The holder is no longer on the rolls.");
          }
          String serial = nextSerial();
          if (jdbc.sql(
                      "select count(*) from idcard_card where "
                          + h.column()
                          + " = ? and status = 'ACTIVE' and id <> ?")
                  .params(h.id(), cardId)
                  .query(Long.class)
                  .single()
              > 0) {
            throw ApiException.conflict("has_card", "This person already holds a newer card.");
          }
          jdbc.sql("update idcard_card set status = 'REPLACED' where id = ?")
              .param(cardId)
              .update();
          DesignService.Design design = designs.design(old.holderType());
          UUID out =
              insert(h, null, design.validUntil(), charge ? design.replacementPaise() : 0, serial);
          audit.record(
              "idcards.card_replaced",
              "idcard_card",
              out.toString(),
              null,
              Map.of("old", old.serial()));
          return out;
        });
    return one(fresh);
  }

  public List<Card> feesDue() {
    support.require("id_replacement");
    return jdbc.sql(CARDS + " where k.fee_status = 'DUE' order by k.issued_on")
        .query(this::card)
        .list();
  }

  private void settle(UUID cardId, String status) {
    if (jdbc.sql("update idcard_card set fee_status = ? where id = ? and fee_status = 'DUE'")
            .params(status, cardId)
            .update()
        == 0) {
      throw ApiException.conflict("not_due", "No charge is waiting on this card.");
    }
    audit.record(
        "idcards.fee_" + status.toLowerCase(Locale.ROOT),
        "idcard_card",
        cardId.toString(),
        null,
        null);
  }

  public Card fee(UUID cardId, String action) {
    support.require("id_replacement");
    settle(cardId, oneOf(action, Set.of("PAID", "WAIVED"), "action"));
    return one(cardId);
  }

  public List<FeeService.Head> feeHeads() {
    support.require("id_replacement");
    return support.hasModule("FEES")
        ? fees.overview().heads().stream().filter(FeeService.Head::active).toList()
        : List.of();
  }

  public Card bill(UUID cardId, UUID headId) {
    support.require("id_replacement");
    if (!support.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    if (headId == null) {
      throw ApiException.badRequest("missing_field", "Choose the fee head.");
    }
    tx.executeWithoutResult(t -> {
      Card c = one(cardId);
      if (!"STUDENT".equals(c.holderType())) {
        throw ApiException.conflict("not_student", "Only students have a fee account.");
      }
      settle(cardId, "BILLED");
      fees.addCharge(
          c.holderId(),
          new FeeService.AdhocInput(
              null,
              headId,
              "Replacement ID card " + c.serial(),
              c.feePaise(),
              CardSupport.today().plusDays(7)));
    });
    return one(cardId);
  }

  // ------------------------------------------------------------------ digital ID

  private Digital digital(CardSupport.Holder h) {
    return jdbc.sql(CARDS + " where k." + h.column() + " = ? and k.status = 'ACTIVE'")
        .param(h.id())
        .query(this::card)
        .optional()
        .map(c -> new Digital(school(), designs.design(h.type()), c))
        .orElse(null);
  }

  /** A student's working card, or null. */
  public Digital forStudent(UUID studentId) {
    if (!support.has("digital_id")) {
      return null;
    }
    return digital(support.holder("STUDENT", studentId));
  }

  /** A parent reports their child's card lost; the caller has checked the child is theirs. */
  public void reportLost(UUID studentId) {
    support.require("digital_id");
    Digital d = forStudent(studentId);
    if (d == null) {
      throw ApiException.notFound("Card");
    }
    blockCard(d.card().id(), "Reported lost by a parent");
  }

  /** The signed-in person's own card, or null. */
  public Digital mine() {
    support.require("digital_id");
    return jdbc.sql("select id from staff where user_id = ? and status = 'ACTIVE'")
        .param(support.me())
        .query(UUID.class)
        .optional()
        .map(id -> digital(support.holder("STAFF", id)))
        .orElse(null);
  }

  /** The public page behind the QR code: whether the card is good, and nothing about its holder. */
  public Verification verify(String host, String code) {
    if (code == null || !code.matches("^[A-Z2-9]{12}$")) {
      throw ApiException.notFound("Card");
    }
    Organization org = resolver.resolve(host).orElseThrow(() -> ApiException.notFound("School"));
    if (!limiter.tryAcquire("id-verify:" + org.id() + ":" + code, 60, Duration.ofMinutes(10))) {
      throw ApiException.tooManyRequests();
    }
    return TenantContext.callInTenant(
        org.id(),
        () -> {
          if (!support.has("id_verification")) {
            throw ApiException.notFound("Card");
          }
          Card c =
              jdbc.sql(CARDS + " where k.code = ?")
                  .param(code)
                  .query(this::card)
                  .optional()
                  .orElseThrow(() -> ApiException.notFound("Card"));
          return new Verification(
              org.name(),
              c.problem() == null,
              c.problem() == null ? "This is a current school identity card." : c.problem());
        });
  }
}
