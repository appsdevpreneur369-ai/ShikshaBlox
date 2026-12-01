package com.shikshablox.modules.inventory;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Staff requests, purchase orders and goods received. */
@Service
public class PurchaseService {

  public record RequestLine(
      UUID id, UUID itemId, String description, int quantity, int issued, Long inStock) {}

  public record Request(
      UUID id,
      String number,
      String reason,
      LocalDate neededBy,
      String status,
      String decisionNote,
      String requestedBy,
      Instant requestedAt,
      List<RequestLine> lines) {}

  public record RequestLineInput(UUID itemId, String description, Integer quantity) {}

  public record RequestInput(String reason, LocalDate neededBy, List<RequestLineInput> lines) {}

  public record Choice(UUID id, String name, String unit) {}

  public record Mine(List<Request> requests, List<Choice> items) {}

  public record OrderLine(
      UUID id,
      UUID itemId,
      String item,
      String unit,
      int quantity,
      long unitPricePaise,
      BigDecimal taxPercent,
      int received) {}

  public record Order(
      UUID id,
      String number,
      UUID vendorId,
      String vendor,
      String status,
      LocalDate expectedOn,
      String note,
      String createdBy,
      String approvedBy,
      long beforeTaxPaise,
      long taxPaise,
      List<OrderLine> lines) {}

  public record OrderLineInput(
      UUID itemId, Integer quantity, Long unitPricePaise, BigDecimal taxPercent) {}

  public record OrderInput(
      UUID vendorId, LocalDate expectedOn, String note, List<OrderLineInput> lines) {}

  public record Received(UUID lineId, Integer quantity) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final InventorySupport support;
  private final StockService stock;

