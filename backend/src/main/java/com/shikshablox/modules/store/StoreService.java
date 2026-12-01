package com.shikshablox.modules.store;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.modules.inventory.StockService;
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

/** Products, counter sales, returns and parent pre-orders. */
@Service
public class StoreService {

  static final String MODULE = "SCHOOL_STORE";

  public record Part(UUID itemId, String item, int quantity) {}

  public record Variant(
      UUID id, String label, long pricePaise, boolean active, long available, List<Part> parts) {}

  public record Product(
      UUID id,
      String name,
      String category,
      String description,
      boolean preorder,
      boolean active,
      List<Variant> variants) {}

  public record ProductInput(
      String name, String category, String description, Boolean preorder, Boolean active) {}

  public record PartInput(UUID itemId, Integer quantity) {}

  public record VariantInput(
      String label, Long pricePaise, Boolean active, List<PartInput> parts) {}

  public record Choice(UUID id, String name) {}

  public record Catalogue(boolean fees, List<Product> products, List<Choice> items) {}

  public record Wanted(UUID variantId, Integer quantity) {}

  public record SaleInput(
      UUID requestId,
      UUID studentId,
      String customer,
      String payment,
      String reference,
      UUID headId,
      List<Wanted> lines) {}

  public record SaleLine(UUID id, String label, int quantity, long pricePaise, int returned) {}

  public record Sale(
      UUID id,
      String number,
      String customer,
      String payment,
      String reference,
      long totalPaise,
      long returnedPaise,
      String soldBy,
      Instant soldAt,
      List<SaleLine> lines) {}

  public record Receipt(String school, Sale sale) {}

  public record Takings(String payment, long salesPaise, long refundsPaise) {}

  public record Day(LocalDate date, List<Takings> takings, List<Sale> sales) {}

  public record OrderLine(UUID variantId, String label, int quantity, long pricePaise) {}

  public record Order(
      UUID id,
      String number,
      UUID studentId,
      String studentName,
      String classLabel,
      String status,
      Instant placedAt,
      long totalPaise,
      List<OrderLine> lines) {}

  private static final Set<String> CATEGORIES =
      Set.of("UNIFORM", "BOOKS", "STATIONERY", "KIT", "OTHER");
  private static final Set<String> PAYMENTS = Set.of("CASH", "UPI", "CARD", "FEES");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;
  private final StockService stock;
  private final FeeService fees;

