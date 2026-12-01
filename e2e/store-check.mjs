// End-to-end check of the school store (M46): products, sizes and kits from stock, counter sales
// that cannot be charged twice or oversell, fees payment, returns, parent pre-orders and
// collection, takings, screens and permissions. Receipts are kept by design; the check leaves its
// "qa…" products marked as not on sale.
// Usage: SEED_PASSWORD=... node store-check.mjs <school site url> <studio url> [outDir]
import { randomUUID } from "node:crypto";
import { start } from "./lib/check.mjs";

const t = await start("store");
const { check, RUN } = t;
const admin = await t.admin();
const keeper = await t.signIn("store@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  for (const p of (await keeper.api("store/catalogue")).body?.products ?? []) {
    if (p.name.startsWith("qa") && p.active)
      await keeper.put(`store/products/${p.id}`, { ...p, active: false, preorder: false });
  }
  for (const o of (await keeper.api("store/orders")).body ?? []) {
    if (o.studentName.startsWith("qa") && ["PLACED", "READY"].includes(o.status))
      await keeper.post(`store/orders/${o.id}/cancel`);
  }
  for (const i of (await keeper.api("inventory/items")).body ?? []) {
    if (i.name.startsWith("qa") && i.active)
      await keeper.put(`inventory/items/${i.id}`, { ...i, active: false });
  }
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await teacher.api("store/catalogue")).status === 403, "A teacher saw the store counter");
  const a = await t.student(admin, "Indu", { parent: true });
  const item = async (n, opening) =>
    (
      await keeper.post("inventory/items", {
        code: `${RUN}-${n}`,
        name: `${RUN} ${n}`,
        unit: "piece",
        opening,
      })
    ).body.item.id;
  const cap = await item("Cap", 3);
  const belt = await item("Belt", 10);
  const cat = await keeper.post("store/products", { name: `${RUN} Kit`, category: "KIT" });
  const product = cat.body.products.find((p) => p.name === `${RUN} Kit`);
  check(
    (await keeper.post(`store/products/${product.id}/sizes`, { label: "A", pricePaise: 100 }))
      .status === 400,
    "A size without stock items",
  );
  const sized = await keeper.post(`store/products/${product.id}/sizes`, {
    label: "Set",
    pricePaise: 25000,
    parts: [
      { itemId: cap, quantity: 1 },
      { itemId: belt, quantity: 2 },
    ],
  });
  const size = sized.body.products.find((p) => p.id === product.id).variants[0];
  check(size.available === 3, `Kit availability: ${size.available}`);

  const sale = (quantity, extra = {}) => ({
    requestId: randomUUID(),
    customer: `${RUN} Buyer`,
    payment: "CASH",
    lines: [{ variantId: size.id, quantity }],
    ...extra,
  });
  check((await keeper.post("store/sales", sale(4))).status === 409, "Sold more than in stock");
  const first = sale(1);
  const sold = await keeper.post("store/sales", first);
  check(sold.status === 201 && sold.body.totalPaise === 25000, `Sale: ${sold.status}`);
  const again = await keeper.post("store/sales", first);
  check(again.body?.id === sold.body.id, "The same sale was charged twice");
  const stockOf = async (id) => (await keeper.api(`inventory/items/${id}`)).body.item.inStock;
  check((await stockOf(cap)) === 2 && (await stockOf(belt)) === 8, "Kit parts not taken");

  const back = (body) => keeper.post(`store/sales/${sold.body.id}/returns`, body);
  const line = sold.body.lines[0].id;
  check(
    (await back({ lineId: line, quantity: 1, refund: "CASH", restock: true })).status === 400,
    "A return without a reason",
  );
  const returned = await back({
    lineId: line,
    quantity: 1,
    refund: "CASH",
    restock: true,
    reason: "Wrong size",
  });
  check(returned.body?.returnedPaise === 25000 && (await stockOf(cap)) === 3, "Return");
  check(
    (await back({ lineId: line, quantity: 1, refund: "CASH", reason: "x" })).status === 409,
    "Returned twice",
  );

  const heads = (await admin.api("fees/overview")).body?.heads?.filter((h) => h.active) ?? [];
  check(
    (await keeper.post("store/sales", sale(1, { payment: "FEES", headId: heads[0]?.id })))
      .status === 400,
    "Added to fees without a student",
  );
  const onFees = await keeper.post(
    "store/sales",
    sale(1, { payment: "FEES", headId: heads[0]?.id, studentId: a.id }),
  );
  check(onFees.status === 201, `Fees sale: ${onFees.status} ${JSON.stringify(onFees.body)}`);
  const ledger = JSON.stringify((await admin.api(`fees/students/${a.id}`)).body);
  check(ledger.includes(`School store ${onFees.body?.number}`), "No charge on the fee account");

  const parent = await t.parent(admin, a.guardianId);
  const view = (await parent.call("x/store")).body?.data;
  check(
    view?.products?.some((p) => p.name === `${RUN} Kit`),
    "The product is not offered",
  );
  check(!JSON.stringify(view).includes('"available"'), "Families see stock quantities");
  await parent.home("parent-store");
  await parent.page.getByText("Order for collection").click();
  await parent.page.getByLabel(`How many: ${RUN} Kit · Set`).fill("1");
  await parent.page.getByRole("button", { name: "Place order" }).click();
  await t.seen(parent.page.getByText(/W-\d{4}.*Received/), "Order not confirmed on screen");
  await t.fits(parent.page, "parent-ordered");

  const order = (await keeper.api("store/orders")).body.find((o) => o.studentId === a.id);
  await keeper.post(`store/orders/${order.id}/ready`);
  check(
    (await parent.call("x/store/cancel", { studentId: a.id, orderId: order.id })).status === 409,
    "Cancelled a packed order",
  );
  const handed = await keeper.post(`store/orders/${order.id}/collect`, {
    requestId: randomUUID(),
    payment: "UPI",
    reference: RUN,
  });
  check(handed.status === 200 && handed.body.totalPaise === 25000, `Collect: ${handed.status}`);
  check(
    (
      await keeper.post(`store/orders/${order.id}/collect`, {
        requestId: randomUUID(),
        payment: "CASH",
      })
    ).status === 409,
    "Collected twice",
  );
  const day = (await keeper.api("store/day")).body;
  check(
    day?.takings?.some((x) => x.payment === "UPI" && x.salesPaise >= 25000),
    "Takings",
  );

  await t.open(keeper, "/store", "keeper-counter", "School store");
  await keeper.page.getByRole("button", { name: "Day's sales" }).click();
  await t.seen(keeper.page.getByText(`${RUN} Buyer`), "Sales not on screen");
  await t.fits(keeper.page, "keeper-day");
  await keeper.page.getByRole("button", { name: "Products" }).click();
  await t.fits(keeper.page, "keeper-products");
  await keeper.page.goto(`${t.studio}/print/store-receipt?id=${handed.body?.id}`);
  await t.seen(keeper.page.getByText("School store receipt"), "Receipt page");
  await t.fits(keeper.page, "receipt");
});
