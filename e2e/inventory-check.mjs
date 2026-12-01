// End-to-end check of procurement and inventory (M21): vendors, items and stock that cannot go
// below zero, staff requests with approval, purchase orders and goods received, the export, the
// asset register with maintenance, screens and permissions. Stock history is kept by design, so
// each run leaves its "qa…" items, marked as not in use.
// Usage: SEED_PASSWORD=... node inventory-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("inventory");
const { check, RUN } = t;
const admin = await t.admin();
const store = await t.signIn("store@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  for (const i of (await store.api("inventory/items")).body ?? []) {
    if (i.name.startsWith("qa") && i.active)
      await store.put(`inventory/items/${i.id}`, { ...i, active: false });
  }
  for (const v of (await store.api("inventory/vendors")).body ?? []) {
    if (v.name.startsWith("qa") && v.active)
      await store.put(`inventory/vendors/${v.id}`, { ...v, active: false });
  }
}

await t.run(cleanup, async () => {
  check((await teacher.api("inventory/items")).status === 403, "A teacher saw the stock");
  check((await teacher.api("inventory/my-requests")).status === 200, "A teacher cannot ask");
  check(
    (await store.post("inventory/vendors", { name: `${RUN} Bad`, gstin: "123" })).status === 400,
    "A short GSTIN",
  );
  const vendors = (await store.post("inventory/vendors", { name: `${RUN} Traders` })).body;
  const vendor = vendors?.find((v) => v.name === `${RUN} Traders`);
  const made = await store.post("inventory/items", {
    code: `${RUN}-1`,
    name: `${RUN} Chart paper`,
    unit: "sheet",
    reorderLevel: 5,
    opening: 10,
  });
  const item = made.body?.item;
  check(made.status === 201 && item?.inStock === 10, `Item: ${made.status}`);
  check(
    (await store.post(`inventory/items/${item.id}/movements`, { kind: "ISSUE", quantity: 2 }))
      .status === 400,
    "Issued to nobody",
  );
  check(
    (
      await store.post(`inventory/items/${item.id}/movements`, {
        kind: "ISSUE",
        quantity: 11,
        party: "x",
      })
    ).status === 409,
    "Stock went below zero",
  );
  const issued = await store.post(`inventory/items/${item.id}/movements`, {
    kind: "ISSUE",
    quantity: 6,
    party: "Class 2 A",
  });
  check(issued.body?.item?.inStock === 4 && issued.body.item.low, "Low stock not flagged");
  check(
    (await store.post(`inventory/items/${item.id}/movements`, { kind: "ADJUST", quantity: -1 }))
      .status === 400,
    "A correction without a reason",
  );

  // A teacher asks, the office approves, the store hands out what there is.
  const asked = await teacher.post("inventory/my-requests", {
    reason: `${RUN} display board`,
    lines: [{ itemId: item.id, quantity: 9 }],
  });
  const request = asked.body?.requests?.[0];
  check(asked.status === 201 && request?.status === "SUBMITTED", `Request: ${asked.status}`);
  check(
    (await store.post(`inventory/requests/${request.id}/decide`, { approve: true })).status === 403,
    "The store keeper approved",
  );
  check(
    (await store.post(`inventory/requests/${request.id}/issue`)).status === 409,
    "Issued before approval",
  );
  await admin.post(`inventory/requests/${request.id}/decide`, { approve: true });
  const handed = await store.post(`inventory/requests/${request.id}/issue`);
  check(
    handed.body?.find((r) => r.id === request.id)?.lines[0].issued === 4,
    `Hand out: ${handed.status}`,
  );

  // Order, approve, receive in two parts.
  const order = await store.post("inventory/orders", {
    vendorId: vendor.id,
    lines: [{ itemId: item.id, quantity: 20, unitPricePaise: 1000, taxPercent: 18 }],
  });
  const o = order.body;
  check(order.status === 201 && o.taxPaise === 3600, `Order: ${order.status}`);
  check(
    (await store.post(`inventory/orders/${o.id}/approve`)).status === 403,
    "The store keeper approved an order",
  );
  const receive = (q) =>
    store.post(`inventory/orders/${o.id}/receive`, {
      invoiceNo: `${RUN}-INV`,
      lines: [{ lineId: o.lines[0].id, quantity: q }],
    });
  check((await receive(1)).status === 409, "Received against a draft");
  await admin.post(`inventory/orders/${o.id}/approve`);
  check((await receive(21)).status === 400, "Received more than ordered");
  check((await receive(15)).body?.status === "APPROVED", "First delivery");
  check((await store.post(`inventory/orders/${o.id}/cancel`)).status === 409, "Cancelled");
  check((await receive(5)).body?.status === "CLOSED", "The order did not close");
  check(
    (await store.api(`inventory/items/${item.id}`)).body.item.inStock === 20,
    "Stock after delivery",
  );
  const csv = (await store.api("inventory/purchases.csv")).body?.csv ?? "";
  check(csv.includes(`${RUN}-INV`) && csv.includes("150.00"), "Export");

  const asset = await store.post("inventory/assets", {
    tag: `${RUN}-A`,
    name: `${RUN} Fan`,
    serviceEveryDays: 30,
    serviceDue: t.today,
    status: "IN_USE",
  });
  const id = asset.body?.asset?.id;
  check(asset.status === 201 && asset.body.asset.dueSoon, `Asset: ${asset.status}`);
  const serviced = await store.post(`inventory/assets/${id}/service`, { note: "Cleaned" });
  check(serviced.body?.asset?.serviceDue === t.addDays(t.today, 30), "Next maintenance date");
  check(
    (await store.put(`inventory/assets/${id}`, { ...serviced.body.asset, status: "DISPOSED" }))
      .status === 400,
    "Disposed without a note",
  );

  await t.open(teacher, "/inventory", "teacher-ask", "Stores");
  await t.open(store, "/inventory", "store-stock", "Stores");
  await store.page.getByRole("button", { name: "Purchase orders" }).click();
  await t.seen(store.page.getByText(`${RUN} Traders`), "Order not on screen");
  await t.fits(store.page, "store-orders");
  await store.page.getByRole("button", { name: "Assets" }).click();
  await t.seen(store.page.getByText(`${RUN} Fan`), "Asset not on screen");
  await t.fits(store.page, "store-assets");
  await t.open(admin, "/inventory", "admin-requests", "Stores");

  await store.put(`inventory/assets/${id}`, {
    ...serviced.body.asset,
    status: "DISPOSED",
    note: "Automated check",
  });
});
