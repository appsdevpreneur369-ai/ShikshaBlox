package com.shikshablox.modules.inventory;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The asset register and its maintenance dates. */
@Service
public class AssetService {

  public record Asset(
      UUID id,
      String tag,
      String name,
      String category,
      String location,
      String custodian,
      UUID vendorId,
      String vendor,
      LocalDate purchasedOn,
      long costPaise,
      LocalDate warrantyUntil,
      String status,
      String note,
      Integer serviceEveryDays,
      LocalDate serviceDue,
      boolean dueSoon) {}

  public record AssetInput(
      String tag,
      String name,
      String category,
      String location,
      String custodian,
      UUID vendorId,
      LocalDate purchasedOn,
      Long costPaise,
      LocalDate warrantyUntil,
      String status,
      String note,
      Integer serviceEveryDays,
      LocalDate serviceDue) {}

  public record Maintenance(UUID id, LocalDate doneOn, String note, long costPaise, String by) {}

  public record Detail(Asset asset, List<Maintenance> services) {}

  private static final Set<String> STATUSES = Set.of("IN_USE", "IN_STORE", "REPAIR", "DISPOSED");

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final InventorySupport support;

  AssetService(
      JdbcClient jdbc, TransactionTemplate tx, AuditService audit, InventorySupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
  }

  private List<Asset> assets(String where, Map<String, Object> params) {
    LocalDate soon = Inputs.today().plusDays(14);
    return jdbc.sql(
            "select a.id, a.tag, a.name, a.category, a.location, a.custodian, a.vendor_id, v.name, a.purchased_on, a.cost_paise,"
                + " a.warranty_until, a.status, a.note, a.service_every_days, a.service_due from inv_asset a left join inv_vendor v on v.id = a.vendor_id"
                + where
                + " order by (a.status = 'DISPOSED'), a.service_due nulls last, a.tag")
        .params(params)
        .query((rs, i) -> {
          var bought = rs.getDate(9);
          var warranty = rs.getDate(11);
          var due = rs.getDate(15);
          String status = rs.getString(12);
          return new Asset(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getString(6),
              rs.getObject(7, UUID.class),
              rs.getString(8),
              bought == null ? null : bought.toLocalDate(),
              rs.getLong(10),
              warranty == null ? null : warranty.toLocalDate(),
              status,
              rs.getString(13),
              (Integer) rs.getObject(14),
              due == null ? null : due.toLocalDate(),
              !status.equals("DISPOSED") && due != null && !due.toLocalDate().isAfter(soon));
        })
        .list();
  }

  public List<Asset> assets() {
    support.require("asset_register");
    return assets("", Map.of());
  }

  public Detail detail(UUID id) {
    support.require("asset_register");
    Asset a =
        assets(" where a.id = :id", Map.of("id", id)).stream()
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("Asset"));
    List<Maintenance> services =
        jdbc.sql(
                "select s.id, s.done_on, s.note, s.cost_paise, u.display_name from inv_service s left join app_user u on u.id = s.recorded_by where s.asset_id = ? order by s.done_on desc")
            .param(id)
            .query((rs, i) ->
                new Maintenance(
                    rs.getObject(1, UUID.class),
                    rs.getDate(2).toLocalDate(),
                    rs.getString(3),
                    rs.getLong(4),
                    rs.getString(5)))
            .list();
    return new Detail(a, services);
  }

  public Detail save(UUID id, AssetInput in) {
    support.require("asset_register");
    Asset old = id == null ? null : detail(id).asset();
    if (old != null && old.status().equals("DISPOSED")) {
      throw ApiException.conflict("disposed", "A disposed asset is kept as it was.");
    }
    String status = in.status() == null ? "IN_USE" : Inputs.oneOf(in.status(), STATUSES, "status");
    String note = Inputs.opt(in.note(), 500, "Note");
    if (status.equals("DISPOSED")) {
      Inputs.need(note, "How it was disposed of");
    }
    Integer every =
        in.serviceEveryDays() == null
            ? null
            : Inputs.between(in.serviceEveryDays(), 1, 3650, "Service interval");
    Object[] values = {
      Inputs.req(in.tag(), 30, "Tag number").toUpperCase(java.util.Locale.ROOT),
      Inputs.req(in.name(), 120, "Name"),
      Inputs.opt(in.category(), 60, "Category"),
      Inputs.opt(in.location(), 80, "Location"),
      Inputs.opt(in.custodian(), 120, "In whose care"),
      in.vendorId(),
      in.purchasedOn(),
      Inputs.paise(in.costPaise(), "the cost"),
      in.warrantyUntil(),
      status,
      note,
      every,
      in.serviceDue() == null && every != null ? Inputs.today().plusDays(every) : in.serviceDue()
    };
    UUID saved = id == null ? UUID.randomUUID() : id;
    try {
      if (old == null) {
        jdbc.sql(
                "insert into inv_asset (tag, name, category, location, custodian, vendor_id, purchased_on, cost_paise, warranty_until, status, note, service_every_days, service_due, id, organization_id)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
            .params(values)
            .params(saved, TenantContext.requireOrganizationId())
            .update();
      } else {
        jdbc.sql(
                "update inv_asset set tag = ?, name = ?, category = ?, location = ?, custodian = ?, vendor_id = ?, purchased_on = ?, cost_paise = ?, warranty_until = ?, status = ?, note = ?, service_every_days = ?, service_due = ? where id = ?")
            .params(values)
            .param(saved)
            .update();
      }
    } catch (DuplicateKeyException e) {
      throw ApiException.conflict("duplicate", "There is already an asset with this tag number.");
    }
    audit.record("inventory.asset_saved", "inv_asset", saved.toString(), null, null);
    return detail(saved);
  }

  /** Records maintenance and moves the next date on. */
  public Detail service(UUID id, LocalDate doneOn, String note, Long costPaise) {
    support.require("asset_service");
    Asset a = detail(id).asset();
    LocalDate on = doneOn == null ? Inputs.today() : doneOn;
    if (on.isAfter(Inputs.today())) {
      throw ApiException.badRequest("invalid_value", "The date cannot be in the future.");
    }
    String what = Inputs.req(note, 500, "What was done");
    long cost = Inputs.paise(costPaise, "the cost");
    tx.executeWithoutResult(t -> {
      jdbc.sql(
              "insert into inv_service (organization_id, asset_id, done_on, note, cost_paise, recorded_by) values (?, ?, ?, ?, ?, ?)")
          .params(TenantContext.requireOrganizationId(), id, on, what, cost, InventorySupport.me())
          .update();
      if (a.serviceEveryDays() != null) {
        jdbc.sql("update inv_asset set service_due = ? where id = ?")
            .params(on.plusDays(a.serviceEveryDays()), id)
            .update();
      }
      audit.record("inventory.asset_serviced", "inv_asset", id.toString(), null, null);
    });
    return detail(id);
  }
}
