package com.shikshablox.modules.fees;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Fee setup (heads, class plans), what each student owes, and concessions. */
@Service
public class FeeService {

  private static final Pattern UPI =
      Pattern.compile("^[A-Za-z0-9._-]{2,64}@[A-Za-z][A-Za-z0-9]{1,63}$");
  private static final Set<String> CONCESSION_KINDS =
      Set.of("SIBLING", "STAFF", "SCHOLARSHIP", "OTHER");

  public record SettingsView(
      String receiptPrefix,
      String upiId,
      String upiPayee,
      String receiptNote,
      int graceDays,
      String lateFeeType,
      long lateFeePaise,
      long lateFeeCapPaise) {}

  public record Head(UUID id, String name, boolean active) {}

  public record PlanItem(
      UUID id,
      UUID headId,
      String head,
      String label,
      LocalDate dueDate,
      long amountPaise,
      boolean optional) {}

  public record Plan(
      UUID id,
      String grade,
      String name,
      long totalPaise,
      int students,
      int assigned,
      List<PlanItem> items) {}

  public record Overview(
      String year,
      List<String> grades,
      List<Head> heads,
      List<Plan> plans,
      SettingsView settings,
      List<String> features) {}

  public record ItemInput(
      UUID headId, String label, LocalDate dueDate, Long amountPaise, Boolean optional) {}

  public record AssignResult(int charges, int students) {}

  public record Student(
      UUID id, String name, String admissionNo, String classLabel, long duePaise) {}

  public record Charge(
      UUID id,
      UUID headId,
      String head,
      String label,
      String kind,
      LocalDate dueDate,
      long amountPaise,
      long concessionPaise,
      long paidPaise,
      long balancePaise,
      boolean overdue,
      long lateFeeNowPaise,
      boolean cancelled,
      String cancelReason,
      UUID lateOf) {}

  public record Concession(
      UUID id,
      UUID studentId,
      String studentName,
      String head,
      String kind,
      Integer percent,
      Long amountPaise,
      String reason,
      String status,
      String requestedBy,
      String decidedBy) {}

  public record Ledger(
      UUID studentId,
      String name,
      String admissionNo,
      String classLabel,
      long duePaise,
      long overduePaise,
      long paidPaise,
      String upiLink,
      List<Charge> charges,
      List<Concession> concessions,
      List<PlanItem> optionalItems) {}

  public record AdhocInput(
      UUID planItemId, UUID headId, String label, Long amountPaise, LocalDate dueDate) {}

  public record ConcessionInput(
      UUID studentId, UUID headId, String kind, Integer percent, Long amountPaise, String reason) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final FeeSupport support;

  FeeService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, FeeSupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  // ------------------------------------------------------------------ setup

  public Overview overview() {
    support.requireModule();
    FeeSupport.Settings s = support.settings();
    List<String> grades =
        jdbc.sql(
                "select grade from class_section where academic_year = ? group by grade order by min(grade_order)")
            .param(support.year())
            .query(String.class)
            .list();
    List<String> features =
        java.util.stream.Stream.of(
                "fee_plans",
                "collection",
                "dues_reminders",
                "upi_link",
                "late_fees",
                "concessions",
                "refunds",
                "cashier_closing",
                "accounting_export")
            .filter(support::has)
            .toList();
    return new Overview(
        support.year(),
        grades,
        heads(),
        plans(),
        new SettingsView(
            s.receiptPrefix(),
            s.upiId(),
            s.upiPayee(),
            s.receiptNote(),
            s.graceDays(),
            s.lateFeeType(),
            s.lateFeePaise(),
            s.lateFeeCapPaise()),
        features);
  }

