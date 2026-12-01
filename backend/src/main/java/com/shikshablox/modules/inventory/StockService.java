package com.shikshablox.modules.inventory;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Vendors, items and the stock movement book. Used by M46 for sales. */
@Service
public class StockService {

  public record Vendor(
      UUID id,
      String name,
      String contact,
      String phone,
      String email,
      String gstin,
      String address,
      boolean active) {}

  public record VendorInput(
      String name,
      String contact,
      String phone,
      String email,
      String gstin,
      String address,
      Boolean active) {}

  public record Item(
      UUID id,
      String code,
      String name,
      String category,
      String unit,
      int reorderLevel,
      boolean active,
      long inStock,
      boolean low) {}

  public record ItemInput(
      String code,
      String name,
      String category,
      String unit,
      Integer reorderLevel,
      Boolean active,
      Integer opening) {}

  public record Movement(
      UUID id,
      String kind,
      int quantity,
      String party,
      String reference,
      String note,
      String by,
      Instant at) {}

  public record ItemDetail(Item item, List<Movement> movements) {}

  public record MovementInput(String kind, Integer quantity, String party, String note) {}

  private static final Set<String> BY_HAND = Set.of("ISSUE", "RETURN", "ADJUST");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final InventorySupport support;

  StockService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, InventorySupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  /** The parts of the stores that the school's plan includes. */
  public List<String> features() {
    support.require("requisitions");
    return java.util.stream.Stream.of(
            "vendors",
            "stock",
            "requisitions",
            "purchase_orders",
            "asset_register",
            "asset_service",
            "purchase_export")
        .filter(support::has)
        .toList();
  }

  // ------------------------------------------------------------------ vendors

  public List<Vendor> vendors() {
    support.require("vendors");
    return jdbc.sql(
            "select id, name, contact, phone, email, gstin, address, active from inv_vendor order by active desc, name")
        .query((rs, i) ->
            new Vendor(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getString(7),
                rs.getBoolean(8)))
        .list();
  }

