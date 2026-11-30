package com.shikshablox.modules.fees;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Counter collection, receipts, refunds and the cashier's day close. */
@Service
public class PaymentService {

  static final int BACKDATE_DAYS = 60;

  public record CollectInput(
      UUID studentId,
      List<UUID> chargeIds,
      Long amountPaise,
      String mode,
      String reference,
      LocalDate paidOn,
      String note,
      Boolean waiveLateFee,
      UUID requestId) {}

  public record ReceiptLine(String head, String label, long amountPaise) {}

  public record Receipt(
      UUID id,
      String receiptNo,
      UUID studentId,
      String studentName,
      String admissionNo,
      String classLabel,
      LocalDate paidOn,
      String mode,
      String reference,
      long amountPaise,
      long refundedPaise,
      String note,
      String collectedBy,
      String status,
      String cancelReason,
      String school,
      String footer,
      long balanceNowPaise,
      List<ReceiptLine> lines) {}

  public record Refund(
      UUID id,
      UUID paymentId,
      String receiptNo,
      String studentName,
      long amountPaise,
      String reason,
      String status,
      String creditNoteNo,
      String mode,
      String reference,
      LocalDate paidOn,
      String requestedBy,
      String decidedBy) {}

  public record RefundPayment(String mode, String reference, LocalDate paidOn) {}

  public record Closing(
      LocalDate date,
      long cashReceivedPaise,
      long cashRefundedPaise,
      long expectedPaise,
      Long countedPaise,
      String note,
      boolean closed,
      String cashier) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final FeeSupport support;
  private final FeeService fees;

