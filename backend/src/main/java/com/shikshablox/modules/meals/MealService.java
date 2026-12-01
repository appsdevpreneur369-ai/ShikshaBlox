package com.shikshablox.modules.meals;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The menu, children's diet flags, the canteen wallet, serving and the meal register. */
@Service
public class MealService {

  static final String MODULE = "MEALS";

  public record Item(
      UUID id,
      String name,
      long pricePaise,
      boolean vegetarian,
      List<String> allergens,
      boolean active) {}

  public record ItemInput(
      String name, Long pricePaise, Boolean vegetarian, List<String> allergens, Boolean active) {}

  public record Menu(LocalDate day, String meal, List<Item> items) {}

  public record Home(
      boolean manager, LocalDate day, List<String> allergens, List<Item> items, List<Menu> menu) {}

  public record Profile(String diet, List<String> allergens, String note, Long dailyLimitPaise) {}

  public record Entry(
      UUID id,
      String kind,
      long amountPaise,
      String payment,
      String detail,
      boolean reversed,
      Instant at) {}

  /** An item with what is wrong with it for this child, if anything. */
  public record Offer(Item item, List<String> clashes, boolean suitsDiet) {}

  public record Wallet(
      UUID studentId,
      String name,
      String classLabel,
      Profile profile,
      String healthAllergies,
      long balancePaise,
      long spentTodayPaise,
      List<Offer> offers,
      List<Entry> entries) {}

  public record Wanted(UUID itemId, Integer quantity) {}

  public record Diner(UUID studentId, String name, boolean served, List<String> warnings) {}

  public record Logged(LocalDate day, String meal, Integer served, Long grainGrams, String note) {}

  public record ReportRow(
      LocalDate day, String meal, long marked, Integer logged, Long grainGrams, String note) {}

  public record Report(List<ReportRow> rows, long topUpsPaise, long salesPaise, long heldPaise) {}

  private static final Set<String> MEALS = Set.of("BREAKFAST", "LUNCH", "SNACK");
  private static final Set<String> DIETS = Set.of("ANY", "VEGETARIAN", "EGGETARIAN", "JAIN");
  private static final Set<String> PAYMENTS = Set.of("CASH", "UPI", "CARD");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  MealService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  boolean available() {
    return entitlements.hasModule(MODULE);
  }

  private void require() {
    entitlements.requireModule(MODULE);
  }

  private static boolean manager() {
    var auth =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication();
    return auth != null
        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("canteen:manage"));
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  // ------------------------------------------------------------------ items and menu

  private List<Item> items() {
    return jdbc.sql(
            "select id, name, price_paise, vegetarian, allergens, active from meal_item order by active desc, name")
        .query((rs, i) ->
            new Item(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getLong(3),
                rs.getBoolean(4),
                Allergens.split(rs.getString(5)),
                rs.getBoolean(6)))
        .list();
  }

  private List<Menu> menu(LocalDate from, LocalDate to) {
    Map<UUID, Item> byId = new LinkedHashMap<>();
    items().forEach(x -> byId.put(x.id(), x));
    record Row(LocalDate day, String meal, UUID item) {}
    Map<String, List<Row>> grouped = new LinkedHashMap<>();
    jdbc.sql(
            "select m.day, m.meal, m.item_id from meal_menu m join meal_item i on i.id = m.item_id where m.day between ? and ?"
                + " order by m.day, case m.meal when 'BREAKFAST' then 0 when 'LUNCH' then 1 else 2 end, i.name")
        .params(from, to)
        .query((rs, n) ->
            new Row(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getObject(3, UUID.class)))
        .list()
        .forEach(r -> grouped.computeIfAbsent(r.day() + r.meal(), k -> new ArrayList<>()).add(r));
    return grouped.values().stream()
        .map(rows ->
            new Menu(
                rows.get(0).day(),
                rows.get(0).meal(),
                rows.stream().map(r -> byId.get(r.item())).toList()))
        .toList();
  }

  public Home home(LocalDate day) {
    require();
    LocalDate on = day == null ? Inputs.today() : day;
    return new Home(manager(), on, Allergens.ALL, items(), menu(on, on.plusDays(6)));
  }