  public List<Vendor> saveVendor(UUID id, VendorInput in) {
    support.require("vendors");
    String gstin = Inputs.opt(in.gstin(), 15, "GSTIN");
    if (gstin != null) {
      gstin = gstin.toUpperCase(java.util.Locale.ROOT);
      if (!gstin.matches("[0-9A-Z]{15}")) {
        throw ApiException.badRequest("invalid_value", "A GSTIN has 15 letters and digits.");
      }
    }
    Object[] values = {
      Inputs.req(in.name(), 120, "Name"),
      Inputs.opt(in.contact(), 120, "Contact person"),
      Inputs.opt(in.phone(), 20, "Phone"),
      Inputs.opt(in.email(), 200, "Email"),
      gstin,
      Inputs.opt(in.address(), 500, "Address"),
      in.active() == null || in.active()
    };
    try {
      if (id == null) {
        jdbc.sql(
                "insert into inv_vendor (name, contact, phone, email, gstin, address, active, organization_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
            .params(values)
            .param(TenantContext.requireOrganizationId())
            .update();
      } else if (jdbc.sql(
                  "update inv_vendor set name = ?, contact = ?, phone = ?, email = ?, gstin = ?, address = ?, active = ? where id = ?")
              .params(values)
              .param(id)
              .update()
          == 0) {
        throw ApiException.notFound("Vendor");
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already a vendor with this name.");
    }
    audit.record("inventory.vendor_saved", "inv_vendor", String.valueOf(values[0]), null, null);
    return vendors();
  }

  // ------------------------------------------------------------------ items and stock

  private List<Item> items(String where, Map<String, Object> params) {
    return jdbc.sql(
            "select i.id, i.code, i.name, i.category, i.unit, i.reorder_level, i.active,"
                + " coalesce((select sum(m.quantity) from inv_movement m where m.item_id = i.id), 0)"
                + " from inv_item i"
                + where
                + " order by i.active desc, i.category nulls last, i.name")
        .params(params)
        .query((rs, i) -> {
          long stock = rs.getLong(8);
          int level = rs.getInt(6);
          boolean active = rs.getBoolean(7);
          return new Item(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              level,
              active,
              stock,
              active && level > 0 && stock <= level);
        })
        .list();
  }

  public List<Item> items() {
    support.require("stock");
    return items("", Map.of());
  }

  /** One item with its quantity in stock; used by M46. */
  public Item item(UUID id) {
    return items(" where i.id = :id", Map.of("id", id)).stream()
        .findFirst()
        .orElseThrow(() -> ApiException.notFound("Item"));
  }

  public ItemDetail detail(UUID id) {
    support.require("stock");
    List<Movement> movements =
        jdbc.sql(
                "select m.id, m.kind, m.quantity, m.party, m.reference, m.note, u.display_name, m.recorded_at"
                    + " from inv_movement m left join app_user u on u.id = m.recorded_by where m.item_id = ? order by m.recorded_at desc limit 100")
            .param(id)
            .query((rs, i) ->
                new Movement(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getInt(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getString(7),
                    rs.getTimestamp(8).toInstant()))
            .list();
    return new ItemDetail(item(id), movements);
  }

  public ItemDetail saveItem(UUID id, ItemInput in) {
    support.require("stock");
    String code = Inputs.req(in.code(), 30, "Code").toUpperCase(java.util.Locale.ROOT);
    Object[] values = {
      code,
      Inputs.req(in.name(), 120, "Name"),
      Inputs.opt(in.category(), 60, "Category"),
      Inputs.req(in.unit(), 20, "Unit"),
      in.reorderLevel() == null ? 0 : Inputs.between(in.reorderLevel(), 0, 100000, "Reorder level"),
      in.active() == null || in.active()
    };
    UUID saved = id == null ? UUID.randomUUID() : id;
    try {
      tx.executeWithoutResult(t -> {
        if (id == null) {
          jdbc.sql(
                  "insert into inv_item (code, name, category, unit, reorder_level, active, id, organization_id) values (?, ?, ?, ?, ?, ?, ?, ?)")
              .params(values)
              .params(saved, TenantContext.requireOrganizationId())
              .update();
          if (in.opening() != null && in.opening() != 0) {
            move(
                saved,
                "OPENING",
                Inputs.between(in.opening(), 1, 100000, "Opening stock"),
                null,
                null,
                null,
                null);
          }
        } else if (jdbc.sql(
                    "update inv_item set code = ?, name = ?, category = ?, unit = ?, reorder_level = ?, active = ? where id = ?")
                .params(values)
                .param(saved)
                .update()
            == 0) {
          throw ApiException.notFound("Item");
        }
        audit.record("inventory.item_saved", "inv_item", code, null, null);
      });
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already an item with this code.");
    }
    return detail(saved);
  }

  /** An issue, a return to the store, or a correction after counting. */
  public ItemDetail record(UUID itemId, MovementInput in) {
    support.require("stock");
    String kind = Inputs.oneOf(in.kind(), BY_HAND, "kind");
    int q = Inputs.need(in.quantity(), "Quantity");
    if (q == 0 || Math.abs(q) > 100000 || !kind.equals("ADJUST") && q < 0) {
      throw ApiException.badRequest("invalid_value", "Check the quantity.");
    }
    String party = Inputs.opt(in.party(), 120, "Person or place");
    String note = Inputs.opt(in.note(), 300, "Note");
    if (kind.equals("ISSUE")) {
      Inputs.need(party, "Who it was issued to");
    }
    if (kind.equals("ADJUST")) {
      Inputs.need(note, "Reason for the correction");
    }
    int signed = kind.equals("ISSUE") ? -q : q;
    tx.executeWithoutResult(t -> move(itemId, kind, signed, party, null, note, null));
    audit.record("inventory.movement", "inv_item", itemId.toString(), null, Map.of("kind", kind));
    return detail(itemId);
  }

  /**
   * Writes a movement, refusing to take stock below zero. Must run inside a transaction; the item
   * row is locked so that two people cannot take the same last piece.
   */
  public void move(
      UUID itemId,
      String kind,
      int quantity,
      String party,
      String reference,
      String note,
      UUID orderLine) {
    String name =
        jdbc.sql("select name from inv_item where id = ? for update")
            .param(itemId)
            .query(String.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Item"));
    long stock =
        jdbc.sql("select coalesce(sum(quantity), 0) from inv_movement where item_id = ?")
            .param(itemId)
            .query(Long.class)
            .single();
    if (stock + quantity < 0) {
      throw ApiException.conflict("not_enough", "Only " + stock + " of " + name + " are in stock.");
    }
    jdbc.sql(
            "insert into inv_movement (organization_id, item_id, kind, quantity, party, reference, note, order_line_id, recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            TenantContext.requireOrganizationId(),
            itemId,
            kind,
            quantity,
            party,
            reference,
            note,
            orderLine,
            InventorySupport.me())
        .update();
  }
}