  PaymentService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      FeeSupport support,
      FeeService fees) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.fees = fees;
  }

  private record Due(
      UUID id,
      UUID headId,
      UUID lateOf,
      String kind,
      String label,
      LocalDate due,
      long balance,
      String year) {}

  // ------------------------------------------------------------------ collect

  /**
   * Records money received against the chosen charges, oldest first, and issues a receipt. The
   * student's charges are locked while this runs, and a repeated request id returns the receipt
   * already made, so a double tap cannot take the money twice.
   */
  public Receipt collect(CollectInput in, boolean mayWaive) {
    support.requireModule();
    if (in.requestId() == null || in.studentId() == null) {
      throw ApiException.badRequest("missing_field", "Student and request id are required.");
    }
    if (in.chargeIds() == null || in.chargeIds().isEmpty()) {
      throw ApiException.badRequest("missing_field", "Choose what is being paid.");
    }
    long amount = FeeSupport.money(in.amountPaise(), "amount");
    String mode = FeeSupport.mode(in.mode());
    String reference = FeeSupport.opt(in.reference(), 80, "Reference");
    if (reference == null && !"CASH".equals(mode)) {
      throw ApiException.badRequest(
          "missing_reference", "Enter the cheque number or transaction reference.");
    }
    String note = FeeSupport.opt(in.note(), 200, "Note");
    LocalDate today = FeeSupport.today();
    LocalDate paidOn = in.paidOn() == null ? today : in.paidOn();
    if (paidOn.isAfter(today) || paidOn.isBefore(today.minusDays(BACKDATE_DAYS))) {
      throw ApiException.badRequest(
          "invalid_date", "The payment date must be within the last " + BACKDATE_DAYS + " days.");
    }
    boolean waive = Boolean.TRUE.equals(in.waiveLateFee());
    if (waive && !mayWaive) {
      throw ApiException.forbidden();
    }
    support.pupil(in.studentId());
    UUID paymentId =
        tx.execute(t -> {
          // Lock first: concurrent collections for one student run one after the other.
          List<Due> open =
              jdbc.sql(
                      "select id, head_id, late_of, kind, label, due_date, amount_paise - concession_paise - paid_paise, academic_year"
                          + " from fee_charge where student_id = ? and not cancelled order by due_date, created_at, id for update")
                  .param(in.studentId())
                  .query((rs, i) ->
                      new Due(
                          rs.getObject(1, UUID.class),
                          rs.getObject(2, UUID.class),
                          rs.getObject(3, UUID.class),
                          rs.getString(4),
                          rs.getString(5),
                          rs.getObject(6, LocalDate.class),
                          rs.getLong(7),
                          rs.getString(8)))
                  .list();
          var repeat =
              jdbc.sql("select id from fee_payment where request_id = ?")
                  .param(in.requestId())
                  .query(UUID.class)
                  .optional();
          if (repeat.isPresent()) {
            return repeat.get();
          }
          Set<UUID> chosen = new HashSet<>(in.chargeIds());
          List<Due> selected =
              open.stream().filter(d -> chosen.contains(d.id()) && d.balance() > 0).toList();
          if (selected.size() != chosen.size()) {
            throw ApiException.conflict(
                "changed",
                "One of these fees is already paid or was removed. Reload and try again.");
          }
          List<FeeMath.Open> order = payable(in.studentId(), selected, open, paidOn, waive);
          long total = order.stream().mapToLong(FeeMath.Open::balance).sum();
          if (amount > total) {
            throw ApiException.badRequest(
                "too_much", "Only " + FeeMath.rupees(total) + " is due on the fees chosen.");
          }
          Map<UUID, Long> parts = FeeMath.allocate(order, amount);
          support.ensureSettings();
          String receiptNo =
              jdbc.sql(
                      "update fee_settings set next_receipt_no = next_receipt_no + 1 returning receipt_prefix"
                          + " || lpad((next_receipt_no - 1)::text, greatest(5, length((next_receipt_no - 1)::text)), '0')")
                  .query(String.class)
                  .single();
          UUID id =
              jdbc.sql(
                      "insert into fee_payment (organization_id, receipt_no, student_id, academic_year, paid_on, mode, reference, amount_paise, note, collected_by, request_id)"
                          + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                  .params(
                      TenantContext.requireOrganizationId(),
                      receiptNo,
                      in.studentId(),
                      support.year(),
                      paidOn,
                      mode,
                      reference,
                      amount,
                      note,
                      TenantContext.userId().orElse(null),
                      in.requestId())
                  .query(UUID.class)
                  .single();
          parts.forEach((charge, part) -> {
            jdbc.sql(
                    "insert into fee_allocation (organization_id, payment_id, charge_id, amount_paise) values (?, ?, ?, ?)")
                .params(TenantContext.requireOrganizationId(), id, charge, part)
                .update();
            jdbc.sql("update fee_charge set paid_paise = paid_paise + ? where id = ?")
                .params(part, charge)
                .update();
          });
          // Late fees raised by this payment are withdrawn again if the receipt is cancelled.
          jdbc.sql(
                  "update fee_charge set source_payment_id = ? where student_id = ? and kind = 'LATE' and source_payment_id is null and not cancelled and created_at = now()")
              .params(id, in.studentId())
              .update();
          audit.record(
              "fees.collected",
              "fee_payment",
              id.toString(),
              null,
              Map.of("receipt", receiptNo, "paise", amount, "mode", mode));
          return id;
        });
    return receipt(paymentId);
  }

  /**
   * What the chosen fees cost on that day, in the order money is applied: each fee followed by its
   * late fee, raising the late fee now if one is due and not waived.
   */
  private List<FeeMath.Open> payable(
      UUID studentId, List<Due> selected, List<Due> open, LocalDate paidOn, boolean waive) {
    FeeSupport.Settings s = support.settings();
    boolean lateOn = support.has("late_fees");
    Set<UUID> waived = support.waivedLateFees(studentId);
    Map<UUID, Long> order = new LinkedHashMap<>();
    for (Due d : selected) {
      order.put(d.id(), d.balance());
      if ("LATE".equals(d.kind())) {
        continue;
      }
      Due existing = open.stream().filter(o -> d.id().equals(o.lateOf())).findFirst().orElse(null);
      if (existing != null) {
        if (existing.balance() > 0) {
          order.put(existing.id(), existing.balance());
        }
        continue;
      }
      long fee =
          !lateOn || waive || waived.contains(d.id())
              ? 0
              : FeeMath.lateFee(
                  s.lateFeeType(),
                  s.lateFeePaise(),
                  s.lateFeeCapPaise(),
                  s.graceDays(),
                  d.due(),
                  paidOn);
      if (fee > 0) {
        String label = "Late fee: " + d.label();
        UUID lateId =
            jdbc.sql(
                    "insert into fee_charge (organization_id, student_id, academic_year, head_id, late_of, kind, label, due_date, amount_paise)"
                        + " values (?, ?, ?, ?, ?, 'LATE', ?, ?, ?) returning id")
                .params(
                    TenantContext.requireOrganizationId(),
                    studentId,
                    d.year(),
                    d.headId(),
                    d.id(),
                    label.length() > 120 ? label.substring(0, 120) : label,
                    paidOn,
                    fee)
                .query(UUID.class)
                .single();
        order.put(lateId, fee);
      }
    }
    return order.entrySet().stream().map(e -> new FeeMath.Open(e.getKey(), e.getValue())).toList();
  }

  // ------------------------------------------------------------------ receipts

  public Receipt receipt(UUID id) {
    support.requireModule();
    record Row(Receipt r, UUID collector) {}
    Row row =
        jdbc.sql("select p.* from fee_payment p where p.id = ?")
            .param(id)
            .query((rs, i) -> {
              UUID student = rs.getObject("student_id", UUID.class);
              return new Row(
                  new Receipt(
                      id,
                      rs.getString("receipt_no"),
                      student,
                      null,
                      null,
                      null,
                      rs.getObject("paid_on", LocalDate.class),
                      rs.getString("mode"),
                      rs.getString("reference"),
                      rs.getLong("amount_paise"),
                      0,
                      rs.getString("note"),
                      null,
                      rs.getString("status"),
                      rs.getString("cancel_reason"),
                      null,
                      null,
                      0,
                      List.of()),
                  rs.getObject("collected_by", UUID.class));
            })
            .optional()
            .orElseThrow(() -> ApiException.notFound("Receipt"));
    Receipt r = row.r();
    FeeSupport.Pupil p = support.pupil(r.studentId());
    List<ReceiptLine> lines =
        jdbc.sql(
                "select h.name, c.label, a.amount_paise from fee_allocation a join fee_charge c on c.id = a.charge_id join fee_head h on h.id = c.head_id"
                    + " where a.payment_id = ? order by c.due_date, c.created_at")
            .param(id)
            .query((rs, i) -> new ReceiptLine(rs.getString(1), rs.getString(2), rs.getLong(3)))
            .list();
    long refunded =
        jdbc.sql(
                "select coalesce(sum(amount_paise), 0) from fee_refund where payment_id = ? and status = 'PAID'")
            .param(id)
            .query(Long.class)
            .single();
    long balance =
        jdbc.sql(
                "select coalesce(sum(amount_paise - concession_paise - paid_paise), 0) from fee_charge where student_id = ? and not cancelled")
            .param(r.studentId())
            .query(Long.class)
            .single();
    String collector =
        row.collector() == null
            ? null
            : support.staffNames(List.of(row.collector())).get(row.collector());
    return new Receipt(
        r.id(),
        r.receiptNo(),
        r.studentId(),
        p.name(),
        p.admissionNo(),
        p.classLabel(),
        r.paidOn(),
        r.mode(),
        r.reference(),
        r.amountPaise(),
        refunded,
        r.note(),
        collector,
        r.status(),
        r.cancelReason(),
        support.schoolName(),
        support.settings().receiptNote(),
        balance,
        lines);
  }

  /** Receipts matching the condition, newest first. */
  List<Receipt> receiptsWhere(String where, Object... params) {
    return jdbc
        .sql(
            "select id from fee_payment p where "
                + where
                + " order by p.paid_on desc, p.created_at desc limit 500")
        .params(params)
        .query(UUID.class)
        .list()
        .stream()
        .map(this::receipt)
        .toList();
  }

  public List<Receipt> studentReceipts(UUID studentId) {
    support.requireModule();
    return receiptsWhere("p.student_id = ?", studentId);
  }

  /** Cancels a wrong receipt: the money is no longer counted and the fees become due again. */
  public Receipt cancel(UUID id, String reason) {
    support.requireModule();
    String why = FeeSupport.req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      record Row(UUID student, String status, String no) {}
      Row r =
          jdbc.sql("select student_id, status, receipt_no from fee_payment where id = ? for update")
              .param(id)
              .query(
                  (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
              .optional()
              .orElseThrow(() -> ApiException.notFound("Receipt"));
      if (!"VALID".equals(r.status())) {
        throw ApiException.conflict("cancelled", "This receipt is already cancelled.");
      }
      long refunds =
          jdbc.sql("select count(*) from fee_refund where payment_id = ? and status <> 'REJECTED'")
              .param(id)
              .query(Long.class)
              .single();
      if (refunds > 0) {
        throw ApiException.conflict(
            "has_refund", "This receipt has a refund, so it can't be cancelled.");
      }
      jdbc.sql("select id from fee_charge where student_id = ? for update")
          .param(r.student())
          .query(UUID.class)
          .list();
      jdbc.sql(
              "update fee_charge c set paid_paise = c.paid_paise - a.amount_paise from fee_allocation a where a.charge_id = c.id and a.payment_id = ?")
          .param(id)
          .update();
      jdbc.sql(
              "update fee_charge set cancelled = true, cancel_reason = ? where source_payment_id = ? and paid_paise = 0")
          .params("Receipt " + r.no() + " cancelled", id)
          .update();
      jdbc.sql(
              "update fee_payment set status = 'CANCELLED', cancel_reason = ?, cancelled_by = ?, cancelled_at = now() where id = ?")
          .params(why, TenantContext.userId().orElse(null), id)
          .update();
      fees.recompute(r.student(), support.year());
      audit.record(
          "fees.receipt_cancelled", "fee_payment", id.toString(), null, Map.of("reason", why));
    });
    return receipt(id);
  }

  // ------------------------------------------------------------------ parent portal

  /** What a family sees for one child: unpaid fees, a UPI link and the receipts. */
  public record FamilyView(
      long duePaise,
      long overduePaise,
      String upiLink,
      List<FeeService.Charge> unpaid,
      List<Receipt> receipts) {}

  /** Null when the school's plan has no fees or the child has none yet. */
  public FamilyView familyView(UUID studentId) {
    if (!support.hasModule()) {
      return null;
    }
    FeeService.Ledger l = fees.ledger(studentId);
    if (l.charges().stream().allMatch(FeeService.Charge::cancelled)) {
      return null;
    }
    return new FamilyView(
        l.duePaise(),
        l.overduePaise(),
        l.upiLink(),
        l.charges().stream().filter(c -> c.balancePaise() > 0).toList(),
        receiptsWhere("p.student_id = ? and p.status = 'VALID'", studentId));
  }

  // ------------------------------------------------------------------ refunds

  public List<Refund> refunds(String status) {
    support.require("refunds");
    String st = status == null || status.isBlank() ? null : status.toUpperCase(Locale.ROOT);
    record Row(Refund r, UUID requested, UUID decided) {}
    List<Row> rows =
        jdbc.sql(
                "select f.*, p.receipt_no, s.name student_name from fee_refund f join fee_payment p on p.id = f.payment_id"
                    + " join student s on s.id = p.student_id where (?::text is null or f.status = ?) order by f.created_at desc limit 200")
            .params(st, st)
            .query((rs, i) ->
                new Row(
                    new Refund(
                        rs.getObject("id", UUID.class),
                        rs.getObject("payment_id", UUID.class),
                        rs.getString("receipt_no"),
                        rs.getString("student_name"),
                        rs.getLong("amount_paise"),
                        rs.getString("reason"),
                        rs.getString("status"),
                        rs.getString("credit_note_no"),
                        rs.getString("mode"),
                        rs.getString("reference"),
                        rs.getObject("paid_on", LocalDate.class),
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
        .map(x -> {
          Refund r = x.r();
          return new Refund(
              r.id(),
              r.paymentId(),
              r.receiptNo(),
              r.studentName(),
              r.amountPaise(),
              r.reason(),
              r.status(),
              r.creditNoteNo(),
              r.mode(),
              r.reference(),
              r.paidOn(),
              x.requested() == null ? null : names.get(x.requested()),
              x.decided() == null ? null : names.get(x.decided()));
        })
        .toList();
  }

  public List<Refund> requestRefund(UUID paymentId, Long amountPaise, String reason) {
    support.require("refunds");
    long amount = FeeSupport.money(amountPaise, "refund amount");
    String why = FeeSupport.req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      record Row(long amount, String status) {}
      Row p =
          jdbc.sql("select amount_paise, status from fee_payment where id = ? for update")
              .param(paymentId)
              .query((rs, i) -> new Row(rs.getLong(1), rs.getString(2)))
              .optional()
              .orElseThrow(() -> ApiException.notFound("Receipt"));
      if (!"VALID".equals(p.status())) {
        throw ApiException.conflict("cancelled", "A cancelled receipt can't be refunded.");
      }
      long already =
          jdbc.sql(
                  "select coalesce(sum(amount_paise), 0) from fee_refund where payment_id = ? and status <> 'REJECTED'")
              .param(paymentId)
              .query(Long.class)
              .single();
      if (amount > p.amount() - already) {
        throw ApiException.badRequest(
            "too_much",
            "At most "
                + FeeMath.rupees(p.amount() - already)
                + " can be refunded on this receipt.");
      }
      jdbc.sql(
              "insert into fee_refund (organization_id, payment_id, amount_paise, reason, requested_by) values (?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              paymentId,
              amount,
              why,
              TenantContext.userId().orElse(null))
          .update();
      audit.record(
          "fees.refund_requested",
          "fee_payment",
          paymentId.toString(),
          null,
          Map.of("paise", amount));
    });
    return refunds(null);
  }

  public List<Refund> decideRefund(UUID id, String decision) {
    support.require("refunds");
    String d = decision == null ? "" : decision.toUpperCase(Locale.ROOT);
    if (!Set.of("APPROVED", "REJECTED").contains(d)) {
      throw ApiException.badRequest("invalid_decision", "Choose approve or reject.");
    }
    int n =
        jdbc.sql(
                "update fee_refund set status = ?, decided_by = ?, decided_at = now() where id = ? and status = 'REQUESTED'")
            .params(d, TenantContext.userId().orElse(null), id)
            .update();
    if (n == 0) {
      throw ApiException.conflict("already_decided", "This refund was already decided.");
    }
    audit.record(
        "fees.refund_" + d.toLowerCase(Locale.ROOT), "fee_refund", id.toString(), null, null);
    return refunds(null);
  }

  /** Records that an approved refund has been paid out; the refunded fees become due again. */
  public List<Refund> payRefund(UUID id, RefundPayment in) {
    support.require("refunds");
    String mode = FeeSupport.mode(in.mode());
    String reference = FeeSupport.opt(in.reference(), 80, "Reference");
    if (reference == null && !"CASH".equals(mode)) {
      throw ApiException.badRequest(
          "missing_reference", "Enter the cheque number or transaction reference.");
    }
    LocalDate today = FeeSupport.today();
    LocalDate paidOn = in.paidOn() == null ? today : in.paidOn();
    if (paidOn.isAfter(today) || paidOn.isBefore(today.minusDays(BACKDATE_DAYS))) {
      throw ApiException.badRequest("invalid_date", "Check the date the refund was paid.");
    }
    tx.executeWithoutResult(t -> {
      record Row(UUID payment, long amount, UUID student) {}
      Row f =
          jdbc.sql(
                  "select f.payment_id, f.amount_paise, p.student_id from fee_refund f join fee_payment p on p.id = f.payment_id"
                      + " where f.id = ? and f.status = 'APPROVED' for update")
              .param(id)
              .query((rs, i) ->
                  new Row(rs.getObject(1, UUID.class), rs.getLong(2), rs.getObject(3, UUID.class)))
              .optional()
              .orElseThrow(() ->
                  ApiException.conflict("not_approved", "Only an approved refund can be paid."));
      jdbc.sql("select id from fee_charge where student_id = ? for update")
          .param(f.student())
          .query(UUID.class)
          .list();
      record Part(UUID charge, long free) {}
      // The latest fees are reopened first.
      List<Part> parts =
          jdbc.sql(
                  "select a.charge_id, a.amount_paise - a.refunded_paise from fee_allocation a join fee_charge c on c.id = a.charge_id"
                      + " where a.payment_id = ? order by c.due_date desc, c.created_at desc")
              .param(f.payment())
              .query((rs, i) -> new Part(rs.getObject(1, UUID.class), rs.getLong(2)))
              .list();
      long left = f.amount();
      for (Part p : parts) {
        long take = Math.min(left, p.free());
        if (take > 0) {
          jdbc.sql(
                  "update fee_allocation set refunded_paise = refunded_paise + ? where payment_id = ? and charge_id = ?")
              .params(take, f.payment(), p.charge())
              .update();
          jdbc.sql("update fee_charge set paid_paise = paid_paise - ? where id = ?")
              .params(take, p.charge())
              .update();
          left -= take;
        }
      }
      support.ensureSettings();
      String note =
          jdbc.sql(
                  "update fee_settings set next_credit_no = next_credit_no + 1 returning 'CN-'"
                      + " || lpad((next_credit_no - 1)::text, greatest(5, length((next_credit_no - 1)::text)), '0')")
              .query(String.class)
              .single();
      jdbc.sql(
              "update fee_refund set status = 'PAID', mode = ?, reference = ?, paid_on = ?, paid_by = ?, credit_note_no = ? where id = ?")
          .params(mode, reference, paidOn, TenantContext.userId().orElse(null), note, id)
          .update();
      fees.recompute(f.student(), support.year());
      audit.record(
          "fees.refund_paid", "fee_refund", id.toString(), null, Map.of("creditNote", note));
    });
    return refunds(null);
  }

  // ------------------------------------------------------------------ cashier closing

  /** The signed-in cashier's cash for a day: what should be in the drawer. */
  public Closing closing(LocalDate date) {
    support.require("cashier_closing");
    UUID me = TenantContext.userId().orElseThrow(ApiException::forbidden);
    LocalDate day = date == null ? FeeSupport.today() : date;
    long received =
        jdbc.sql(
                "select coalesce(sum(amount_paise), 0) from fee_payment where collected_by = ? and paid_on = ? and mode = 'CASH' and status = 'VALID'")
            .params(me, day)
            .query(Long.class)
            .single();
    long refunded =
        jdbc.sql(
                "select coalesce(sum(amount_paise), 0) from fee_refund where paid_by = ? and paid_on = ? and mode = 'CASH' and status = 'PAID'")
            .params(me, day)
            .query(Long.class)
            .single();
    String cashier = support.staffNames(List.of(me)).get(me);
    return jdbc.sql(
            "select expected_paise, counted_paise, note from fee_closing where cashier_id = ? and closing_date = ?")
        .params(me, day)
        .query((rs, i) ->
            new Closing(
                day,
                received,
                refunded,
                rs.getLong(1),
                rs.getLong(2),
                rs.getString(3),
                true,
                cashier))
        .optional()
        .orElse(
            new Closing(day, received, refunded, received - refunded, null, null, false, cashier));
  }

  public Closing close(LocalDate date, Long countedPaise, String note) {
    support.require("cashier_closing");
    LocalDate day = date == null ? FeeSupport.today() : date;
    if (day.isAfter(FeeSupport.today())) {
      throw ApiException.badRequest("invalid_date", "A future day can't be closed.");
    }
    if (countedPaise == null || countedPaise < 0 || countedPaise > 10_000_000_000L) {
      throw ApiException.badRequest("invalid_amount", "Enter the cash counted.");
    }
    Closing c = closing(day);
    if (c.closed()) {
      throw ApiException.conflict("closed", "This day is already closed.");
    }
    String why = FeeSupport.opt(note, 300, "Note");
    if (countedPaise != c.expectedPaise() && why == null) {
      throw ApiException.badRequest(
          "explain", "The cash doesn't match. Add a note explaining the difference.");
    }
    jdbc.sql(
            "insert into fee_closing (organization_id, cashier_id, closing_date, expected_paise, counted_paise, note) values (?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            TenantContext.userId().orElseThrow(ApiException::forbidden),
            day,
            c.expectedPaise(),
            countedPaise,
            why)
        .update();
    audit.record(
        "fees.day_closed",
        "fee_closing",
        day.toString(),
        null,
        Map.of("expected", c.expectedPaise(), "counted", countedPaise));
    return closing(day);
  }
}