  public Home saveItem(UUID id, ItemInput in) {
    require();
    long price = Inputs.paise(in.pricePaise(), "the price");
    if (price > 10_000_000L) {
      throw ApiException.badRequest("invalid_amount", "Check the price.");
    }
    Object[] values = {
      Inputs.req(in.name(), 80, "Name"),
      price,
      in.vegetarian() == null || in.vegetarian(),
      Allergens.join(in.allergens()),
      in.active() == null || in.active()
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into meal_item (name, price_paise, vegetarian, allergens, active, organization_id) values (?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update meal_item set name = ?, price_paise = ?, vegetarian = ?, allergens = ?, active = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Dish");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a dish with this name.");
    }
    audit.record("meals.item_saved", "meal_item", String.valueOf(values[0]), null, null);
    return home(null);
  }

  public Home setMenu(LocalDate day, String meal, List<UUID> itemIds) {
    require();
    LocalDate on = Inputs.need(day, "Date");
    String which = Inputs.oneOf(meal, MEALS, "meal");
    List<UUID> ids = itemIds == null ? List.of() : itemIds.stream().distinct().toList();
    if (ids.size() > 30 || !items().stream().map(Item::id).toList().containsAll(ids)) {
      throw ApiException.badRequest("invalid_value", "Choose dishes from the list.");
    }
    tx.executeWithoutResult(t -> {
      jdbc.sql("delete from meal_menu where day = ? and meal = ?").params(on, which).update();
      for (UUID item : ids) {
        jdbc.sql("insert into meal_menu (organization_id, day, meal, item_id) values (?, ?, ?, ?)")
            .params(TenantContext.requireOrganizationId(), on, which, item)
            .update();
      }
    });
    audit.record("meals.menu_saved", "meal_menu", on + " " + which, null, null);
    return home(on);
  }

  // ------------------------------------------------------------------ the child

  private Profile profile(UUID student) {
    return jdbc.sql(
            "select diet, allergens, note, daily_limit_paise from meal_profile where student_id = ?")
        .param(student)
        .query((rs, i) ->
            new Profile(
                rs.getString(1),
                Allergens.split(rs.getString(2)),
                rs.getString(3),
                (Long) rs.getObject(4)))
        .optional()
        .orElse(new Profile("ANY", List.of(), null, null));
  }

  private long balance(UUID student) {
    return jdbc.sql(
            "select coalesce(sum(amount_paise), 0) from meal_wallet_entry where student_id = ?")
        .param(student)
        .query(Long.class)
        .single();
  }

  /** Purchases made today, less those reversed. */
  private long spentToday(UUID student) {
    return jdbc.sql(
            "select coalesce(-sum(e.amount_paise), 0) from meal_wallet_entry e where e.student_id = ? and e.kind = 'PURCHASE'"
                + " and (e.recorded_at at time zone 'Asia/Kolkata')::date = ?"
                + " and not exists (select 1 from meal_wallet_entry r where r.reverses = e.id)")
        .params(student, Inputs.today())
        .query(Long.class)
        .single();
  }

  private List<Entry> entries(UUID student, int limit) {
    return jdbc.sql(
            "select e.id, e.kind, e.amount_paise, e.payment, e.detail,"
                + " exists (select 1 from meal_wallet_entry r where r.reverses = e.id), e.recorded_at"
                + " from meal_wallet_entry e where e.student_id = ? order by e.recorded_at desc limit "
                + limit)
        .param(student)
        .query((rs, i) ->
            new Entry(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getLong(3),
                rs.getString(4),
                rs.getString(5),
                rs.getBoolean(6),
                rs.getTimestamp(7).toInstant()))
        .list();
  }

  /** What the health room records, for the canteen's eyes: allergies only. */
  private String healthAllergies(UUID student) {
    if (!entitlements.hasModule("HEALTH_ROOM")) {
      return null;
    }
    return jdbc.sql(
            "select allergies from health_profile where student_id = ? and allergies is not null")
        .param(student)
        .query(String.class)
        .optional()
        .orElse(null);
  }