  public Overview saveSettings(SettingsView in) {
    support.requireModule();
    String prefix = in.receiptPrefix() == null ? "" : in.receiptPrefix().trim();
    if (!prefix.matches("^[A-Za-z0-9/_-]{0,12}$")) {
      throw ApiException.badRequest(
          "invalid_prefix", "The receipt prefix may use letters, numbers, - _ and / (up to 12).");
    }
    String upi = FeeSupport.opt(in.upiId(), 120, "UPI ID");
    if (upi != null && !UPI.matcher(upi).matches()) {
      throw ApiException.badRequest("invalid_upi", "A UPI ID looks like name@bank.");
    }
    String payee = FeeSupport.opt(in.upiPayee(), 60, "Payee name");
    String note = FeeSupport.opt(in.receiptNote(), 300, "Receipt note");
    String type = in.lateFeeType() == null ? "NONE" : in.lateFeeType().toUpperCase(Locale.ROOT);
    if (!Set.of("NONE", "FLAT", "PER_DAY").contains(type)
        || in.graceDays() < 0
        || in.graceDays() > 90
        || in.lateFeePaise() < 0
        || in.lateFeePaise() > 100_000_000L
        || in.lateFeeCapPaise() < 0
        || in.lateFeeCapPaise() > 100_000_000L) {
      throw ApiException.badRequest("invalid_late_fee", "Check the late fee rule.");
    }
    if (!"NONE".equals(type)) {
      support.require("late_fees");
      if (in.lateFeePaise() == 0) {
        throw ApiException.badRequest("invalid_late_fee", "Enter the late fee amount.");
      }
    }
    tx.executeWithoutResult(t -> {
      support.ensureSettings();
      jdbc.sql(
              "update fee_settings set receipt_prefix = ?, upi_id = ?, upi_payee = ?, receipt_note = ?, grace_days = ?,"
                  + " late_fee_type = ?, late_fee_paise = ?, late_fee_cap_paise = ?, updated_at = now()")
          .params(
              prefix,
              upi,
              payee,
              note,
              in.graceDays(),
              type,
              in.lateFeePaise(),
              in.lateFeeCapPaise())
          .update();
      audit.record("fees.settings_saved", "fee_settings", null, null, Map.of("lateFee", type));
    });
    return overview();
  }