  PurchaseService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      InventorySupport support,
      StockService stock) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.stock = stock;
  }

  // ------------------------------------------------------------------ requests

  private List<Request> requests(String where, Map<String, Object> params) {
    record Head(
        UUID id,
        int number,
        String reason,
        LocalDate needed,
        String status,
        String note,
        String by,
        Instant at) {}
    return jdbc
        .sql(
            "select r.id, r.number, r.reason, r.needed_by, r.status, r.decision_note, u.display_name, r.requested_at"
                + " from inv_requisition r left join app_user u on u.id = r.requested_by"
                + where
                + " order by (r.status in ('DONE', 'REJECTED')), r.requested_at desc limit 100")
        .params(params)
        .query((rs, i) -> {
          var needed = rs.getDate(4);
          return new Head(
              rs.getObject(1, UUID.class),
              rs.getInt(2),
              rs.getString(3),
              needed == null ? null : needed.toLocalDate(),
              rs.getString(5),
              rs.getString(6),
              rs.getString(7),
              rs.getTimestamp(8).toInstant());
        })
        .list()
        .stream()
        .map(h ->
            new Request(
                h.id(),
                String.format("REQ-%04d", h.number()),
                h.reason(),
                h.needed(),
                h.status(),
                h.note(),
                h.by(),
                h.at(),
                requestLines(h.id())))
        .toList();
  }

  private List<RequestLine> requestLines(UUID requisition) {
    return jdbc.sql(
            "select l.id, l.item_id, l.description, l.quantity, l.issued,"
                + " case when l.item_id is null then null else coalesce((select sum(m.quantity) from inv_movement m where m.item_id = l.item_id), 0) end"
                + " from inv_requisition_line l where l.requisition_id = ? order by l.description")
        .param(requisition)
        .query((rs, i) -> {
          long s = rs.getLong(6);
          boolean none = rs.wasNull();
          return new RequestLine(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getInt(4),
              rs.getInt(5),
              none ? null : s);
        })
        .list();
  }

  public Mine mine() {
    support.require("requisitions");
    List<Choice> items =
        jdbc.sql("select id, name, unit from inv_item where active order by name")
            .query((rs, i) ->
                new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
            .list();
    UUID me = InventorySupport.me();
    return new Mine(
        me == null ? List.of() : requests(" where r.requested_by = :me", Map.of("me", me)), items);
  }

  public Mine request(RequestInput in) {
    support.require("requisitions");
    String reason = Inputs.req(in.reason(), 500, "What it is for");
    List<RequestLineInput> lines = in.lines() == null ? List.of() : in.lines();
    if (lines.isEmpty() || lines.size() > 30) {
      throw ApiException.badRequest("invalid_value", "Ask for from 1 to 30 things.");
    }
    tx.executeWithoutResult(t -> {
      UUID id =
          jdbc.sql(
                  "insert into inv_requisition (organization_id, number, reason, needed_by, requested_by) values (?, ?, ?, ?, ?) returning id")
              .params(
                  TenantContext.requireOrganizationId(),
                  support.next("inv_requisition"),
                  reason,
                  in.neededBy(),
                  InventorySupport.me())
              .query(UUID.class)
              .single();
      for (RequestLineInput l : lines) {
        String description =
            l.itemId() == null
                ? Inputs.req(l.description(), 200, "Description")
                : stock.item(l.itemId()).name();
        jdbc.sql(
                "insert into inv_requisition_line (organization_id, requisition_id, item_id, description, quantity) values (?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                id,
                l.itemId(),
                description,
                Inputs.between(l.quantity(), 1, 100000, "Quantity"))
            .update();
      }
      audit.record("inventory.requested", "inv_requisition", id.toString(), null, null);
    });
    return mine();
  }

  public List<Request> allRequests() {
    support.require("requisitions");
    return requests("", Map.of());
  }

  public List<Request> decide(UUID id, boolean approve, String note) {
    support.require("requisitions");
    String text = Inputs.opt(note, 300, "Note");
    if (!approve) {
      Inputs.need(text, "Reason");
    }
    int n =
        jdbc.sql(
                "update inv_requisition set status = ?, decision_note = ?, decided_by = ?, decided_at = now() where id = ? and status = 'SUBMITTED'")
            .params(approve ? "APPROVED" : "REJECTED", text, InventorySupport.me(), id)
            .update();
    if (n == 0) {
      throw ApiException.conflict("already_decided", "This request has already been answered.");
    }
    audit.record("inventory.request_decided", "inv_requisition", id.toString(), null, null);
    return allRequests();
  }

  /** Hands out from stock everything still owed that is available. */
  public List<Request> issue(UUID id) {
    support.require("requisitions");
    tx.executeWithoutResult(t -> {
      String status =
          jdbc.sql("select status from inv_requisition where id = ? for update")
              .param(id)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Request"));
      if (!status.equals("APPROVED")) {
        throw ApiException.conflict("not_approved", "Only an approved request is issued.");
      }
      Request r = requests(" where r.id = :id", Map.of("id", id)).get(0);
      int given = 0;
      for (RequestLine l : r.lines()) {
        int owed = l.quantity() - l.issued();
        if (l.itemId() == null || owed == 0) {
          continue;
        }
        int some = (int) Math.min(owed, stock.item(l.itemId()).inStock());
        if (some > 0) {
          stock.move(l.itemId(), "ISSUE", -some, r.requestedBy(), r.number(), null, null);
          jdbc.sql("update inv_requisition_line set issued = issued + ? where id = ?")
              .params(some, l.id())
              .update();
          given += some;
        }
      }
      if (given == 0) {
        throw ApiException.conflict("nothing", "Nothing on this request is in stock.");
      }
      audit.record("inventory.request_issued", "inv_requisition", id.toString(), null, null);
    });
    return allRequests();
  }

  /** Closes a request: everything was supplied, or the rest is no longer wanted. */
  public List<Request> done(UUID id) {
    support.require("requisitions");
    if (jdbc.sql("update inv_requisition set status = 'DONE' where id = ? and status = 'APPROVED'")
            .param(id)
            .update()
        == 0) {
      throw ApiException.conflict("not_approved", "Only an approved request can be closed.");
    }
    return allRequests();
  }

  // ------------------------------------------------------------------ orders

  private List<OrderLine> orderLines(UUID order) {
    return jdbc.sql(
            "select l.id, i.id, i.name, i.unit, l.quantity, l.unit_price_paise, l.tax_percent, l.received"
                + " from inv_order_line l join inv_item i on i.id = l.item_id where l.order_id = ? order by i.name")
        .param(order)
        .query((rs, i) ->
            new OrderLine(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getInt(5),
                rs.getLong(6),
                rs.getBigDecimal(7),
                rs.getInt(8)))
        .list();
  }

  private List<Order> orders(String where, Map<String, Object> params) {
    return jdbc
        .sql(
            "select o.id, o.number, v.id, v.name, o.status, o.expected_on, o.note, c.display_name, a.display_name"
                + " from inv_order o join inv_vendor v on v.id = o.vendor_id left join app_user c on c.id = o.created_by"
                + " left join app_user a on a.id = o.approved_by"
                + where
                + " order by (o.status in ('CLOSED', 'CANCELLED')), o.created_at desc limit 100")
        .params(params)
        .query((rs, i) -> {
          var expected = rs.getDate(6);
          return new Object[] {
            rs.getObject(1, UUID.class),
            rs.getInt(2),
            rs.getObject(3, UUID.class),
            rs.getString(4),
            rs.getString(5),
            expected == null ? null : expected.toLocalDate(),
            rs.getString(7),
            rs.getString(8),
            rs.getString(9)
          };
        })
        .list()
        .stream()
        .map(o -> {
          List<OrderLine> lines = orderLines((UUID) o[0]);
          var total =
              PurchaseRules.total(
                  lines.stream()
                      .map(l ->
                          new PurchaseRules.Line(l.quantity(), l.unitPricePaise(), l.taxPercent()))
                      .toList());
          return new Order(
              (UUID) o[0],
              String.format("PO-%04d", (Integer) o[1]),
              (UUID) o[2],
              (String) o[3],
              (String) o[4],
              (LocalDate) o[5],
              (String) o[6],
              (String) o[7],
              (String) o[8],
              total.beforeTaxPaise(),
              total.taxPaise(),
              lines);
        })
        .toList();
  }

  public List<Order> orders() {
    support.require("purchase_orders");
    return orders("", Map.of());
  }

  public Order order(UUID id) {
    support.require("purchase_orders");
    return orders(" where o.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Purchase order"));
  }

  public Order create(OrderInput in) {
    support.require("purchase_orders");
    UUID vendor = Inputs.need(in.vendorId(), "Vendor");
    if (stock.vendors().stream().noneMatch(v -> v.id().equals(vendor) && v.active())) {
      throw ApiException.badRequest("invalid_value", "Choose a vendor in use.");
    }
    List<OrderLineInput> lines = in.lines() == null ? List.of() : in.lines();
    if (lines.isEmpty() || lines.size() > 50) {
      throw ApiException.badRequest("invalid_value", "Order from 1 to 50 items.");
    }
    String note = Inputs.opt(in.note(), 500, "Note");
    UUID id = UUID.randomUUID();
    tx.executeWithoutResult(t -> {
      jdbc.sql(
              "insert into inv_order (id, organization_id, number, vendor_id, expected_on, note, created_by) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              id,
              TenantContext.requireOrganizationId(),
              support.next("inv_order"),
              vendor,
              in.expectedOn(),
              note,
              InventorySupport.me())
          .update();
      for (OrderLineInput l : lines) {
        stock.item(Inputs.need(l.itemId(), "Item"));
        BigDecimal tax = l.taxPercent() == null ? BigDecimal.ZERO : l.taxPercent();
        if (tax.signum() < 0 || tax.compareTo(BigDecimal.valueOf(50)) > 0) {
          throw ApiException.badRequest("invalid_value", "Check the tax percentage.");
        }
        jdbc.sql(
                "insert into inv_order_line (organization_id, order_id, item_id, quantity, unit_price_paise, tax_percent) values (?, ?, ?, ?, ?, ?)")
            .params(
                TenantContext.requireOrganizationId(),
                id,
                l.itemId(),
                Inputs.between(l.quantity(), 1, 100000, "Quantity"),
                Inputs.paise(l.unitPricePaise(), "the price"),
                tax)
            .update();
      }
      audit.record("inventory.order_created", "inv_order", id.toString(), null, null);
    });
    return order(id);
  }

  public Order approve(UUID id) {
    order(id);
    if (jdbc.sql(
                "update inv_order set status = 'APPROVED', approved_by = ?, approved_at = now() where id = ? and status = 'DRAFT'")
            .params(InventorySupport.me(), id)
            .update()
        == 0) {
      throw ApiException.conflict("not_draft", "Only a draft order can be approved.");
    }
    audit.record("inventory.order_approved", "inv_order", id.toString(), null, null);
    return order(id);
  }

  public Order cancel(UUID id) {
    Order o = order(id);
    if (o.lines().stream().anyMatch(l -> l.received() > 0)) {
      throw ApiException.conflict("received", "Goods have been received. Close the order instead.");
    }
    return finish(id, "CANCELLED");
  }

  public Order close(UUID id) {
    order(id);
    return finish(id, "CLOSED");
  }

  private Order finish(UUID id, String status) {
    if (jdbc.sql("update inv_order set status = ? where id = ? and status in ('DRAFT', 'APPROVED')")
            .params(status, id)
            .update()
        == 0) {
      throw ApiException.conflict("closed", "This order is already closed.");
    }
    audit.record(
        "inventory.order_" + status.toLowerCase(java.util.Locale.ROOT),
        "inv_order",
        id.toString(),
        null,
        null);
    return order(id);
  }

  /** Goods received against an approved order; they go into stock. */
  public Order receive(UUID id, String invoiceNo, List<Received> received) {
    order(id);
    String invoice = Inputs.req(invoiceNo, 60, "Invoice or challan number");
    tx.executeWithoutResult(t -> {
      jdbc.sql("select id from inv_order where id = ? for update")
          .param(id)
          .query(UUID.class)
          .single();
      Order o = order(id);
      if (!o.status().equals("APPROVED")) {
        throw ApiException.conflict(
            "not_approved", "Goods are received against an approved order.");
      }
      int total = 0;
      for (Received r : received == null ? List.<Received>of() : received) {
        if (r.quantity() == null || r.quantity() == 0) {
          continue;
        }
        OrderLine line =
            o.lines().stream()
                .filter(l -> l.id().equals(r.lineId()))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Order line"));
        int q =
            Inputs.between(r.quantity(), 1, line.quantity() - line.received(), "Quantity received");
        stock.move(line.itemId(), "RECEIPT", q, o.vendor(), invoice, o.number(), line.id());
        jdbc.sql("update inv_order_line set received = received + ? where id = ?")
            .params(q, line.id())
            .update();
        total += q;
      }
      if (total == 0) {
        throw ApiException.badRequest("missing_field", "Say how much arrived.");
      }
      jdbc.sql(
              "update inv_order set status = 'CLOSED' where id = :id and not exists (select 1 from inv_order_line where order_id = :id and received < quantity)")
          .param("id", id)
          .update();
      audit.record("inventory.received", "inv_order", id.toString(), null, null);
    });
    return order(id);
  }

  /** Goods received between two dates, as CSV for the accounts office. */
  public String purchasesCsv(LocalDate from, LocalDate to) {
    support.require("purchase_export");
    LocalDate end = to == null ? Inputs.today() : to;
    LocalDate start = from == null ? end.withDayOfMonth(1) : from;
    StringBuilder out =
        new StringBuilder(
            "Date,Order,Vendor,GSTIN,Invoice,Item,Quantity,Unit price,Tax %,Amount,Tax\r\n");
    jdbc.sql(
            "select (m.recorded_at at time zone 'Asia/Kolkata')::date, o.number, v.name, v.gstin, m.reference, i.name, m.quantity, l.unit_price_paise, l.tax_percent"
                + " from inv_movement m join inv_order_line l on l.id = m.order_line_id join inv_order o on o.id = l.order_id"
                + " join inv_vendor v on v.id = o.vendor_id join inv_item i on i.id = m.item_id"
                + " where m.kind = 'RECEIPT' and (m.recorded_at at time zone 'Asia/Kolkata')::date between ? and ? order by m.recorded_at")
        .params(start, end)
        .query((rs, n) -> {
          long amount = rs.getLong(8) * rs.getInt(7);
          BigDecimal percent = rs.getBigDecimal(9);
          out.append(rs.getString(1))
              .append(',')
              .append(String.format("PO-%04d", rs.getInt(2)))
              .append(',')
              .append(cell(rs.getString(3)))
              .append(',')
              .append(cell(rs.getString(4)))
              .append(',')
              .append(cell(rs.getString(5)))
              .append(',')
              .append(cell(rs.getString(6)))
              .append(',')
              .append(rs.getInt(7))
              .append(',')
              .append(rupees(rs.getLong(8)))
              .append(',')
              .append(percent)
              .append(',')
              .append(rupees(amount))
              .append(',')
              .append(rupees(PurchaseRules.tax(amount, percent)))
              .append("\r\n");
          return 0;
        })
        .list();
    return out.toString();
  }

  private static String rupees(long paise) {
    return BigDecimal.valueOf(paise, 2).toPlainString();
  }

  /** A CSV cell that a spreadsheet will not read as a formula. */
  static String cell(String v) {
    if (v == null) {
      return "";
    }
    String s = v.matches("^[=+\\-@\\t\\r].*") ? "'" + v : v;
    return s.matches("(?s).*[\",\\r\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
  }
}