  StoreService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @Lazy EntitlementService entitlements,
      StockService stock,
      FeeService fees) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
    this.stock = stock;
    this.fees = fees;
  }

  boolean available() {
    return entitlements.hasModule(MODULE) && entitlements.hasModule("INVENTORY");
  }

  private void require() {
    entitlements.requireModule(MODULE);
    // The shelves are the stores module's stock.
    entitlements.requireModule("INVENTORY");
  }

  private static UUID me() {
    return TenantContext.userId().orElse(null);
  }

  private int next(String table) {
    jdbc.sql("select pg_advisory_xact_lock(hashtext(? || ?))")
        .params(table, TenantContext.requireOrganizationId().toString())
        .query((rs, i) -> 0)
        .single();
    return jdbc.sql("select coalesce(max(number), 0) + 1 from " + table)
        .query(Integer.class)
        .single();
  }

  // ------------------------------------------------------------------ catalogue

  private List<Product> products() {
    Map<UUID, List<Part>> parts = new LinkedHashMap<>();
    jdbc.sql(
            "select p.variant_id, i.id, i.name, p.quantity from store_part p join inv_item i on i.id = p.item_id order by i.name")
        .query((rs, i) -> {
          parts
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
              .add(new Part(rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4)));
          return 0;
        })
        .list();
    Map<UUID, List<Variant>> variants = new LinkedHashMap<>();
    jdbc.sql(
            "select v.product_id, v.id, v.label, v.price_paise, v.active,"
                // How many can be sold: the scarcest part decides.
                + " coalesce((select min(coalesce((select sum(m.quantity) from inv_movement m where m.item_id = p.item_id), 0) / p.quantity)"
                + " from store_part p where p.variant_id = v.id), 0) from store_variant v order by length(v.label), v.label")
        .query((rs, i) -> {
          UUID id = rs.getObject(2, UUID.class);
          variants
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
              .add(
                  new Variant(
                      id,
                      rs.getString(3),
                      rs.getLong(4),
                      rs.getBoolean(5),
                      rs.getLong(6),
                      parts.getOrDefault(id, List.of())));
          return 0;
        })
        .list();
    return jdbc.sql(
            "select id, name, category, description, preorder, active from store_product order by active desc, category, name")
        .query((rs, i) -> {
          UUID id = rs.getObject(1, UUID.class);
          return new Product(
              id,
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getBoolean(5),
              rs.getBoolean(6),
              variants.getOrDefault(id, List.of()));
        })
        .list();
  }

  public Catalogue catalogue() {
    require();
    List<Choice> items =
        jdbc.sql("select id, name || ' (' || code || ')' from inv_item where active order by name")
            .query((rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)))
            .list();
    return new Catalogue(entitlements.hasModule("FEES"), products(), items);
  }

  public Catalogue saveProduct(UUID id, ProductInput in) {
    require();
    Object[] values = {
      Inputs.req(in.name(), 100, "Name"),
      Inputs.oneOf(in.category(), CATEGORIES, "category"),
      Inputs.opt(in.description(), 300, "Description"),
      in.preorder() == null || in.preorder(),
      in.active() == null || in.active()
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into store_product (name, category, description, preorder, active, organization_id) values (?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update store_product set name = ?, category = ?, description = ?, preorder = ?, active = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Product");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a product with this name.");
    }
    audit.record("store.product_saved", "store_product", String.valueOf(values[0]), null, null);
    return catalogue();
  }

  public Catalogue saveVariant(UUID productId, UUID id, VariantInput in) {
    require();
    String label = Inputs.req(in.label(), 40, "Size or pack");
    long price = Inputs.paise(in.pricePaise(), "the price");
    if (price < 1 || price > 100_000_000L) {
      throw ApiException.badRequest("invalid_amount", "Give a price.");
    }
    List<PartInput> parts = in.parts() == null ? List.of() : in.parts();
    if (parts.isEmpty() || parts.size() > 40) {
      throw ApiException.badRequest("missing_field", "Say which stock items it uses.");
    }
    UUID saved = id == null ? UUID.randomUUID() : id;
    try {
      tx.executeWithoutResult(t -> {
        if (id == null) {
          if (jdbc.sql("select count(*) from store_product where id = ?")
                  .param(productId)
                  .query(Long.class)
                  .single()
              == 0) {
            throw ApiException.notFound("Product");
          }
          jdbc.sql(
                  "insert into store_variant (id, organization_id, product_id, label, price_paise, active) values (?, ?, ?, ?, ?, ?)")
              .params(
                  saved,
                  TenantContext.requireOrganizationId(),
                  productId,
                  label,
                  price,
                  in.active() == null || in.active())
              .update();
        } else if (jdbc.sql(
                    "update store_variant set label = ?, price_paise = ?, active = ? where id = ? and product_id = ?")
                .params(label, price, in.active() == null || in.active(), saved, productId)
                .update()
            == 0) {
          throw ApiException.notFound("Size");
        }
        jdbc.sql("delete from store_part where variant_id = ?").param(saved).update();
        for (PartInput p : parts) {
          stock.item(Inputs.need(p.itemId(), "Stock item"));
          jdbc.sql(
                  "insert into store_part (organization_id, variant_id, item_id, quantity) values (?, ?, ?, ?)")
              .params(
                  TenantContext.requireOrganizationId(),
                  saved,
                  p.itemId(),
                  p.quantity() == null ? 1 : Inputs.between(p.quantity(), 1, 100, "Quantity"))
              .update();
        }
      });
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "That size, or that stock item, is listed twice.");
    }
    audit.record("store.variant_saved", "store_variant", saved.toString(), null, null);
    return catalogue();
  }

  // ------------------------------------------------------------------ sales

  private record Priced(Variant variant, String label, int quantity) {}

  private List<Priced> price(List<Wanted> wanted, boolean forFamily) {
    if (wanted == null || wanted.isEmpty() || wanted.size() > 30) {
      throw ApiException.badRequest("invalid_value", "Choose from 1 to 30 things.");
    }
    Map<UUID, Integer> quantities = new LinkedHashMap<>();
    for (Wanted w : wanted) {
      quantities.merge(
          Inputs.need(w.variantId(), "Product"),
          Inputs.between(w.quantity(), 1, forFamily ? 20 : 100, "Quantity"),
          Integer::sum);
    }
    List<Product> all = products();
    return quantities.entrySet().stream()
        .map(e -> {
          for (Product p : all) {
            for (Variant v : p.variants()) {
              if (v.id().equals(e.getKey())
                  && p.active()
                  && v.active()
                  && (!forFamily || p.preorder())) {
                return new Priced(v, p.name() + " · " + v.label(), e.getValue());
              }
            }
          }
          throw ApiException.badRequest("invalid_value", "A product is no longer sold.");
        })
        .toList();
  }

  public Sale sell(SaleInput in) {
    require();
    return sell(in, null);
  }

  private Sale sell(SaleInput in, UUID orderId) {
    UUID requestId = Inputs.need(in.requestId(), "Request id");
    String payment = Inputs.oneOf(in.payment(), PAYMENTS, "way of paying");
    return tx.execute(t -> {
      int number = next("store_sale");
      // The same click sent twice gives the same receipt.
      var existing =
          jdbc.sql("select id from store_sale where request_id = ?")
              .param(requestId)
              .query(UUID.class)
              .optional();
      if (existing.isPresent()) {
        return sale(existing.get());
      }
      String studentName =
          in.studentId() == null
              ? null
              : jdbc.sql("select name from student where id = ?")
                  .param(in.studentId())
                  .query(String.class)
                  .optional()
                  .orElseThrow(() -> ApiException.notFound("Student"));
      String customer =
          studentName != null ? studentName : Inputs.req(in.customer(), 120, "Customer name");
      if (payment.equals("FEES")) {
        if (!entitlements.hasModule("FEES")) {
          throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
        }
        Inputs.need(in.studentId(), "Student");
        Inputs.need(in.headId(), "Fee head");
      }
      List<Priced> lines = price(in.lines(), false);
      long total = lines.stream().mapToLong(l -> l.variant().pricePaise() * l.quantity()).sum();
      String receipt = String.format("S-%05d", number);
      UUID id = UUID.randomUUID();
      jdbc.sql(
              "insert into store_sale (id, organization_id, number, student_id, customer, payment, reference, total_paise, order_id, request_id, sold_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              id,
              TenantContext.requireOrganizationId(),
              number,
              in.studentId(),
              customer,
              payment,
              Inputs.opt(in.reference(), 80, "Reference"),
              total,
              orderId,
              requestId,
              me())
          .update();
      for (Priced l : lines) {
        jdbc.sql(
                "insert into store_sale_line (organization_id, sale_id, variant_id, label, quantity, price_paise) values (?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                id,
                l.variant().id(),
                l.label(),
                l.quantity(),
                l.variant().pricePaise())
            .update();
        for (Part p : l.variant().parts()) {
          stock.move(
              p.itemId(), "SALE", -p.quantity() * l.quantity(), customer, receipt, null, null);
        }
      }
      if (payment.equals("FEES")) {
        fees.addCharge(
            in.studentId(),
            new FeeService.AdhocInput(
                null, in.headId(), "School store " + receipt, total, Inputs.today().plusDays(7)));
      }
      audit.record("store.sale", "store_sale", id.toString(), null, Map.of("paise", total));
      return sale(id);
    });
  }

  private List<Sale> sales(String where, Object... params) {
    return jdbc
        .sql(
            "select s.id, s.number, s.customer, s.payment, s.reference, s.total_paise,"
                + " coalesce((select sum(r.amount_paise) from store_return r join store_sale_line l on l.id = r.sale_line_id where l.sale_id = s.id), 0),"
                + " u.display_name, s.sold_at from store_sale s left join app_user u on u.id = s.sold_by"
                + where
                + " order by s.number desc limit 300")
        .params(params)
        .query((rs, i) ->
            new Sale(
                rs.getObject(1, UUID.class),
                String.format("S-%05d", rs.getInt(2)),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getLong(6),
                rs.getLong(7),
                rs.getString(8),
                rs.getTimestamp(9).toInstant(),
                List.of()))
        .list()
        .stream()
        .map(s ->
            new Sale(
                s.id(),
                s.number(),
                s.customer(),
                s.payment(),
                s.reference(),
                s.totalPaise(),
                s.returnedPaise(),
                s.soldBy(),
                s.soldAt(),
                saleLines(s.id())))
        .toList();
  }

  private List<SaleLine> saleLines(UUID sale) {
    return jdbc.sql(
            "select id, label, quantity, price_paise, returned from store_sale_line where sale_id = ? order by label")
        .param(sale)
        .query((rs, i) ->
            new SaleLine(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getInt(3),
                rs.getLong(4),
                rs.getInt(5)))
        .list();
  }

  public Sale sale(UUID id) {
    require();
    return sales(" where s.id = ?", id).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Receipt"));
  }

  public Receipt receipt(UUID id) {
    String school =
        jdbc.sql("select name from organization where id = ?")
            .param(TenantContext.requireOrganizationId())
            .query(String.class)
            .single();
    return new Receipt(school, sale(id));
  }

  public Day day(LocalDate date) {
    require();
    LocalDate on = date == null ? Inputs.today() : date;
    List<Takings> takings =
        jdbc.sql(
                "select m.payment, coalesce(sum(m.sold), 0), coalesce(sum(m.refunded), 0) from ("
                    + " select payment, total_paise sold, 0 refunded from store_sale where (sold_at at time zone 'Asia/Kolkata')::date = :day"
                    + " union all select refund, 0, amount_paise from store_return where (recorded_at at time zone 'Asia/Kolkata')::date = :day"
                    + " ) m group by m.payment order by m.payment")
            .param("day", on)
            .query((rs, i) -> new Takings(rs.getString(1), rs.getLong(2), rs.getLong(3)))
            .list();
    return new Day(
        on, takings, sales(" where (s.sold_at at time zone 'Asia/Kolkata')::date = ?", on));
  }

  /** Takes goods back: money is given back and, when fit for sale, they return to the shelf. */
  public Sale giveBack(
      UUID saleId, UUID lineId, Integer quantity, String refund, boolean restock, String reason) {
    require();
    String how = Inputs.oneOf(refund, PAYMENTS, "way of refunding");
    String why = Inputs.req(reason, 200, "Reason");
    tx.executeWithoutResult(t -> {
      jdbc.sql("select id from store_sale_line where id = ? and sale_id = ? for update")
          .params(lineId, saleId)
          .query(UUID.class)
          .optional()
          .orElseThrow(() -> ApiException.notFound("Receipt line"));
      Sale sale = sale(saleId);
      SaleLine line =
          sale.lines().stream().filter(l -> l.id().equals(lineId)).findFirst().orElseThrow();
      if (line.returned() >= line.quantity()) {
        throw ApiException.conflict("returned", "Everything on this line has been returned.");
      }
      int q = Inputs.between(quantity, 1, line.quantity() - line.returned(), "Quantity");
      if (how.equals("FEES") != sale.payment().equals("FEES")) {
        throw ApiException.badRequest(
            "invalid_value",
            "A sale added to fees is refunded on the fee account, and only such a sale.");
      }
      jdbc.sql("update store_sale_line set returned = returned + ? where id = ?")
          .params(q, lineId)
          .update();
      jdbc.sql(
              "insert into store_return (organization_id, sale_line_id, quantity, amount_paise, refund, restocked, reason, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              lineId,
              q,
              line.pricePaise() * q,
              how,
              restock,
              why,
              me())
          .update();
      if (restock) {
        jdbc.sql(
                "select p.item_id, p.quantity from store_part p join store_sale_line l on l.variant_id = p.variant_id where l.id = ?")
            .param(lineId)
            .query((rs, i) -> new Part(rs.getObject(1, UUID.class), null, rs.getInt(2)))
            .list()
            .forEach(p ->
                stock.move(
                    p.itemId(),
                    "SALE_RETURN",
                    p.quantity() * q,
                    sale.customer(),
                    sale.number(),
                    why,
                    null));
      }
      audit.record(
          "store.return",
          "store_sale",
          saleId.toString(),
          null,
          Map.of("quantity", q, "refund", how));
    });
    return sale(saleId);
  }

  // ------------------------------------------------------------------ pre-orders

  private List<Order> orders(String where, Object... params) {
    return jdbc
        .sql(
            "select o.id, o.number, st.id, st.name, "
                + Inputs.CLASS_LABEL
                + ", o.status, o.placed_at from store_order o join student st on st.id = o.student_id"
                + Inputs.CURRENT_CLASS
                + where
                + " order by (o.status in ('COLLECTED', 'CANCELLED')), o.placed_at limit 200")
        .params(params)
        .query((rs, i) ->
            new Order(
                rs.getObject(1, UUID.class),
                String.format("W-%04d", rs.getInt(2)),
                rs.getObject(3, UUID.class),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getTimestamp(7).toInstant(),
                0,
                List.of()))
        .list()
        .stream()
        .map(o -> {
          List<OrderLine> lines =
              jdbc.sql(
                      "select v.id, p.name || ' · ' || v.label, l.quantity, l.price_paise from store_order_line l"
                          + " join store_variant v on v.id = l.variant_id join store_product p on p.id = v.product_id where l.order_id = ? order by 2")
                  .param(o.id())
                  .query((rs, i) ->
                      new OrderLine(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getInt(3),
                          rs.getLong(4)))
                  .list();
          return new Order(
              o.id(),
              o.number(),
              o.studentId(),
              o.studentName(),
              o.classLabel(),
              o.status(),
              o.placedAt(),
              lines.stream().mapToLong(l -> l.pricePaise() * l.quantity()).sum(),
              lines);
        })
        .toList();
  }

  public List<Order> orders() {
    require();
    return orders("");
  }

  public List<Order> markOrder(UUID id, String status) {
    require();
    String from = status.equals("READY") ? "('PLACED')" : "('PLACED', 'READY')";
    if (jdbc.sql("update store_order set status = ? where id = ? and status in " + from)
            .params(status, id)
            .update()
        == 0) {
      throw ApiException.conflict("closed", "This order cannot be changed any more.");
    }
    audit.record(
        "store.order_status", "store_order", id.toString(), null, Map.of("status", status));
    return orders("");
  }

  /** Hands over an order: a sale at the price agreed when it was placed. */
  public Sale collect(UUID orderId, UUID requestId, String payment, String reference, UUID headId) {
    require();
    return tx.execute(t -> {
      String status =
          jdbc.sql("select status from store_order where id = ? for update")
              .param(orderId)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Order"));
      if (!status.equals("PLACED") && !status.equals("READY")) {
        throw ApiException.conflict("closed", "This order has already been closed.");
      }
      Order order = orders(" where o.id = ?", orderId).get(0);
      Sale sale =
          sell(
              new SaleInput(
                  requestId,
                  order.studentId(),
                  null,
                  payment,
                  reference,
                  headId,
                  order.lines().stream()
                      .map(l -> new Wanted(l.variantId(), l.quantity()))
                      .toList()),
              orderId);
      if (sale.totalPaise() != order.totalPaise()) {
        throw ApiException.conflict(
            "price_changed",
            "A price has changed since the order. Cancel it and sell at the counter.");
      }
      jdbc.sql("update store_order set status = 'COLLECTED' where id = ?").param(orderId).update();
      return sale;
    });
  }

  // ------------------------------------------------------------------ for families

  List<Product> forSale() {
    return products().stream()
        .filter(p -> p.active() && p.preorder() && p.variants().stream().anyMatch(Variant::active))
        .toList();
  }

  List<Order> ordersFor(UUID studentId) {
    return orders(
        " where o.student_id = ? and o.placed_at > now() - interval '120 days'", studentId);
  }

  void placeOrder(UUID studentId, UUID guardianId, List<Wanted> wanted) {
    tx.executeWithoutResult(t -> {
      int number = next("store_order");
      if (ordersFor(studentId).stream()
              .filter(o -> o.status().equals("PLACED") || o.status().equals("READY"))
              .count()
          >= 3) {
        throw ApiException.conflict("too_many", "Collect or cancel an earlier order first.");
      }
      List<Priced> lines = price(wanted, true);
      UUID id =
          jdbc.sql(
                  "insert into store_order (organization_id, number, student_id, guardian_id) values (?, ?, ?, ?) returning id")
              .params(TenantContext.requireOrganizationId(), number, studentId, guardianId)
              .query(UUID.class)
              .single();
      for (Priced l : lines) {
        jdbc.sql(
                "insert into store_order_line (organization_id, order_id, variant_id, quantity, price_paise) values (?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                id,
                l.variant().id(),
                l.quantity(),
                l.variant().pricePaise())
            .update();
      }
      audit.record("store.preorder", "store_order", id.toString(), null, null);
    });
  }

  void cancelOrder(UUID studentId, UUID orderId) {
    if (jdbc.sql(
                "update store_order set status = 'CANCELLED' where id = ? and student_id = ? and status = 'PLACED'")
            .params(orderId, studentId)
            .update()
        == 0) {
      throw ApiException.conflict(
          "closed", "This order can no longer be cancelled here. Please contact the school.");
    }
    audit.record("store.preorder_cancelled", "store_order", orderId.toString(), null, null);
  }
}
