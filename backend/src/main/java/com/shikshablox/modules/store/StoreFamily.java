package com.shikshablox.modules.store;

import com.fasterxml.jackson.databind.JsonNode;
import com.shikshablox.platform.shared.FamilyFeature;
import com.shikshablox.platform.shared.Inputs;
import com.shikshablox.platform.shared.web.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Pre-ordering from the school store; payment happens at the counter on collection. */
@Component
class StoreFamily implements FamilyFeature {

  record Size(UUID id, String label, long pricePaise, boolean inStock) {}

  record Item(UUID id, String name, String category, String description, List<Size> sizes) {}

  record ChildOrders(UUID studentId, String name, List<StoreService.Order> orders) {}

  record View(List<Item> products, List<ChildOrders> children) {}

  private final StoreService store;

  StoreFamily(StoreService store) {
    this.store = store;
  }

  @Override
  public String key() {
    return "store";
  }

  @Override
  public Object view(Family family) {
    if (!store.available() || family.children().isEmpty()) {
      return null;
    }
    // Families are told whether something is there, not how many.
    List<Item> products =
        store.forSale().stream()
            .map(p ->
                new Item(
                    p.id(),
                    p.name(),
                    p.category(),
                    p.description(),
                    p.variants().stream()
                        .filter(StoreService.Variant::active)
                        .map(v -> new Size(v.id(), v.label(), v.pricePaise(), v.available() > 0))
                        .toList()))
            .toList();
    List<ChildOrders> children =
        family.children().stream()
            .map(c -> new ChildOrders(c.id(), c.name(), store.ordersFor(c.id())))
            .toList();
    if (products.isEmpty() && children.stream().allMatch(c -> c.orders().isEmpty())) {
      return null;
    }
    return new View(products, children);
  }

  @Override
  public void act(Family family, String action, JsonNode body) {
    if (!store.available()) {
      throw ApiException.notFound("Action");
    }
    UUID student = family.child(Inputs.uuid(body, "studentId")).id();
    switch (action) {
      case "order" -> {
        List<StoreService.Wanted> wanted = new ArrayList<>();
        JsonNode lines = body.get("lines");
        if (lines != null && lines.isArray()) {
          lines.forEach(l ->
              wanted.add(
                  new StoreService.Wanted(
                      Inputs.uuid(l, "variantId"), l.path("quantity").asInt(1))));
        }
        store.placeOrder(student, family.guardianId(), wanted);
      }
      case "cancel" -> store.cancelOrder(student, Inputs.uuid(body, "orderId"));
      default -> throw ApiException.notFound("Action");
    }
  }
}