  private List<Head> heads() {
    return jdbc.sql("select id, name, active from fee_head order by sort_order, name")
        .query((rs, i) -> new Head(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)))
        .list();
  }

  public Overview saveHead(UUID id, String name, Boolean active) {
    support.requireModule();
    String n = FeeSupport.req(name, 60, "Fee head name");
    try {
      if (id == null) {
        jdbc.sql(
                "insert into fee_head (organization_id, name, sort_order) values (?, ?, (select coalesce(max(sort_order), 0) + 1 from fee_head))")
            .params(TenantContext.requireOrganizationId(), n)
            .update();
      } else if (jdbc.sql("update fee_head set name = ?, active = coalesce(?, active) where id = ?")
              .params(n, active, id)
              .update()
          == 0) {
        throw ApiException.notFound("Fee head");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "A fee head with this name already exists.");
    }
    audit.record(
        "fees.head_saved", "fee_head", id == null ? null : id.toString(), null, Map.of("name", n));
    return overview();
  }

  private List<PlanItem> items(UUID planId, boolean optionalOnly) {
    return jdbc.sql(
            "select i.id, i.head_id, h.name, i.label, i.due_date, i.amount_paise, i.optional from fee_plan_item i"
                + " join fee_head h on h.id = i.head_id where i.plan_id = ? and (i.optional or not ?)"
                + " order by i.due_date, h.sort_order, i.label")
        .params(planId, optionalOnly)
        .query((rs, i) ->
            new PlanItem(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, LocalDate.class),
                rs.getLong(6),
                rs.getBoolean(7)))
        .list();
  }

  private List<Plan> plans() {
    String year = support.year();
    record Row(UUID id, String grade, String name) {}
    return jdbc
        .sql(
            "select p.id, p.grade, p.name from fee_plan p where p.academic_year = ?"
                + " order by (select min(grade_order) from class_section c where c.academic_year = p.academic_year and c.grade = p.grade), p.grade, p.name")
        .param(year)
        .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
        .list()
        .stream()
        .map(r -> {
          List<PlanItem> items = items(r.id(), false);
          int students =
              jdbc.sql(
                      "select count(*) from student_enrolment e join student st on st.id = e.student_id join class_section c on c.id = e.class_section_id"
                          + " where e.academic_year = ? and st.status = 'ENROLLED' and c.grade = ?")
                  .params(year, r.grade())
                  .query(Integer.class)
                  .single();
          int assigned =
              jdbc.sql(
                      "select count(distinct ch.student_id) from fee_charge ch join fee_plan_item i on i.id = ch.plan_item_id where i.plan_id = ? and not ch.cancelled")
                  .param(r.id())
                  .query(Integer.class)
                  .single();
          return new Plan(
              r.id(),
              r.grade(),
              r.name(),
              items.stream().filter(x -> !x.optional()).mapToLong(PlanItem::amountPaise).sum(),
              students,
              assigned,
              items);
        })
        .toList();
  }

  public Overview createPlan(List<String> grades, String name) {
    support.requireModule();
    String n =
        name == null || name.isBlank() ? "Annual fees" : FeeSupport.req(name, 60, "Plan name");
    List<String> known = overview().grades();
    if (grades == null || grades.isEmpty() || !known.containsAll(grades)) {
      throw ApiException.badRequest("invalid_classes", "Choose the classes for this fee plan.");
    }
    tx.executeWithoutResult(t -> {
      for (String g : new java.util.LinkedHashSet<>(grades)) {
        jdbc.sql(
                "insert into fee_plan (organization_id, academic_year, grade, name) values (?, ?, ?, ?) on conflict do nothing")
            .params(TenantContext.requireOrganizationId(), support.year(), g, n)
            .update();
      }
      audit.record(
          "fees.plan_created", "fee_plan", null, null, Map.of("name", n, "classes", grades));
    });
    return overview();
  }

  private void requirePlan(UUID planId) {
    jdbc.sql("select 1 from fee_plan where id = ?")
        .param(planId)
        .query(Integer.class)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Fee plan"));
  }

  /** Deletes a plan that has not been applied to anyone. */
  public Overview deletePlan(UUID planId) {
    support.requireModule();
    requirePlan(planId);
    long used =
        jdbc.sql(
                "select count(*) from fee_charge ch join fee_plan_item i on i.id = ch.plan_item_id where i.plan_id = ? and not ch.cancelled")
            .param(planId)
            .query(Long.class)
            .single();
    if (used > 0) {
      throw ApiException.conflict(
          "plan_in_use", "Students have fees from this plan, so it can't be deleted.");
    }
    jdbc.sql("delete from fee_plan where id = ?").param(planId).update();
    audit.record("fees.plan_deleted", "fee_plan", planId.toString(), null, null);
    return overview();
  }

  public Overview addItem(UUID planId, ItemInput in) {
    support.requireModule();
    requirePlan(planId);
    String label = FeeSupport.req(in.label(), 80, "Instalment name");
    long amount = FeeSupport.money(in.amountPaise(), "amount");
    requireHead(in.headId());
    if (in.dueDate() == null) {
      throw ApiException.badRequest("missing_field", "Due date is required.");
    }
    jdbc.sql(
            "insert into fee_plan_item (organization_id, plan_id, head_id, label, due_date, amount_paise, optional) values (?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            planId,
            in.headId(),
            label,
            in.dueDate(),
            amount,
            Boolean.TRUE.equals(in.optional()))
        .update();
    audit.record("fees.item_added", "fee_plan", planId.toString(), null, Map.of("label", label));
    return overview();
  }

  /** Removes an instalment nobody has been charged yet. */
  public Overview removeItem(UUID itemId) {
    support.requireModule();
    long used =
        jdbc.sql("select count(*) from fee_charge where plan_item_id = ? and not cancelled")
            .param(itemId)
            .query(Long.class)
            .single();
    if (used > 0) {
      throw ApiException.conflict(
          "item_in_use", "Students have already been charged this instalment.");
    }
    if (jdbc.sql("delete from fee_plan_item where id = ?").param(itemId).update() == 0) {
      throw ApiException.notFound("Instalment");
    }
    audit.record("fees.item_removed", "fee_plan_item", itemId.toString(), null, null);
    return overview();
  }

  private void requireHead(UUID headId) {
    if (headId == null
        || jdbc.sql("select count(*) from fee_head where id = ? and active")
                .param(headId)
                .query(Long.class)
                .single()
            == 0) {
      throw ApiException.badRequest("invalid_head", "Choose a fee head.");
    }
  }

  /**
   * Charges every enrolled student of the plan's class with its compulsory instalments. Safe to run
   * again: it only adds what is missing (new admissions, new instalments).
   */
  public AssignResult assign(UUID planId) {
    support.requireModule();
    requirePlan(planId);
    String year = support.year();
    AssignResult result =
        tx.execute(t -> {
          List<UUID> students =
              jdbc.sql(
                      "insert into fee_charge (organization_id, student_id, academic_year, head_id, plan_item_id, kind, label, due_date, amount_paise)"
                          + " select ?, st.id, p.academic_year, i.head_id, i.id, 'PLAN', i.label, i.due_date, i.amount_paise"
                          + " from fee_plan p join fee_plan_item i on i.plan_id = p.id and not i.optional"
                          + " join class_section c on c.academic_year = p.academic_year and c.grade = p.grade"
                          + " join student_enrolment e on e.class_section_id = c.id and e.academic_year = p.academic_year"
                          + " join student st on st.id = e.student_id and st.status = 'ENROLLED'"
                          + " where p.id = ? and p.academic_year = ?"
                          + " on conflict (student_id, plan_item_id) where plan_item_id is not null and not cancelled do nothing"
                          + " returning student_id")
                  .params(TenantContext.requireOrganizationId(), planId, year)
                  .query(UUID.class)
                  .list();
          Set<UUID> distinct = new java.util.HashSet<>(students);
          distinct.forEach(id -> recompute(id, year));
          audit.record(
              "fees.plan_assigned",
              "fee_plan",
              planId.toString(),
              null,
              Map.of("charges", students.size()));
          return new AssignResult(students.size(), distinct.size());
        });
    return result;
  }

  // ------------------------------------------------------------------ students

  /** Students matching a name or admission number, with what they owe. */
  public List<Student> search(String q) {
    support.requireModule();
    String like = "%" + (q == null ? "" : q.trim().replace("%", "").replace("_", "")) + "%";
    return jdbc.sql(
            FeeSupport.PUPIL.replace(
                    "c.grade from student st",
                    "c.grade, coalesce((select sum(amount_paise - concession_paise - paid_paise) from fee_charge f where f.student_id = st.id and not f.cancelled), 0) due from student st")
                + " where (st.name ilike ? or st.admission_no ilike ?) order by st.name limit 25")
        .params(support.year(), like, like)
        .query((rs, i) ->
            new Student(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("admission_no"),
                rs.getString("class_label"),
                rs.getLong("due")))
        .list();
  }

  public Ledger ledger(UUID studentId) {
    support.requireModule();
    FeeSupport.Pupil p = support.pupil(studentId);
    List<Charge> charges = charges(studentId);
    long due = charges.stream().filter(c -> !c.cancelled()).mapToLong(Charge::balancePaise).sum();
    long overdue = charges.stream().filter(Charge::overdue).mapToLong(Charge::balancePaise).sum();
    long paid = charges.stream().mapToLong(Charge::paidPaise).sum();
    List<PlanItem> optional = new ArrayList<>();
    jdbc.sql("select id from fee_plan where academic_year = ? and grade = ?")
        .params(support.year(), p.grade() == null ? "" : p.grade())
        .query(UUID.class)
        .list()
        .forEach(id -> optional.addAll(items(id, true)));
    Set<UUID> taken =
        new java.util.HashSet<>(
            jdbc.sql(
                    "select plan_item_id from fee_charge where student_id = ? and plan_item_id is not null and not cancelled")
                .param(studentId)
                .query(UUID.class)
                .list());
    optional.removeIf(i -> taken.contains(i.id()));
    return new Ledger(
        p.id(),
        p.name(),
        p.admissionNo(),
        p.classLabel(),
        due,
        overdue,
        paid,
        support.upiLink(overdue > 0 ? overdue : due, "Fees " + p.admissionNo()),
        charges,
        concessionsWhere("c.student_id = ?", studentId),
        optional);
  }

  private List<Charge> charges(UUID studentId) {
    LocalDate today = FeeSupport.today();
    FeeSupport.Settings s = support.settings();
    boolean late = support.has("late_fees");
    Set<UUID> charged =
        new java.util.HashSet<>(
            jdbc.sql(
                    "select late_of from fee_charge where student_id = ? and late_of is not null and not cancelled")
                .param(studentId)
                .query(UUID.class)
                .list());
    charged.addAll(support.waivedLateFees(studentId));
    return jdbc.sql(
            "select f.*, h.name head_name from fee_charge f join fee_head h on h.id = f.head_id where f.student_id = ?"
                + " order by f.due_date, h.sort_order, f.created_at")
        .param(studentId)
        .query((rs, i) -> {
          UUID id = rs.getObject("id", UUID.class);
          long amount = rs.getLong("amount_paise");
          long concession = rs.getLong("concession_paise");
          long paid = rs.getLong("paid_paise");
          boolean cancelled = rs.getBoolean("cancelled");
          long balance = cancelled ? 0 : amount - concession - paid;
          LocalDate due = rs.getObject("due_date", LocalDate.class);
          String kind = rs.getString("kind");
          long lateNow =
              late && balance > 0 && !"LATE".equals(kind) && !charged.contains(id)
                  ? FeeMath.lateFee(
                      s.lateFeeType(),
                      s.lateFeePaise(),
                      s.lateFeeCapPaise(),
                      s.graceDays(),
                      due,
                      today)
                  : 0;
          return new Charge(
              id,
              rs.getObject("head_id", UUID.class),
              rs.getString("head_name"),
              rs.getString("label"),
              kind,
              due,
              amount,
              concession,
              paid,
              balance,
              balance > 0 && due.isBefore(today),
              lateNow,
              cancelled,
              rs.getString("cancel_reason"),
              rs.getObject("late_of", UUID.class));
        })
        .list();
  }

  /** An optional instalment (e.g. transport) or a one-off charge for one student. */
  public Ledger addCharge(UUID studentId, AdhocInput in) {
    support.requireModule();
    FeeSupport.Pupil p = support.pupil(studentId);
    String year = support.year();
    tx.executeWithoutResult(t -> {
      if (in.planItemId() != null) {
        int n =
            jdbc.sql(
                    "insert into fee_charge (organization_id, student_id, academic_year, head_id, plan_item_id, kind, label, due_date, amount_paise)"
                        + " select ?, ?, p.academic_year, i.head_id, i.id, 'PLAN', i.label, i.due_date, i.amount_paise from fee_plan_item i"
                        + " join fee_plan p on p.id = i.plan_id where i.id = ? and i.optional and p.academic_year = ? and p.grade = ?"
                        + " on conflict (student_id, plan_item_id) where plan_item_id is not null and not cancelled do nothing")
                .params(
                    TenantContext.requireOrganizationId(),
                    studentId,
                    in.planItemId(),
                    year,
                    p.grade() == null ? "" : p.grade())
                .update();
        if (n == 0) {
          throw ApiException.conflict(
              "not_added", "That optional fee is already added or is not for this class.");
        }
      } else {
        String label = FeeSupport.req(in.label(), 120, "Description");
        long amount = FeeSupport.money(in.amountPaise(), "amount");
        requireHead(in.headId());
        jdbc.sql(
                "insert into fee_charge (organization_id, student_id, academic_year, head_id, kind, label, due_date, amount_paise)"
                    + " values (?, ?, ?, ?, 'ADHOC', ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                studentId,
                year,
                in.headId(),
                label,
                in.dueDate() == null ? FeeSupport.today() : in.dueDate(),
                amount)
            .update();
      }
      recompute(studentId, year);
      audit.record("fees.charge_added", "student", studentId.toString(), null, null);
    });
    return ledger(studentId);
  }

  /** Removes a charge that has had no money against it. */
  public Ledger cancelCharge(UUID chargeId, String reason) {
    support.requireModule();
    String why = FeeSupport.req(reason, 200, "Reason");
    UUID student =
        tx.execute(t -> {
          record Row(UUID student, long paid, boolean cancelled) {}
          Row r =
              jdbc.sql(
                      "select student_id, paid_paise, cancelled from fee_charge where id = ? for update")
                  .param(chargeId)
                  .query((rs, i) ->
                      new Row(rs.getObject(1, UUID.class), rs.getLong(2), rs.getBoolean(3)))
                  .optional()
                  .orElseThrow(() -> ApiException.notFound("Charge"));
          if (r.paid() > 0) {
            throw ApiException.conflict(
                "has_payments",
                "Money has been received for this charge. Cancel or refund the receipt first.");
          }
          if (!r.cancelled()) {
            jdbc.sql(
                    "update fee_charge set cancelled = true, cancel_reason = ?, concession_paise = 0 where id = ? or (late_of = ? and paid_paise = 0)")
                .params(why, chargeId, chargeId)
                .update();
            recompute(r.student(), support.year());
            audit.record(
                "fees.charge_cancelled",
                "fee_charge",
                chargeId.toString(),
                null,
                Map.of("reason", why));
          }
          return r.student();
        });
    return ledger(student);
  }

  // ------------------------------------------------------------------ concessions

  public List<Concession> concessions(String status) {
    support.require("concessions");
    String st = status == null || status.isBlank() ? "PENDING" : status.toUpperCase(Locale.ROOT);
    return concessionsWhere("c.status = ?", st);
  }

  private List<Concession> concessionsWhere(String where, Object param) {
    record Row(Concession c, UUID requested, UUID decided) {}
    List<Row> rows =
        jdbc.sql(
                "select c.*, st.name student_name, h.name head_name from fee_concession c join student st on st.id = c.student_id"
                    + " left join fee_head h on h.id = c.head_id where "
                    + where
                    + " order by c.created_at desc limit 200")
            .param(param)
            .query((rs, i) ->
                new Row(
                    new Concession(
                        rs.getObject("id", UUID.class),
                        rs.getObject("student_id", UUID.class),
                        rs.getString("student_name"),
                        rs.getString("head_name"),
                        rs.getString("kind"),
                        (Integer) rs.getObject("percent"),
                        (Long) rs.getObject("amount_paise"),
                        rs.getString("reason"),
                        rs.getString("status"),
                        null,
                        null),
                    rs.getObject("requested_by", UUID.class),
                    rs.getObject("decided_by", UUID.class)))
            .list();
    List<UUID> ids = new ArrayList<>();
    rows.forEach(r -> {
      ids.add(r.requested());
      ids.add(r.decided());
    });
    Map<UUID, String> names = support.staffNames(ids);
    return rows.stream()
        .map(r -> {
          Concession c = r.c();
          return new Concession(
              c.id(),
              c.studentId(),
              c.studentName(),
              c.head(),
              c.kind(),
              c.percent(),
              c.amountPaise(),
              c.reason(),
              c.status(),
              r.requested() == null ? null : names.get(r.requested()),
              r.decided() == null ? null : names.get(r.decided()));
        })
        .toList();
  }

  public Ledger requestConcession(ConcessionInput in) {
    support.require("concessions");
    support.pupil(in.studentId());
    String kind = in.kind() == null ? "" : in.kind().toUpperCase(Locale.ROOT);
    if (!CONCESSION_KINDS.contains(kind)) {
      throw ApiException.badRequest("invalid_kind", "Choose the type of concession.");
    }
    if ((in.percent() == null) == (in.amountPaise() == null)) {
      throw ApiException.badRequest("invalid_concession", "Give either a percentage or an amount.");
    }
    if (in.percent() != null && (in.percent() < 1 || in.percent() > 100)) {
      throw ApiException.badRequest("invalid_concession", "The percentage must be 1 to 100.");
    }
    Long amount = in.amountPaise() == null ? null : FeeSupport.money(in.amountPaise(), "amount");
    String reason = FeeSupport.req(in.reason(), 200, "Reason");
    if (in.headId() != null) {
      requireHead(in.headId());
    }
    try {
      jdbc.sql(
              "insert into fee_concession (organization_id, student_id, academic_year, head_id, kind, percent, amount_paise, reason, requested_by)"
                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              in.studentId(),
              support.year(),
              in.headId(),
              kind,
              in.percent(),
              amount,
              reason,
              TenantContext.userId().orElse(null))
          .update();
    } catch (DataIntegrityViolationException e) {
      throw ApiException.badRequest("invalid_concession", "Check the concession details.");
    }
    audit.record(
        "fees.concession_requested",
        "student",
        in.studentId().toString(),
        null,
        Map.of("kind", kind));
    return ledger(in.studentId());
  }

  /** Approve or reject a pending concession, or revoke an approved one. */
  public Ledger decideConcession(UUID id, String decision) {
    support.require("concessions");
    String d = decision == null ? "" : decision.toUpperCase(Locale.ROOT);
    String from = "REVOKED".equals(d) ? "APPROVED" : "PENDING";
    if (!Set.of("APPROVED", "REJECTED", "REVOKED").contains(d)) {
      throw ApiException.badRequest("invalid_decision", "Choose approve, reject or revoke.");
    }
    UUID student =
        tx.execute(t -> {
          record Row(UUID student, String year) {}
          Row r =
              jdbc.sql(
                      "update fee_concession set status = ?, decided_by = ?, decided_at = now() where id = ? and status = ?"
                          + " returning student_id, academic_year")
                  .params(d, TenantContext.userId().orElse(null), id, from)
                  .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2)))
                  .optional()
                  .orElseThrow(() ->
                      ApiException.conflict(
                          "already_decided", "This concession was already decided."));
          recompute(r.student(), r.year());
          audit.record(
              "fees.concession_" + d.toLowerCase(Locale.ROOT),
              "fee_concession",
              id.toString(),
              null,
              null);
          return r.student();
        });
    return ledger(student);
  }

  /** Recalculates the concession on a student's charges of one year. Call inside a transaction. */
  void recompute(UUID studentId, String year) {
    List<FeeMath.Line> lines =
        jdbc.sql(
                "select id, head_id, due_date, amount_paise, paid_paise from fee_charge where student_id = ? and academic_year = ?"
                    + " and not cancelled and kind <> 'LATE' for update")
            .params(studentId, year)
            .query((rs, i) ->
                new FeeMath.Line(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, LocalDate.class),
                    rs.getLong(4),
                    rs.getLong(5)))
            .list();
    List<FeeMath.Grant> grants =
        jdbc.sql(
                "select head_id, percent, amount_paise from fee_concession where student_id = ? and academic_year = ? and status = 'APPROVED' order by created_at")
            .params(studentId, year)
            .query((rs, i) ->
                new FeeMath.Grant(
                    rs.getObject(1, UUID.class), (Integer) rs.getObject(2), (Long) rs.getObject(3)))
            .list();
    Map<UUID, Long> amounts = new HashMap<>(FeeMath.concessions(lines, grants));
    amounts.forEach((id, c) ->
        jdbc.sql("update fee_charge set concession_paise = ? where id = ?").params(c, id).update());
  }
}
