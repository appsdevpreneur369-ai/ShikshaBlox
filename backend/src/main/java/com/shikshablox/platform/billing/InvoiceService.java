package com.shikshablox.platform.billing;

import static com.shikshablox.platform.shared.Inputs.need;
import static com.shikshablox.platform.shared.Inputs.opt;
import static com.shikshablox.platform.shared.Inputs.req;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.billing.SubscriptionService.Account;
import com.shikshablox.platform.billing.SubscriptionService.Subscription;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Our GST tax invoices to schools and the payments received against them. An issued invoice is
 * never changed; it can only be cancelled with a reason (the database enforces this).
 */
@Service
public class InvoiceService {

  private static final Set<String> METHODS =
      Set.of("UPI", "BANK_TRANSFER", "CHEQUE", "CASH", "CARD", "OTHER");
  private static final Pattern PAN = Pattern.compile("^[A-Z]{5}[0-9]{4}[A-Z]$");
  private static final Pattern SAC = Pattern.compile("^[0-9]{4,8}$");
  private static final Pattern PREFIX = Pattern.compile("^[A-Z0-9]{1,5}$");
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

  public record Seller(
      String legalName,
      String tradeName,
      String gstin,
      String pan,
      String stateCode,
      String stateName,
      String address,
      String email,
      String phone,
      String sacCode,
      int gstRateBp,
      String invoicePrefix,
      String paymentTerms,
      String bankDetails,
      List<String> missing) {}

  public record SellerInput(
      String legalName,
      String tradeName,
      String gstin,
      String pan,
      String stateCode,
      String address,
      String email,
      String phone,
      String sacCode,
      Integer gstRateBp,
      String invoicePrefix,
      String paymentTerms,
      String bankDetails) {}

  public record LineInput(
      String description,
      String sacCode,
      LocalDate periodFrom,
      LocalDate periodTo,
      Long taxablePaise,
      Boolean planPeriod) {}

  public record InvoiceInput(
      UUID requestId,
      UUID organizationId,
      UUID subscriptionId,
      LocalDate issuedOn,
      LocalDate dueOn,
      String notes,
      List<LineInput> lines) {}

  public record Line(
      int lineNo,
      String description,
      String sacCode,
      LocalDate periodFrom,
      LocalDate periodTo,
      long taxablePaise,
      boolean planPeriod) {}

  public record Payment(
      UUID id,
      LocalDate receivedOn,
      long amountPaise,
      long tdsPaise,
      String method,
      String reference,
      String status,
      String voidReason,
      Instant createdAt) {}

  public record Invoice(
      UUID id,
      UUID organizationId,
      UUID subscriptionId,
      String invoiceNo,
      String financialYear,
      LocalDate issuedOn,
      LocalDate dueOn,
      Map<String, Object> seller,
      Map<String, Object> buyer,
      String placeOfSupply,
      String placeOfSupplyName,
      boolean intraState,
      int gstRateBp,
      long taxablePaise,
      long cgstPaise,
      long sgstPaise,
      long igstPaise,
      long totalPaise,
      String totalInWords,
      long receivedPaise,
      long balancePaise,
      String status,
      String cancelReason,
      String notes,
      List<Line> lines,
      List<Payment> payments) {}

  /** A proposed invoice for the next unbilled period of a term. */
  public record Draft(UUID subscriptionId, List<LineInput> lines, String message) {}

  public record PaymentInput(
      UUID requestId,
      LocalDate receivedOn,
      Long amountPaise,
      Long tdsPaise,
      String method,
      String reference) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final ObjectMapper json;
  private final SubscriptionService subscriptions;
  private final AuditService audit;