  public Wallet wallet(UUID student) {
    require();
    var who =
        jdbc.sql(
                "select st.name, "
                    + Inputs.CLASS_LABEL
                    + " from student st"
                    + Inputs.CURRENT_CLASS
                    + " where st.id = ?")
            .param(student)
            .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)})
            .optional()
            .orElseThrow(() -> ApiException.notFound("Student"));
    Profile profile = profile(student);
    List<Offer> offers =
        items().stream()
            .filter(Item::active)
            .map(x ->
                new Offer(
                    x,
                    Allergens.clash(x.allergens(), profile.allergens()),
                    Allergens.suits(profile.diet(), x.vegetarian(), x.allergens())))
            .toList();
    return new Wallet(
        student,
        who[0],
        who[1],
        profile,
        healthAllergies(student),
        balance(student),
        spentToday(student),
        offers,
        entries(student, 20));
  }

  void saveProfile(UUID student, Profile in) {
    jdbc.sql(
            "insert into meal_profile (organization_id, student_id, diet, allergens, note, daily_limit_paise) values (?, ?, ?, ?, ?, ?)"
                + " on conflict (student_id) do update set diet = excluded.diet, allergens = excluded.allergens, note = excluded.note,"
                + " daily_limit_paise = excluded.daily_limit_paise, updated_at = now()")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            Inputs.oneOf(in.diet(), DIETS, "diet"),
            Allergens.join(in.allergens()),
            Inputs.opt(in.note(), 300, "Note"),
            in.dailyLimitPaise() == null
                ? null
                : Inputs.paise(in.dailyLimitPaise(), "the daily limit"))
        .update();
    audit.record("meals.profile_saved", "student", student.toString(), null, null);
  }

  public Wallet setProfile(UUID student, Profile in) {
    wallet(student);
    saveProfile(student, in);
    return wallet(student);
  }

  // ------------------------------------------------------------------ money

  private void lock(UUID student) {
    jdbc.sql("select pg_advisory_xact_lock(hashtext('wallet' || ?))")
        .param(student.toString())
        .query((rs, i) -> 0)
        .single();
  }

  private boolean seen(UUID requestId) {
    return jdbc.sql("select count(*) from meal_wallet_entry where request_id = ?")
            .param(requestId)
            .query(Long.class)
            .single()
        > 0;
  }

  private void write(
      UUID student,
      String kind,
      long amount,
      String payment,
      String detail,
      UUID reverses,
      UUID requestId) {
    jdbc.sql(
            "insert into meal_wallet_entry (organization_id, student_id, kind, amount_paise, payment, detail, reverses, request_id, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            student,
            kind,
            amount,
            payment,
            detail,
            reverses,
            requestId,
            me())
        .update();
    audit.record(
        "meals.wallet", "student", student.toString(), null, Map.of("kind", kind, "paise", amount));
  }

  public Wallet topUp(UUID student, UUID requestId, Long amountPaise, String payment, String note) {
    wallet(student);
    Inputs.need(requestId, "Request id");
    long amount = Inputs.paise(amountPaise, "the top-up");
    if (amount < 100 || amount > 2_000_000) {
      throw ApiException.badRequest("invalid_amount", "A top-up is from ₹1 to ₹20,000.");
    }
    String how = Inputs.oneOf(payment, PAYMENTS, "way of paying");
    String text = Inputs.opt(note, 200, "Reference");
    tx.executeWithoutResult(t -> {
      lock(student);
      if (!seen(requestId)) {
        write(student, "TOPUP", amount, how, text, null, requestId);
      }
    });
    return wallet(student);
  }

  public Wallet buy(UUID student, UUID requestId, List<Wanted> lines) {
    Wallet w = wallet(student);
    Inputs.need(requestId, "Request id");
    if (lines == null || lines.isEmpty() || lines.size() > 20) {
      throw ApiException.badRequest("invalid_value", "Choose what is being bought.");
    }
    long total = 0;
    List<String> bought = new ArrayList<>();
    for (Wanted line : lines) {
      Offer offer =
          w.offers().stream()
              .filter(o -> o.item().id().equals(line.itemId()))
              .findFirst()
              .orElseThrow(
                  () -> ApiException.badRequest("invalid_value", "A dish is no longer sold."));
      if (!offer.clashes().isEmpty()) {
        throw ApiException.conflict(
            "allergy",
            offer.item().name()
                + " contains "
                + String.join(", ", offer.clashes()).toLowerCase().replace('_', ' ')
                + ", which "
                + w.name()
                + " must avoid.");
      }
      int q = Inputs.between(line.quantity(), 1, 20, "Quantity");
      total += offer.item().pricePaise() * q;
      bought.add(q + " × " + offer.item().name());
    }
    if (total == 0) {
      throw ApiException.badRequest("invalid_value", "There is nothing to pay for.");
    }
    long cost = total;
    String detail = String.join(", ", bought);
    tx.executeWithoutResult(t -> {
      lock(student);
      if (seen(requestId)) {
        return;
      }
      long balance = balance(student);
      if (cost > balance) {
        throw ApiException.conflict("no_money", "The wallet has " + Inputs.rupees(balance) + ".");
      }
      Long limit = profile(student).dailyLimitPaise();
      if (limit != null && spentToday(student) + cost > limit) {
        throw ApiException.conflict(
            "over_limit",
            "This goes over the daily limit of " + Inputs.rupees(limit) + " set for the child.");
      }
      write(
          student,
          "PURCHASE",
          -cost,
          null,
          detail.substring(0, Math.min(detail.length(), 500)),
          null,
          requestId);
    });
    return wallet(student);
  }

  /** Undoes a purchase made by mistake, on the same day. */
  public Wallet reverse(UUID student, UUID entryId, String reason) {
    Wallet w = wallet(student);
    String why = Inputs.req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      lock(student);
      Entry e =
          entries(student, 100).stream()
              .filter(x -> x.id().equals(entryId))
              .findFirst()
              .orElseThrow(() -> ApiException.notFound("Purchase"));
      if (!e.kind().equals("PURCHASE")
          || e.reversed()
          || !e.at().atZone(Inputs.IST).toLocalDate().equals(Inputs.today())) {
        throw ApiException.conflict(
            "cannot_reverse", "Only a purchase made today can be undone, once.");
      }
      write(student, "REVERSAL", -e.amountPaise(), null, why, entryId, UUID.randomUUID());
    });
    return wallet(w.studentId());
  }

  /** Pays money back from the wallet, for example when a child leaves. */
  public Wallet refund(
      UUID student, UUID requestId, Long amountPaise, String payment, String note) {
    wallet(student);
    Inputs.need(requestId, "Request id");
    long amount = Inputs.paise(amountPaise, "the refund");
    String how = Inputs.oneOf(payment, PAYMENTS, "way of paying");
    String why = Inputs.req(note, 200, "Reason");
    tx.executeWithoutResult(t -> {
      lock(student);
      if (seen(requestId)) {
        return;
      }
      if (amount < 1 || amount > balance(student)) {
        throw ApiException.conflict(
            "no_money", "Refund at most " + Inputs.rupees(balance(student)) + ".");
      }
      write(student, "REFUND", -amount, how, why, null, requestId);
    });
    return wallet(student);
  }

  // ------------------------------------------------------------------ serving and register

  /** A class with, for each child, what on today's menu they must not be given. */
  public List<Diner> serving(UUID sectionId, LocalDate day, String meal) {
    require();
    LocalDate on = day == null ? Inputs.today() : day;
    String which = Inputs.oneOf(meal, MEALS, "meal");
    List<Item> served =
        menu(on, on).stream()
            .filter(m -> m.meal().equals(which))
            .flatMap(m -> m.items().stream())
            .toList();
    return jdbc
        .sql(
            "select st.id, st.name, exists (select 1 from meal_served s where s.student_id = st.id and s.day = ? and s.meal = ?) from student st"
                + Inputs.CURRENT_CLASS
                + " where st.status = 'ENROLLED' and c.id = ? order by e.roll_no nulls last, st.name")
        .params(on, which, Inputs.need(sectionId, "Class"))
        .query((rs, i) ->
            new Object[] {rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)})
        .list()
        .stream()
        .map(r -> {
          UUID id = (UUID) r[0];
          Profile p = profile(id);
          List<String> warnings = new ArrayList<>();
          for (Item x : served) {
            List<String> clash = Allergens.clash(x.allergens(), p.allergens());
            if (!clash.isEmpty()) {
              warnings.add("No " + x.name() + " (" + String.join(", ", clash).toLowerCase() + ")");
            } else if (!Allergens.suits(p.diet(), x.vegetarian(), x.allergens())) {
              warnings.add("No " + x.name() + " (diet)");
            }
          }
          String health = healthAllergies(id);
          if (health != null) {
            warnings.add("Health room: " + health);
          }
          if (p.note() != null) {
            warnings.add(p.note());
          }
          return new Diner(id, (String) r[1], (Boolean) r[2], warnings);
        })
        .toList();
  }

  public List<Diner> serve(UUID sectionId, LocalDate day, String meal, List<UUID> present) {
    List<Diner> diners = serving(sectionId, day, meal);
    LocalDate on = day == null ? Inputs.today() : day;
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "Meals cannot be marked in advance.");
    }
    String which = Inputs.oneOf(meal, MEALS, "meal");
    Set<UUID> here = present == null ? Set.of() : Set.copyOf(present);
    tx.executeWithoutResult(t -> {
      for (Diner d : diners) {
        if (here.contains(d.studentId())) {
          jdbc.sql(
                  "insert into meal_served (organization_id, day, meal, student_id, recorded_by) values (?, ?, ?, ?, ?) on conflict do nothing")
              .params(TenantContext.requireOrganizationId(), on, which, d.studentId(), me())
              .update();
        } else {
          jdbc.sql("delete from meal_served where day = ? and meal = ? and student_id = ?")
              .params(on, which, d.studentId())
              .update();
        }
      }
    });
    return serving(sectionId, on, which);
  }

  public Report log(Logged in) {
    require();
    LocalDate on = in.day() == null ? Inputs.today() : in.day();
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    jdbc.sql(
            "insert into meal_log (organization_id, day, meal, served, grain_grams, note, recorded_by) values (?, ?, ?, ?, ?, ?, ?)"
                + " on conflict (organization_id, day, meal) do update set served = excluded.served, grain_grams = excluded.grain_grams,"
                + " note = excluded.note, recorded_by = excluded.recorded_by")
        .params(
            TenantContext.requireOrganizationId(),
            on,
            Inputs.oneOf(in.meal(), MEALS, "meal"),
            Inputs.between(in.served(), 0, 100000, "Meals served"),
            in.grainGrams() == null ? null : Math.max(0, in.grainGrams()),
            Inputs.opt(in.note(), 300, "Note"),
            me())
        .update();
    audit.record("meals.logged", "meal_log", on.toString(), null, null);
    return report(null, null);
  }

  public Report report(LocalDate from, LocalDate to) {
    require();
    LocalDate end = to == null ? Inputs.today() : to;
    LocalDate start = from == null ? end.minusDays(30) : from;
    List<ReportRow> rows =
        jdbc.sql(
                "select d.day, d.meal, (select count(*) from meal_served s where s.day = d.day and s.meal = d.meal), l.served, l.grain_grams, l.note"
                    + " from (select day, meal from meal_served where day between :from and :to union select day, meal from meal_log where day between :from and :to) d"
                    + " left join meal_log l on l.day = d.day and l.meal = d.meal order by d.day desc, d.meal")
            .param("from", start)
            .param("to", end)
            .query((rs, i) ->
                new ReportRow(
                    rs.getDate(1).toLocalDate(),
                    rs.getString(2),
                    rs.getLong(3),
                    (Integer) rs.getObject(4),
                    (Long) rs.getObject(5),
                    rs.getString(6)))
            .list();
    long[] money =
        jdbc.sql(
                "select coalesce(sum(amount_paise) filter (where kind = 'TOPUP' and (recorded_at at time zone 'Asia/Kolkata')::date between :from and :to), 0),"
                    + " coalesce(-sum(amount_paise) filter (where kind in ('PURCHASE', 'REVERSAL') and (recorded_at at time zone 'Asia/Kolkata')::date between :from and :to), 0),"
                    + " coalesce(sum(amount_paise), 0) from meal_wallet_entry")
            .param("from", start)
            .param("to", end)
            .query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)})
            .single();
    return new Report(rows, money[0], money[1], money[2]);
  }

  // ------------------------------------------------------------------ for families

  record FamilyChild(
      UUID studentId, String name, Profile profile, long balancePaise, List<Entry> entries) {}

  record FamilyView(List<String> allergens, List<Menu> menu, List<FamilyChild> children) {}

  FamilyView forFamily(List<com.shikshablox.platform.shared.FamilyFeature.Child> children) {
    LocalDate today = Inputs.today();
    return new FamilyView(
        Allergens.ALL,
        menu(today, today.plusDays(6)),
        children.stream()
            .map(c ->
                new FamilyChild(
                    c.id(), c.name(), profile(c.id()), balance(c.id()), entries(c.id(), 10)))
            .toList());
  }
}
