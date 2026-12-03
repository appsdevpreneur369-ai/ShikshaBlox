package com.shikshablox.platform.billing;

import static com.shikshablox.platform.shared.Inputs.need;
import static com.shikshablox.platform.shared.Inputs.opt;
import static com.shikshablox.platform.shared.Inputs.paise;
import static com.shikshablox.platform.shared.Inputs.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.billing.TermRules.State;
import com.shikshablox.platform.billing.TermRules.Term;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Schools as our customers: their billing details, the plan terms they have bought (start and end
 * date, price agreed) and keeping each school on the plan its current term gives.
 */
@Service
public class SubscriptionService {

  private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);
  private static final Set<String> CYCLES = Set.of("YEARLY", "MONTHLY");
  private static final Pattern PINCODE = Pattern.compile("^[0-9]{6}$");
  private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

  public record Account(
      UUID organizationId,
      String legalName,
      String address,
      String stateCode,
      String stateName,
      String pincode,
      String gstin,
      String contactName,
      String contactEmail,
      String contactPhone,
      String notes) {}

  public record AccountInput(
      String legalName,
      String address,
      String stateCode,
      String pincode,
      String gstin,
      String contactName,
      String contactEmail,
      String contactPhone,
      String notes) {}

  public record SubscriptionInput(
      String planCode,
      String billingCycle,
      LocalDate startsOn,
      LocalDate endsOn,
      Long listPricePaise,
      Long pricePaise,
      Long onboardingFeePaise,
      String discountNote,
      String notes) {}

  public record Subscription(
      UUID id,
      UUID organizationId,
      String planCode,
      String planName,
      String billingCycle,
      LocalDate startsOn,
      LocalDate endsOn,
      long listPricePaise,
      long pricePaise,
      long onboardingFeePaise,
      String discountNote,
      String notes,
      String status,
      State state,
      long daysLeft,
      String cancelReason,
      Instant createdAt) {}

  public record School(
      UUID organizationId,
      String slug,
      String name,
      String status,
      String plan,
      boolean hasAccount,
      Subscription current,
      Subscription next,
      long outstandingPaise) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final OrganizationService organizations;
  private final EntitlementService entitlements;
  private final AuditService audit;

  SubscriptionService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      OrganizationService organizations,
      EntitlementService entitlements,
      AuditService audit) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.audit = audit;
  }

  // ------------------------------------------------------------------------------- reading

  /** Every school with its plan, current and next term and unpaid invoices (platform). */
  public List<School> schools() {
    LocalDate today = Inputs.today();
    List<Organization> orgs = organizations.listAll();
    return TenantContext.callAsSystem(
        "billing school list",
        () -> {
          Map<UUID, List<Subscription>> subs =
              jdbc
                  .sql(SUB_SELECT + " order by s.starts_on")
                  .query((rs, i) -> mapSub(rs, today))
                  .list()
                  .stream()
                  .collect(Collectors.groupingBy(Subscription::organizationId));
          Set<UUID> accounts =
              Set.copyOf(
                  jdbc.sql("select organization_id from school_billing_account")
                      .query(UUID.class)
                      .list());
          Map<UUID, String> plans = new LinkedHashMap<>();
          jdbc.sql(
                  "select organization_id, plan_code from entitlement where module_code = 'WEBSITE'")
              .query(rs -> {
                plans.put(rs.getObject(1, UUID.class), rs.getString(2));
              });
          Map<UUID, Long> outstanding = new LinkedHashMap<>();
          jdbc.sql(
                  "select i.organization_id, sum(i.total_paise - coalesce((select sum(p.amount_paise + p.tds_paise)"
                      + " from billing_payment p where p.invoice_id = i.id and p.status = 'RECEIVED'), 0))"
                      + " from tax_invoice i where i.status = 'ISSUED' group by i.organization_id")
              .query(rs -> {
                outstanding.put(rs.getObject(1, UUID.class), rs.getLong(2));
              });
          return orgs.stream()
              .map(o -> {
                List<Subscription> list = subs.getOrDefault(o.id(), List.of());
                return new School(
                    o.id(),
                    o.slug(),
                    o.name(),
                    o.status(),
                    plans.get(o.id()),
                    accounts.contains(o.id()),
                    current(list),
                    list.stream().filter(s -> s.state() == State.UPCOMING).findFirst().orElse(null),
                    outstanding.getOrDefault(o.id(), 0L));
              })
              .toList();
        });
  }

  private static Subscription current(List<Subscription> list) {
    Subscription best = null;
    for (Subscription s : list) {
      if (s.state() == State.ACTIVE || s.state() == State.ENDING_SOON || s.state() == State.GRACE) {
        best = s;
      }
    }
    if (best != null) {
      return best;
    }
    // Otherwise the most recent term that has ended, so its dates stay visible.
    return list.stream().filter(s -> s.state() == State.ENDED).reduce((a, b) -> b).orElse(null);
  }

  public Optional<Account> account(UUID organizationId) {
    return TenantContext.callAsSystem("billing account", () -> readAccount(organizationId));
  }

  /** Reads a school's account in the current context (the school itself reads its own). */
  Optional<Account> readAccount(UUID organizationId) {
    return jdbc.sql(
            "select organization_id, legal_name, address, state_code, pincode, gstin, contact_name,"
                + " contact_email, contact_phone, notes from school_billing_account where organization_id = ?")
        .param(organizationId)
        .query(SubscriptionService::mapAccount)
        .optional();
  }

  public List<Subscription> subscriptions(UUID organizationId) {
    return TenantContext.callAsSystem(
        "billing subscriptions", () -> readSubscriptions(organizationId));
  }

  /** Terms of a school, newest first, in the current context. */
  List<Subscription> readSubscriptions(UUID organizationId) {
    LocalDate today = Inputs.today();
    return jdbc.sql(SUB_SELECT + " where s.organization_id = ? order by s.starts_on desc")
        .param(organizationId)
        .query((rs, i) -> mapSub(rs, today))
        .list();
  }

  Subscription subscription(UUID id) {
    LocalDate today = Inputs.today();
    return jdbc.sql(SUB_SELECT + " where s.id = ?")
        .param(id)
        .query((rs, i) -> mapSub(rs, today))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Subscription"));
  }

  // ------------------------------------------------------------------------------- writing

  /** Saves a school's billing details (platform). */
  public Account saveAccount(UUID organizationId, AccountInput in) {
    requireSchool(organizationId);
    AccountInput v = validAccount(in);
    TenantContext.runAsSystem(
        "save billing account",
        () ->
            tx.executeWithoutResult(s -> {
              Optional<Account> before = readAccount(organizationId);
              jdbc.sql(
                      "insert into school_billing_account (organization_id, legal_name, address, state_code,"
                          + " pincode, gstin, contact_name, contact_email, contact_phone, notes)"
                          + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                          + " on conflict (organization_id) do update set legal_name = excluded.legal_name,"
                          + " address = excluded.address, state_code = excluded.state_code,"
                          + " pincode = excluded.pincode, gstin = excluded.gstin,"
                          + " contact_name = excluded.contact_name, contact_email = excluded.contact_email,"
                          + " contact_phone = excluded.contact_phone, notes = excluded.notes, updated_at = now()")
                  .params(
                      organizationId,
                      v.legalName(),
                      v.address(),
                      v.stateCode(),
                      v.pincode(),
                      v.gstin(),
                      v.contactName(),
                      v.contactEmail(),
                      v.contactPhone(),
                      v.notes())
                  .update();
              audit.recordFor(
                  organizationId,
                  "billing.account_saved",
                  "organization",
                  organizationId.toString(),
                  before.orElse(null),
                  v);
            }));
    return account(organizationId).orElseThrow();
  }

  /** Adds a term for a school and moves the school to its plan when the term has started. */
  public Subscription addSubscription(UUID organizationId, SubscriptionInput in) {
    requireSchool(organizationId);
    SubscriptionInput v = validSubscription(in);
    UUID id =
        TenantContext.callAsSystem(
            "add subscription",
            () ->
                tx.execute(s -> {
                  lockSchool(organizationId);
                  refuseOverlap(organizationId, null, v.startsOn(), v.endsOn());
                  UUID created =
                      jdbc.sql(
                              "insert into subscription (organization_id, plan_code, billing_cycle, starts_on, ends_on,"
                                  + " list_price_paise, price_paise, onboarding_fee_paise, discount_note, notes, created_by)"
                                  + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                          .params(
                              organizationId,
                              v.planCode(),
                              v.billingCycle(),
                              v.startsOn(),
                              v.endsOn(),
                              v.listPricePaise(),
                              v.pricePaise(),
                              v.onboardingFeePaise(),
                              v.discountNote(),
                              v.notes(),
                              TenantContext.userId().orElse(null))
                          .query(UUID.class)
                          .single();
                  audit.recordFor(
                      organizationId,
                      "billing.subscription_added",
                      "subscription",
                      created.toString(),
                      null,
                      v);
                  return created;
                }));
    syncPlan(organizationId);
    return TenantContext.callAsSystem("read subscription", () -> subscription(id));
  }

  /** Changes a term's end date or notes. The end date cannot cut into a period already invoiced. */
  public Subscription changeSubscription(UUID id, LocalDate endsOn, String notes) {
    LocalDate end = need(endsOn, "End date");
    String cleanNotes = opt(notes, 1000, "Notes");
    UUID org =
        TenantContext.callAsSystem(
            "change subscription",
            () ->
                tx.execute(s -> {
                  Subscription before = subscription(id);
                  lockSchool(before.organizationId());
                  if (!"ACTIVE".equals(before.status())) {
                    throw ApiException.conflict("cancelled", "This term was cancelled.");
                  }
                  if (end.isBefore(before.startsOn())) {
                    throw ApiException.badRequest(
                        "invalid_dates", "The end date must be on or after the start date.");
                  }
                  if (end.isAfter(before.startsOn().plusYears(5))) {
                    throw ApiException.badRequest("too_long", "A term can be at most five years.");
                  }
                  LocalDate billedTo = lastBilledTo(id);
                  if (billedTo != null && end.isBefore(billedTo)) {
                    throw ApiException.conflict(
                        "already_invoiced",
                        "The term is invoiced up to "
                            + billedTo
                            + ". Cancel that invoice first, or choose a later date.");
                  }
                  refuseOverlap(before.organizationId(), id, before.startsOn(), end);
                  jdbc.sql("update subscription set ends_on = ?, notes = ? where id = ?")
                      .params(end, cleanNotes, id)
                      .update();
                  audit.recordFor(
                      before.organizationId(),
                      "billing.subscription_changed",
                      "subscription",
                      id.toString(),
                      Map.of("endsOn", before.endsOn().toString()),
                      Map.of("endsOn", end.toString()));
                  return before.organizationId();
                }));
    syncPlan(org);
    return TenantContext.callAsSystem("read subscription", () -> subscription(id));
  }

  /** Cancels a term that has no issued invoice; the school's plan follows. */
  public Subscription cancelSubscription(UUID id, String reason) {
    String why = req(reason, 300, "Reason");
    UUID org =
        TenantContext.callAsSystem(
            "cancel subscription",
            () ->
                tx.execute(s -> {
                  Subscription before = subscription(id);
                  lockSchool(before.organizationId());
                  if (!"ACTIVE".equals(before.status())) {
                    throw ApiException.conflict("cancelled", "This term is already cancelled.");
                  }
                  boolean invoiced =
                      jdbc.sql(
                              "select exists(select 1 from tax_invoice where subscription_id = ? and status = 'ISSUED')")
                          .param(id)
                          .query(Boolean.class)
                          .single();
                  if (invoiced) {
                    throw ApiException.conflict(
                        "invoiced", "This term has an issued invoice. Cancel the invoice first.");
                  }
                  jdbc.sql(
                          "update subscription set status = 'CANCELLED', cancel_reason = ?, cancelled_at = now()"
                              + " where id = ?")
                      .params(why, id)
                      .update();
                  audit.recordFor(
                      before.organizationId(),
                      "billing.subscription_cancelled",
                      "subscription",
                      id.toString(),
                      null,
                      Map.of("reason", why));
                  return before.organizationId();
                }));
    syncPlan(org);
    return TenantContext.callAsSystem("read subscription", () -> subscription(id));
  }

  /**
   * Onboards a school in one step: creates it (or takes an existing one), saves its billing details
   * and adds its first term. Everything is checked before the school is created.
   */
  public School onboard(
      UUID existingId,
      String newSlug,
      String newName,
      AccountInput account,
      SubscriptionInput sub) {
    AccountInput a = validAccount(account);
    SubscriptionInput s = validSubscription(sub);
    UUID orgId;
    if (existingId != null) {
      requireSchool(existingId);
      orgId = existingId;
    } else {
      req(newSlug, 63, "Web address");
      req(newName, 200, "School name");
      orgId = organizations.create(newSlug, newName).id();
    }
    saveAccount(orgId, a);
    addSubscription(orgId, s);
    UUID id = orgId;
    return schools().stream().filter(x -> x.organizationId().equals(id)).findFirst().orElseThrow();
  }

  // ------------------------------------------------------------------------------- plan sync

  /**
   * Puts a school on the plan its terms give today: the plan of the term running (grace included),
   * Web Free once every term has run out, and no change for a school without terms.
   */
  public void syncPlan(UUID organizationId) {
    List<Term> terms =
        TenantContext.callAsSystem(
            "terms of a school",
            () ->
                jdbc.sql(
                        "select id, plan_code, starts_on, ends_on, status from subscription where organization_id = ?")
                    .param(organizationId)
                    .query((rs, i) ->
                        new Term(
                            rs.getObject("id", UUID.class),
                            rs.getString("plan_code"),
                            rs.getObject("starts_on", LocalDate.class),
                            rs.getObject("ends_on", LocalDate.class),
                            "CANCELLED".equals(rs.getString("status"))))
                    .list());
    Optional<String> desired = TermRules.desiredPlan(terms, Inputs.today());
    if (desired.isEmpty()) {
      return;
    }
    Optional<String> now = entitlements.planOf(organizationId);
    if (now.isPresent() && now.get().equals(desired.get())) {
      return;
    }
    log.info("Moving school {} from plan {} to {}", organizationId, now.orElse("-"), desired.get());
    entitlements.applyPlan(organizationId, desired.get());
  }

  /** Every morning: start terms that begin today and close those whose grace has run out. */
  @Scheduled(cron = "0 5 6 * * *", zone = "Asia/Kolkata")
  void syncAll() {
    List<UUID> orgs =
        TenantContext.callAsSystem(
            "schools with terms",
            () ->
                jdbc.sql("select distinct organization_id from subscription")
                    .query(UUID.class)
                    .list());
    for (UUID org : orgs) {
      try {
        syncPlan(org);
      } catch (RuntimeException e) {
        log.warn("Could not sync the plan of school {}", org, e);
      }
    }
  }

  // ------------------------------------------------------------------------------- helpers

  private void requireSchool(UUID organizationId) {
    need(organizationId, "School");
    TenantContext.callAsSystem("find school", () -> organizations.findVisible(organizationId))
        .orElseThrow(() -> ApiException.notFound("School"));
  }

  private void lockSchool(UUID organizationId) {
    jdbc.sql("select pg_advisory_xact_lock(hashtext(?))")
        .param("billing:" + organizationId)
        .query(rs -> {});
  }

  private void refuseOverlap(UUID org, UUID except, LocalDate from, LocalDate to) {
    List<Subscription> others =
        readSubscriptions(org).stream()
            .filter(x -> "ACTIVE".equals(x.status()))
            .filter(x -> !x.id().equals(except))
            .toList();
    for (Subscription o : others) {
      if (TermRules.overlaps(from, to, o.startsOn(), o.endsOn())) {
        throw ApiException.conflict(
            "overlap",
            "These dates overlap the "
                + o.planName()
                + " term from "
                + o.startsOn()
                + " to "
                + o.endsOn()
                + ". Change that term's end date first.");
      }
    }
  }

  LocalDate lastBilledTo(UUID subscriptionId) {
    return jdbc.sql(
            "select max(l.period_to) from tax_invoice_line l join tax_invoice i on i.id = l.invoice_id"
                + " where i.subscription_id = ? and i.status = 'ISSUED' and l.plan_period")
        .param(subscriptionId)
        .query(LocalDate.class)
        .optional()
        .orElse(null);
  }

  static AccountInput validAccount(AccountInput in) {
    need(in, "Billing details");
    String state = req(in.stateCode(), 2, "State");
    if (!GstRules.STATES.containsKey(state)) {
      throw ApiException.badRequest("invalid_state", "Choose the school's state.");
    }
    String pincode = opt(in.pincode(), 6, "PIN code");
    if (pincode != null && !PINCODE.matcher(pincode).matches()) {
      throw ApiException.badRequest("invalid_pincode", "The PIN code has six digits.");
    }
    String gstin = GstRules.normaliseGstin(in.gstin());
    if (gstin != null) {
      if (!GstRules.validGstin(gstin)) {
        throw ApiException.badRequest(
            "invalid_gstin", "That GSTIN is not valid. Check it on the GST portal.");
      }
      if (!gstin.startsWith(state)) {
        throw ApiException.badRequest(
            "gstin_state", "The GSTIN belongs to another state than the one chosen.");
      }
    }
    String email = opt(in.contactEmail(), 200, "Email");
    if (email != null && !EMAIL.matcher(email).matches()) {
      throw ApiException.badRequest("invalid_email", "Check the email address.");
    }
    String legal = req(in.legalName(), 200, "Legal name");
    if (legal.length() < 2) {
      throw ApiException.badRequest("invalid_name", "Enter the legal name.");
    }
    String address = req(in.address(), 500, "Address");
    if (address.length() < 5) {
      throw ApiException.badRequest("invalid_address", "Enter the full billing address.");
    }
    String contact = req(in.contactName(), 120, "Contact person");
    if (contact.length() < 2) {
      throw ApiException.badRequest("invalid_name", "Enter the contact person's name.");
    }
    return new AccountInput(
        legal,
        address,
        state,
        pincode,
        gstin,
        contact,
        email == null ? null : email.toLowerCase(Locale.ROOT),
        opt(in.contactPhone(), 30, "Phone"),
        opt(in.notes(), 1000, "Notes"));
  }

  private SubscriptionInput validSubscription(SubscriptionInput in) {
    need(in, "Plan details");
    String plan = req(in.planCode(), 40, "Plan").toUpperCase(Locale.ROOT);
    Map<String, String> plans =
        entitlements.plans().stream()
            .collect(
                Collectors.toMap(EntitlementService.Plan::code, EntitlementService.Plan::name));
    if (!plans.containsKey(plan)) {
      throw ApiException.badRequest("unknown_plan", "Choose a plan.");
    }
    String cycle = Inputs.oneOf(in.billingCycle(), CYCLES, "billing cycle");
    LocalDate start = need(in.startsOn(), "Start date");
    LocalDate end = in.endsOn() == null ? TermRules.defaultEnd(start, cycle) : in.endsOn();
    if (end.isBefore(start)) {
      throw ApiException.badRequest(
          "invalid_dates", "The end date must be on or after the start date.");
    }
    if (end.isAfter(start.plusYears(5))) {
      throw ApiException.badRequest("too_long", "A term can be at most five years.");
    }
    if (start.isBefore(Inputs.today().minusYears(1))) {
      throw ApiException.badRequest(
          "too_old", "The start date is more than a year ago. Check the date.");
    }
    long price = paise(in.pricePaise(), "price");
    long list = in.listPricePaise() == null ? price : paise(in.listPricePaise(), "list price");
    return new SubscriptionInput(
        plan,
        cycle,
        start,
        end,
        list,
        price,
        paise(in.onboardingFeePaise(), "onboarding fee"),
        opt(in.discountNote(), 200, "Discount note"),
        opt(in.notes(), 1000, "Notes"));
  }

  private static final String SUB_SELECT =
      "select s.id, s.organization_id, s.plan_code, p.name as plan_name, s.billing_cycle, s.starts_on,"
          + " s.ends_on, s.list_price_paise, s.price_paise, s.onboarding_fee_paise, s.discount_note, s.notes,"
          + " s.status, s.cancel_reason, s.created_at from subscription s join plan p on p.code = s.plan_code";

  private static Subscription mapSub(ResultSet rs, LocalDate today) throws SQLException {
    Term t =
        new Term(
            rs.getObject("id", UUID.class),
            rs.getString("plan_code"),
            rs.getObject("starts_on", LocalDate.class),
            rs.getObject("ends_on", LocalDate.class),
            "CANCELLED".equals(rs.getString("status")));
    return new Subscription(
        t.id(),
        rs.getObject("organization_id", UUID.class),
        t.planCode(),
        rs.getString("plan_name"),
        rs.getString("billing_cycle"),
        t.startsOn(),
        t.endsOn(),
        rs.getLong("list_price_paise"),
        rs.getLong("price_paise"),
        rs.getLong("onboarding_fee_paise"),
        rs.getString("discount_note"),
        rs.getString("notes"),
        rs.getString("status"),
        TermRules.state(t, today),
        TermRules.daysLeft(t, today),
        rs.getString("cancel_reason"),
        rs.getTimestamp("created_at").toInstant());
  }

  private static Account mapAccount(ResultSet rs, int i) throws SQLException {
    String state = rs.getString("state_code");
    return new Account(
        rs.getObject("organization_id", UUID.class),
        rs.getString("legal_name"),
        rs.getString("address"),
        state,
        GstRules.stateName(state),
        rs.getString("pincode"),
        rs.getString("gstin"),
        rs.getString("contact_name"),
        rs.getString("contact_email"),
        rs.getString("contact_phone"),
        rs.getString("notes"));
  }
}