  InvoiceService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      ObjectMapper json,
      SubscriptionService subscriptions,
      AuditService audit) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.json = json;
    this.subscriptions = subscriptions;
    this.audit = audit;
  }

  // ------------------------------------------------------------------------------- seller

  public Seller seller() {
    return TenantContext.callAsSystem("billing seller", this::readSeller);
  }

  private Seller readSeller() {
    return jdbc.sql("select * from billing_seller where id = 1")
        .query((rs, i) -> {
          Seller s =
              new Seller(
                  rs.getString("legal_name"),
                  rs.getString("trade_name"),
                  rs.getString("gstin"),
                  rs.getString("pan"),
                  rs.getString("state_code"),
                  GstRules.stateName(rs.getString("state_code")),
                  rs.getString("address"),
                  rs.getString("email"),
                  rs.getString("phone"),
                  rs.getString("sac_code"),
                  rs.getInt("gst_rate_bp"),
                  rs.getString("invoice_prefix"),
                  rs.getString("payment_terms"),
                  rs.getString("bank_details"),
                  List.of());
          return withMissing(s);
        })
        .single();
  }

  private static Seller withMissing(Seller s) {
    List<String> missing = new ArrayList<>();
    if (s.legalName() == null) missing.add("Legal name");
    if (s.gstin() == null) missing.add("GSTIN");
    if (s.stateCode() == null) missing.add("State");
    if (s.address() == null) missing.add("Address");
    if (s.sacCode() == null) missing.add("SAC code");
    return new Seller(
        s.legalName(),
        s.tradeName(),
        s.gstin(),
        s.pan(),
        s.stateCode(),
        s.stateName(),
        s.address(),
        s.email(),
        s.phone(),
        s.sacCode(),
        s.gstRateBp(),
        s.invoicePrefix(),
        s.paymentTerms(),
        s.bankDetails(),
        List.copyOf(missing));
  }

  public Seller saveSeller(SellerInput in) {
    need(in, "Details");
    String state = opt(in.stateCode(), 2, "State");
    if (state != null && !GstRules.STATES.containsKey(state)) {
      throw ApiException.badRequest("invalid_state", "Choose your registered state.");
    }
    String gstin = GstRules.normaliseGstin(in.gstin());
    if (gstin != null) {
      if (!GstRules.validGstin(gstin)) {
        throw ApiException.badRequest(
            "invalid_gstin", "That GSTIN is not valid. Check it on the GST portal.");
      }
      if (state != null && !gstin.startsWith(state)) {
        throw ApiException.badRequest(
            "gstin_state", "The GSTIN belongs to another state than the one chosen.");
      }
      if (state == null) {
        state = gstin.substring(0, 2);
      }
    }
    String pan = opt(in.pan(), 10, "PAN");
    pan = pan == null ? null : pan.toUpperCase(Locale.ROOT);
    if (pan != null && !PAN.matcher(pan).matches()) {
      throw ApiException.badRequest("invalid_pan", "Check the PAN (for example ABCDE1234F).");
    }
    if (pan != null && gstin != null && !gstin.substring(2, 12).equals(pan)) {
      throw ApiException.badRequest("pan_gstin", "The PAN does not match the GSTIN.");
    }
    String sac = opt(in.sacCode(), 8, "SAC code");
    if (sac != null && !SAC.matcher(sac).matches()) {
      throw ApiException.badRequest("invalid_sac", "The SAC code has 4 to 8 digits.");
    }
    int rate = in.gstRateBp() == null ? 1800 : Inputs.between(in.gstRateBp(), 0, 2800, "GST rate");
    String prefix =
        in.invoicePrefix() == null || in.invoicePrefix().isBlank()
            ? "SB"
            : in.invoicePrefix().trim().toUpperCase(Locale.ROOT);
    if (!PREFIX.matcher(prefix).matches()) {
      throw ApiException.badRequest(
          "invalid_prefix", "The invoice prefix has 1 to 5 letters or digits.");
    }
    String legal = opt(in.legalName(), 200, "Legal name");
    String address = opt(in.address(), 500, "Address");
    String finalState = state;
    String finalPan = pan;
    TenantContext.runAsSystem(
        "save billing seller",
        () ->
            tx.executeWithoutResult(s -> {
              Seller before = readSeller();
              jdbc.sql(
                      "update billing_seller set legal_name = ?, trade_name = ?, gstin = ?, pan = ?, state_code = ?,"
                          + " address = ?, email = ?, phone = ?, sac_code = ?, gst_rate_bp = ?, invoice_prefix = ?,"
                          + " payment_terms = ?, bank_details = ?, updated_at = now() where id = 1")
                  .params(
                      legal,
                      opt(in.tradeName(), 200, "Trade name"),
                      gstin,
                      finalPan,
                      finalState,
                      address,
                      opt(in.email(), 200, "Email"),
                      opt(in.phone(), 30, "Phone"),
                      sac,
                      rate,
                      prefix,
                      opt(in.paymentTerms(), 500, "Payment terms"),
                      opt(in.bankDetails(), 500, "Bank details"))
                  .update();
              audit.recordFor(
                  null, "billing.seller_saved", "billing_seller", "1", before, readSeller());
            }));
    return seller();
  }

  // ------------------------------------------------------------------------------- invoices

  /** Proposes lines for the next unbilled period of a term (and the onboarding fee, first time). */
  public Draft draft(UUID subscriptionId) {
    return TenantContext.callAsSystem(
        "draft invoice",
        () -> {
          Subscription s = subscriptions.subscription(subscriptionId);
          if (!"ACTIVE".equals(s.status())) {
            return new Draft(subscriptionId, List.of(), "This term was cancelled.");
          }
          String sac = readSeller().sacCode();
          LocalDate billedTo = subscriptions.lastBilledTo(subscriptionId);
          List<LineInput> lines = new ArrayList<>();
          Optional<LocalDate[]> next =
              TermRules.nextPeriod(s.startsOn(), s.endsOn(), s.billingCycle(), billedTo);
          if (next.isPresent() && s.pricePaise() > 0) {
            LocalDate[] p = next.get();
            lines.add(
                new LineInput(
                    "ShikshaBlox "
                        + s.planName()
                        + " plan subscription, "
                        + DAY.format(p[0])
                        + " to "
                        + DAY.format(p[1])
                        + (s.discountNote() == null ? "" : " (" + s.discountNote() + ")"),
                    sac,
                    p[0],
                    p[1],
                    s.pricePaise(),
                    true));
          }
          boolean anyInvoice =
              jdbc.sql(
                      "select exists(select 1 from tax_invoice where subscription_id = ? and status = 'ISSUED')")
                  .param(subscriptionId)
                  .query(Boolean.class)
                  .single();
          if (!anyInvoice && s.onboardingFeePaise() > 0) {
            lines.add(
                new LineInput(
                    "ShikshaBlox onboarding and set-up",
                    sac,
                    null,
                    null,
                    s.onboardingFeePaise(),
                    false));
          }
          String message =
              lines.isEmpty()
                  ? (next.isEmpty()
                      ? "The whole term is already invoiced."
                      : "Nothing to invoice: the price is zero.")
                  : null;
          return new Draft(subscriptionId, lines, message);
        });
  }

  /** Issues a tax invoice with the next number of its financial year. */
  public Invoice issue(InvoiceInput in) {
    need(in, "Invoice");
    UUID requestId = need(in.requestId(), "Request id");
    UUID org = need(in.organizationId(), "School");
    LocalDate today = Inputs.today();
    LocalDate issuedOn = in.issuedOn() == null ? today : in.issuedOn();
    if (issuedOn.isAfter(today)) {
      throw ApiException.badRequest("future_date", "An invoice cannot be dated in the future.");
    }
    if (in.dueOn() != null && in.dueOn().isBefore(issuedOn)) {
      throw ApiException.badRequest("invalid_due", "The due date is before the invoice date.");
    }
    if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > 20) {
      throw ApiException.badRequest("invalid_lines", "Add 1 to 20 lines.");
    }
    String notes = opt(in.notes(), 500, "Notes");
    Optional<UUID> already = byRequest(requestId);
    if (already.isPresent()) {
      return invoice(already.get());
    }
    UUID id;
    try {
      id =
          TenantContext.callAsSystem(
              "issue tax invoice",
              () -> tx.execute(s -> insertInvoice(in, requestId, org, issuedOn, notes)));
    } catch (DuplicateKeyException e) {
      // The same request arrived twice at once: return the invoice the first one issued.
      return invoice(byRequest(requestId).orElseThrow(() -> e));
    }
    return invoice(id);
  }

  private UUID insertInvoice(
      InvoiceInput in, UUID requestId, UUID org, LocalDate issuedOn, String notes) {
    Seller seller = readSeller();
    if (!seller.missing().isEmpty()) {
      throw ApiException.conflict(
          "seller_incomplete",
          "Fill in your billing settings first: " + String.join(", ", seller.missing()) + ".");
    }
    Account buyer =
        subscriptions
            .readAccount(org)
            .orElseThrow(() ->
                ApiException.conflict(
                    "no_account", "Add the school's billing details before invoicing."));
    Subscription sub = null;
    if (in.subscriptionId() != null) {
      sub = subscriptions.subscription(in.subscriptionId());
      if (!sub.organizationId().equals(org)) {
        throw ApiException.badRequest("wrong_school", "That term belongs to another school.");
      }
      if (!"ACTIVE".equals(sub.status())) {
        throw ApiException.conflict("cancelled", "That term was cancelled.");
      }
    }
    jdbc.sql("select pg_advisory_xact_lock(hashtext(?))").param("billing:" + org).query(rs -> {});

    List<Line> lines = new ArrayList<>();
    int n = 0;
    for (LineInput l : in.lines()) {
      n++;
      String description = req(l.description(), 300, "Line " + n + " description");
      if (description.length() < 2) {
        throw ApiException.badRequest("invalid_line", "Describe line " + n + ".");
      }
      String sac =
          l.sacCode() == null || l.sacCode().isBlank() ? seller.sacCode() : l.sacCode().trim();
      if (!SAC.matcher(sac).matches()) {
        throw ApiException.badRequest(
            "invalid_sac", "Line " + n + ": the SAC code has 4 to 8 digits.");
      }
      long amount = Inputs.paise(l.taxablePaise(), "line " + n);
      if (amount <= 0) {
        throw ApiException.badRequest("invalid_amount", "Line " + n + " needs an amount.");
      }
      boolean planPeriod = Boolean.TRUE.equals(l.planPeriod());
      if ((l.periodFrom() == null) != (l.periodTo() == null)) {
        throw ApiException.badRequest(
            "invalid_period", "Line " + n + ": give both period dates or neither.");
      }
      if (l.periodFrom() != null && l.periodTo().isBefore(l.periodFrom())) {
        throw ApiException.badRequest(
            "invalid_period", "Line " + n + ": the period ends before it starts.");
      }
      if (planPeriod) {
        if (sub == null || l.periodFrom() == null) {
          throw ApiException.badRequest(
              "invalid_period", "Line " + n + ": a plan period needs the term and its dates.");
        }
        if (l.periodFrom().isBefore(sub.startsOn()) || l.periodTo().isAfter(sub.endsOn())) {
          throw ApiException.badRequest(
              "outside_term",
              "Line "
                  + n
                  + ": the period is outside the term "
                  + sub.startsOn()
                  + " to "
                  + sub.endsOn()
                  + ".");
        }
        refuseBilledTwice(sub.id(), l.periodFrom(), l.periodTo(), n);
      }
      lines.add(new Line(n, description, sac, l.periodFrom(), l.periodTo(), amount, planPeriod));
    }

    String fy = GstRules.financialYear(issuedOn);
    LocalDate lastDate =
        jdbc.sql("select max(issued_on) from tax_invoice where financial_year = ?")
            .param(fy)
            .query(LocalDate.class)
            .optional()
            .orElse(null);
    if (lastDate != null && issuedOn.isBefore(lastDate)) {
      throw ApiException.badRequest(
          "date_order",
          "Invoice " + fy + " numbers run in date order: the last one is dated " + lastDate + ".");
    }
    long taxable = lines.stream().mapToLong(Line::taxablePaise).sum();
    boolean intra = seller.stateCode().equals(buyer.stateCode());
    GstRules.Tax tax = GstRules.tax(taxable, seller.gstRateBp(), intra);
    int seq =
        jdbc.sql(
                "insert into tax_invoice_counter (financial_year, last_seq) values (?, 1)"
                    + " on conflict (financial_year) do update set last_seq = tax_invoice_counter.last_seq + 1"
                    + " returning last_seq")
            .param(fy)
            .query(Integer.class)
            .single();
    String number = GstRules.invoiceNo(seller.invoicePrefix(), fy, seq);

    Map<String, Object> sellerSnap = new LinkedHashMap<>();
    sellerSnap.put("legalName", seller.legalName());
    sellerSnap.put("tradeName", seller.tradeName());
    sellerSnap.put("gstin", seller.gstin());
    sellerSnap.put("pan", seller.pan());
    sellerSnap.put("stateCode", seller.stateCode());
    sellerSnap.put("stateName", seller.stateName());
    sellerSnap.put("address", seller.address());
    sellerSnap.put("email", seller.email());
    sellerSnap.put("phone", seller.phone());
    sellerSnap.put("paymentTerms", seller.paymentTerms());
    sellerSnap.put("bankDetails", seller.bankDetails());
    Map<String, Object> buyerSnap = new LinkedHashMap<>();
    buyerSnap.put("legalName", buyer.legalName());
    buyerSnap.put("gstin", buyer.gstin());
    buyerSnap.put("address", buyer.address());
    buyerSnap.put("pincode", buyer.pincode());
    buyerSnap.put("stateCode", buyer.stateCode());
    buyerSnap.put("stateName", buyer.stateName());
    buyerSnap.put("contactName", buyer.contactName());
    buyerSnap.put("contactEmail", buyer.contactEmail());
    buyerSnap.put("contactPhone", buyer.contactPhone());

    UUID id =
        jdbc.sql(
                "insert into tax_invoice (organization_id, subscription_id, invoice_no, financial_year, seq, issued_on,"
                    + " due_on, seller, buyer, place_of_supply, intra_state, gst_rate_bp, taxable_paise, cgst_paise,"
                    + " sgst_paise, igst_paise, total_paise, notes, request_id, created_by)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
            .params(
                org,
                sub == null ? null : sub.id(),
                number,
                fy,
                seq,
                issuedOn,
                in.dueOn(),
                toJson(sellerSnap),
                toJson(buyerSnap),
                buyer.stateCode(),
                intra,
                seller.gstRateBp(),
                taxable,
                tax.cgst(),
                tax.sgst(),
                tax.igst(),
                taxable + tax.total(),
                notes,
                requestId,
                TenantContext.userId().orElse(null))
            .query(UUID.class)
            .single();
    for (Line l : lines) {
      jdbc.sql(
              "insert into tax_invoice_line (invoice_id, line_no, organization_id, description, sac_code,"
                  + " period_from, period_to, taxable_paise, plan_period) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              id,
              l.lineNo(),
              org,
              l.description(),
              l.sacCode(),
              l.periodFrom(),
              l.periodTo(),
              l.taxablePaise(),
              l.planPeriod())
          .update();
    }
    audit.recordFor(
        org,
        "billing.invoice_issued",
        "tax_invoice",
        id.toString(),
        null,
        Map.of("invoiceNo", number, "totalPaise", taxable + tax.total()));
    return id;
  }

  private void refuseBilledTwice(UUID subscriptionId, LocalDate from, LocalDate to, int n) {
    boolean clash =
        jdbc.sql(
                "select exists(select 1 from tax_invoice_line l join tax_invoice i on i.id = l.invoice_id"
                    + " where i.subscription_id = ? and i.status = 'ISSUED' and l.plan_period"
                    + " and l.period_from <= ? and l.period_to >= ?)")
            .params(subscriptionId, to, from)
            .query(Boolean.class)
            .single();
    if (clash) {
      throw ApiException.conflict(
          "already_invoiced", "Line " + n + ": part of this period is already invoiced.");
    }
  }

  /** Cancels an issued invoice that has no payment against it. The number is kept. */
  public Invoice cancel(UUID id, String reason) {
    String why = req(reason, 300, "Reason");
    TenantContext.runAsSystem(
        "cancel tax invoice",
        () ->
            tx.executeWithoutResult(s -> {
              Map<String, Object> row = lockInvoice(id);
              if (!"ISSUED".equals(row.get("status"))) {
                throw ApiException.conflict("cancelled", "This invoice is already cancelled.");
              }
              if (received(id) > 0) {
                throw ApiException.conflict(
                    "paid", "Payments are recorded against this invoice. Void them first.");
              }
              jdbc.sql(
                      "update tax_invoice set status = 'CANCELLED', cancel_reason = ?, cancelled_at = now() where id = ?")
                  .params(why, id)
                  .update();
              audit.recordFor(
                  (UUID) row.get("organization_id"),
                  "billing.invoice_cancelled",
                  "tax_invoice",
                  id.toString(),
                  null,
                  Map.of("invoiceNo", row.get("invoice_no"), "reason", why));
            }));
    return invoice(id);
  }

  public Invoice recordPayment(UUID invoiceId, PaymentInput in) {
    need(in, "Payment");
    UUID requestId = need(in.requestId(), "Request id");
    LocalDate on = need(in.receivedOn(), "Date received");
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("future_date", "The date received is in the future.");
    }
    long amount = Inputs.paise(in.amountPaise(), "amount");
    long tds = Inputs.paise(in.tdsPaise(), "TDS");
    if (amount <= 0) {
      throw ApiException.badRequest("invalid_amount", "Enter the amount received.");
    }
    String method = Inputs.oneOf(in.method(), METHODS, "payment method");
    String reference = opt(in.reference(), 100, "Reference");
    try {
      TenantContext.runAsSystem(
          "record billing payment",
          () ->
              tx.executeWithoutResult(s -> {
                boolean seen =
                    jdbc.sql("select exists(select 1 from billing_payment where request_id = ?)")
                        .param(requestId)
                        .query(Boolean.class)
                        .single();
                if (seen) {
                  return;
                }
                Map<String, Object> row = lockInvoice(invoiceId);
                if (!"ISSUED".equals(row.get("status"))) {
                  throw ApiException.conflict("cancelled", "This invoice is cancelled.");
                }
                long total = ((Number) row.get("total_paise")).longValue();
                if (received(invoiceId) + amount + tds > total) {
                  throw ApiException.badRequest(
                      "overpaid",
                      "That is more than the balance of "
                          + Inputs.rupees(total - received(invoiceId))
                          + ".");
                }
                jdbc.sql(
                        "insert into billing_payment (organization_id, invoice_id, received_on, amount_paise, tds_paise,"
                            + " method, reference, request_id, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                    .params(
                        row.get("organization_id"),
                        invoiceId,
                        on,
                        amount,
                        tds,
                        method,
                        reference,
                        requestId,
                        TenantContext.userId().orElse(null))
                    .update();
                audit.recordFor(
                    (UUID) row.get("organization_id"),
                    "billing.payment_recorded",
                    "tax_invoice",
                    invoiceId.toString(),
                    null,
                    Map.of("amountPaise", amount, "tdsPaise", tds, "method", method));
              }));
    } catch (DuplicateKeyException e) {
      // Same request twice at once: the first one recorded it.
    }
    return invoice(invoiceId);
  }

  public Invoice voidPayment(UUID paymentId, String reason) {
    String why = req(reason, 300, "Reason");
    UUID invoiceId =
        TenantContext.callAsSystem(
            "void billing payment",
            () ->
                tx.execute(s -> {
                  Map<String, Object> p =
                      jdbc
                          .sql(
                              "select invoice_id, organization_id, status from billing_payment where id = ? for update")
                          .param(paymentId)
                          .query()
                          .listOfRows()
                          .stream()
                          .findFirst()
                          .orElseThrow(() -> ApiException.notFound("Payment"));
                  if (!"RECEIVED".equals(p.get("status"))) {
                    throw ApiException.conflict("void", "This payment is already void.");
                  }
                  jdbc.sql(
                          "update billing_payment set status = 'VOID', void_reason = ? where id = ?")
                      .params(why, paymentId)
                      .update();
                  audit.recordFor(
                      (UUID) p.get("organization_id"),
                      "billing.payment_voided",
                      "billing_payment",
                      paymentId.toString(),
                      null,
                      Map.of("reason", why));
                  return (UUID) p.get("invoice_id");
                }));
    return invoice(invoiceId);
  }

  // ------------------------------------------------------------------------------- reading

  /** One invoice (platform). */
  public Invoice invoice(UUID id) {
    return TenantContext.callAsSystem("read tax invoice", () -> read(id))
        .orElseThrow(() -> ApiException.notFound("Invoice"));
  }

  /** Invoices of a school, or of every school when {@code organizationId} is null (platform). */
  public List<Invoice> invoices(UUID organizationId) {
    return TenantContext.callAsSystem("list tax invoices", () -> readList(organizationId));
  }

  /** The current school's own invoice (row-level security limits it to the school). */
  public Invoice ownInvoice(UUID id) {
    return read(id).orElseThrow(() -> ApiException.notFound("Invoice"));
  }

  /** The current school's own invoices. */
  public List<Invoice> ownInvoices() {
    return readList(TenantContext.requireOrganizationId());
  }

  private List<Invoice> readList(UUID organizationId) {
    List<UUID> ids =
        organizationId == null
            ? jdbc.sql("select id from tax_invoice order by issued_on desc, seq desc limit 500")
                .query(UUID.class)
                .list()
            : jdbc.sql(
                    "select id from tax_invoice where organization_id = ? order by issued_on desc, seq desc")
                .param(organizationId)
                .query(UUID.class)
                .list();
    return ids.stream().map(this::read).flatMap(Optional::stream).toList();
  }

  private Optional<Invoice> read(UUID id) {
    Optional<Map<String, Object>> row =
        jdbc
            .sql(
                "select id, organization_id, subscription_id, invoice_no, financial_year, issued_on, due_on,"
                    + " seller::text as seller, buyer::text as buyer, place_of_supply, intra_state, gst_rate_bp,"
                    + " taxable_paise, cgst_paise, sgst_paise, igst_paise, total_paise, status, cancel_reason, notes"
                    + " from tax_invoice where id = ?")
            .param(id)
            .query()
            .listOfRows()
            .stream()
            .findFirst();
    if (row.isEmpty()) {
      return Optional.empty();
    }
    Map<String, Object> r = row.get();
    List<Line> lines =
        jdbc.sql(
                "select line_no, description, sac_code, period_from, period_to, taxable_paise, plan_period"
                    + " from tax_invoice_line where invoice_id = ? order by line_no")
            .param(id)
            .query((rs, i) ->
                new Line(
                    rs.getInt("line_no"),
                    rs.getString("description"),
                    rs.getString("sac_code"),
                    rs.getObject("period_from", LocalDate.class),
                    rs.getObject("period_to", LocalDate.class),
                    rs.getLong("taxable_paise"),
                    rs.getBoolean("plan_period")))
            .list();
    List<Payment> payments =
        jdbc.sql(
                "select id, received_on, amount_paise, tds_paise, method, reference, status, void_reason, created_at"
                    + " from billing_payment where invoice_id = ? order by received_on, created_at")
            .param(id)
            .query(InvoiceService::mapPayment)
            .list();
    long received =
        payments.stream()
            .filter(p -> "RECEIVED".equals(p.status()))
            .mapToLong(p -> p.amountPaise() + p.tdsPaise())
            .sum();
    long total = ((Number) r.get("total_paise")).longValue();
    String status = (String) r.get("status");
    String pos = (String) r.get("place_of_supply");
    return Optional.of(
        new Invoice(
            id,
            (UUID) r.get("organization_id"),
            (UUID) r.get("subscription_id"),
            (String) r.get("invoice_no"),
            (String) r.get("financial_year"),
            date(r.get("issued_on")),
            date(r.get("due_on")),
            fromJson((String) r.get("seller")),
            fromJson((String) r.get("buyer")),
            pos,
            GstRules.stateName(pos),
            (Boolean) r.get("intra_state"),
            ((Number) r.get("gst_rate_bp")).intValue(),
            ((Number) r.get("taxable_paise")).longValue(),
            ((Number) r.get("cgst_paise")).longValue(),
            ((Number) r.get("sgst_paise")).longValue(),
            ((Number) r.get("igst_paise")).longValue(),
            total,
            GstRules.inWords(total),
            received,
            "ISSUED".equals(status) ? total - received : 0,
            status,
            (String) r.get("cancel_reason"),
            (String) r.get("notes"),
            lines,
            payments));
  }

  private Map<String, Object> lockInvoice(UUID id) {
    return jdbc
        .sql(
            "select organization_id, invoice_no, status, total_paise from tax_invoice where id = ? for update")
        .param(id)
        .query()
        .listOfRows()
        .stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Invoice"));
  }

  private long received(UUID invoiceId) {
    return jdbc.sql(
            "select coalesce(sum(amount_paise + tds_paise), 0) from billing_payment"
                + " where invoice_id = ? and status = 'RECEIVED'")
        .param(invoiceId)
        .query(Long.class)
        .single();
  }

  private Optional<UUID> byRequest(UUID requestId) {
    return TenantContext.callAsSystem(
        "invoice by request",
        () ->
            jdbc.sql("select id from tax_invoice where request_id = ?")
                .param(requestId)
                .query(UUID.class)
                .optional());
  }

  private static LocalDate date(Object o) {
    if (o == null) {
      return null;
    }
    if (o instanceof java.sql.Date d) {
      return d.toLocalDate();
    }
    return (LocalDate) o;
  }

  private static Payment mapPayment(ResultSet rs, int i) throws SQLException {
    return new Payment(
        rs.getObject("id", UUID.class),
        rs.getObject("received_on", LocalDate.class),
        rs.getLong("amount_paise"),
        rs.getLong("tds_paise"),
        rs.getString("method"),
        rs.getString("reference"),
        rs.getString("status"),
        rs.getString("void_reason"),
        rs.getTimestamp("created_at").toInstant());
  }

  private String toJson(Object o) {
    try {
      return json.writeValueAsString(o);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private Map<String, Object> fromJson(String s) {
    try {
      return json.readValue(s, new TypeReference<LinkedHashMap<String, Object>>() {});
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
