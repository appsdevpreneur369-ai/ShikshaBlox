// End-to-end check of meals and the canteen (M16): dishes and menu, allergy refusal, the wallet
// (no double charge, no overdraft, daily limit, undo, pay back), serving with warnings, the meal
// register, the parent's choices, screens and permissions.
// Wallet history is kept by design: the check empties the test wallet, renames that student to
// "Canteen test …", marks them as having left and leaves its dishes marked as not on sale.
// Usage: SEED_PASSWORD=... node meals-check.mjs <school site url> <studio url> [outDir]
import { randomUUID } from "node:crypto";
import { start } from "./lib/check.mjs";

const t = await start("meals");
const { check, RUN } = t;
const admin = await t.admin();
const canteen = await t.signIn("canteen@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  for (const i of (await canteen.api("meals/home")).body?.items ?? []) {
    if (i.name.startsWith("qa") && i.active)
      await canteen.put(`meals/items/${i.id}`, { ...i, active: false });
  }
  for (const s of (await admin.api("sis/students?status=ALL&q=qa")).body ?? []) {
    if (!/^qa\d{6} /.test(s.name)) continue;
    const w = (await canteen.api(`meals/students/${s.id}`)).body;
    if (w?.balancePaise > 0)
      await canteen.post(`meals/students/${s.id}/refunds`, {
        requestId: randomUUID(),
        amountPaise: w.balancePaise,
        payment: "CASH",
        note: "Automated check",
      });
    if ((await admin.del(`sis/students/${s.id}`)).status !== 409) continue;
    // Kept for its money history: renamed so that later checks leave it alone, and marked as left.
    const full = (await admin.api(`sis/students/${s.id}`)).body?.student;
    const renamed = await admin.put(`sis/students/${s.id}`, {
      ...full,
      name: `Canteen test ${s.name.slice(2, 8)}`,
    });
    check(renamed.status < 300, `Could not rename the kept test student: ${renamed.status}`);
    await admin.post(`sis/students/${s.id}/withdraw`, {
      date: t.today,
      reason: "Automated check",
      alumni: false,
    });
  }
  for (const c of (await admin.api("comms/contacts?q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(c.name)) await admin.del(`comms/contacts/${c.id}`);
  }
}

await t.run(cleanup, async () => {
  check((await teacher.api("meals/home")).status === 403, "A teacher ran the canteen");
  const a = await t.student(admin, "Jaya", { parent: true });
  check(
    (await canteen.post("meals/items", { name: `${RUN} x`, pricePaise: 1, allergens: ["SUGAR"] }))
      .status === 400,
    "An unknown allergen",
  );
  const add = async (name, pricePaise, allergens = []) =>
    (
      await canteen.post("meals/items", { name: `${RUN} ${name}`, pricePaise, allergens })
    ).body.items.find((i) => i.name === `${RUN} ${name}`);
  const rice = await add("Rice", 4000);
  const sweet = await add("Peanut sweet", 1500, ["PEANUT"]);
  await canteen.put("meals/menu", { day: t.today, meal: "LUNCH", itemIds: [rice.id, sweet.id] });

  const parent = await t.parent(admin, a.guardianId);
  await parent.home("parent-meals");
  await parent.page.getByText("Diet, allergies and daily limit").click();
  const form = parent.page.getByRole("form", { name: `Canteen choices for ${a.name}` });
  await form.getByLabel("peanut", { exact: true }).check();
  await form.getByLabel(/Most to spend/).fill("100");
  await form.getByRole("button", { name: "Save choices" }).click();
  await t.seen(parent.page.getByText("Saved. The canteen will see this."), "Choices not saved");
  await t.fits(parent.page, "parent-choices");

  const base = `meals/students/${a.id}`;
  const w = (await canteen.api(base)).body;
  check(w.profile.allergens.includes("PEANUT") && w.profile.dailyLimitPaise === 10000, "Profile");
  const pay = (path, body) => canteen.post(`${base}/${path}`, { requestId: randomUUID(), ...body });
  const buy = (item, quantity = 1) => pay("purchases", { lines: [{ itemId: item.id, quantity }] });
  check((await buy(rice)).status === 409, "Bought with an empty wallet");
  const top = { requestId: randomUUID(), amountPaise: 50000, payment: "CASH" };
  await canteen.post(`${base}/topups`, top);
  const twice = await canteen.post(`${base}/topups`, top);
  check(twice.body?.balancePaise === 50000, `Top-up twice: ${twice.body?.balancePaise}`);
  const allergy = await buy(sweet);
  check(
    allergy.status === 409 && /peanut/.test(allergy.body?.detail ?? ""),
    `Allergy: ${allergy.status} ${JSON.stringify(allergy.body)}`,
  );
  const bought = await buy(rice, 2);
  check(bought.body?.balancePaise === 42000, `Purchase: ${bought.status}`);
  check((await buy(rice)).status === 409, "Over the daily limit");
  const entry = bought.body.entries.find((e) => e.kind === "PURCHASE");
  const undone = await canteen.post(`${base}/entries/${entry.id}/reverse`, { reason: "Mistake" });
  check(undone.body?.balancePaise === 50000 && undone.body.spentTodayPaise === 0, "Undo");
  check(
    (await canteen.post(`${base}/entries/${entry.id}/reverse`, { reason: "x" })).status === 409,
    "Undone twice",
  );
  check((await buy(rice)).status === 200, "Could not buy after the undo");
  check(
    (await pay("refunds", { amountPaise: 90000, payment: "CASH", note: "x" })).status === 409,
    "Paid back more than the balance",
  );
  check((await admin.del(`sis/students/${a.id}`)).status === 409, "Deleted a wallet holder");

  const warned = (
    await canteen.api(`meals/serving?sectionId=${a.sectionId}&meal=LUNCH`)
  ).body?.find((d) => d.studentId === a.id);
  check(
    warned?.warnings.some((x) => x.includes(`${RUN} Peanut sweet`)),
    `Serving warning: ${JSON.stringify(warned)}`,
  );
  const served = await canteen.post("meals/serving", {
    sectionId: a.sectionId,
    meal: "LUNCH",
    served: [a.id],
  });
  check(served.body?.find((d) => d.studentId === a.id)?.served === true, "Serving not saved");
  const logged = await canteen.post("meals/log", { meal: "LUNCH", served: 42, grainGrams: 6000 });
  check(
    logged.body?.rows?.some((r) => r.day === t.today && r.logged === 42 && r.marked >= 1),
    "Meal register",
  );

  await t.open(canteen, "/meals", "canteen-counter", "Canteen");
  await canteen.page.getByLabel("Student").fill(a.name);
  await canteen.page
    .getByRole("button", { name: new RegExp(a.name) })
    .first()
    .click();
  await t.seen(canteen.page.getByText(/Avoid: Peanut/), "Allergy not shown at the counter");
  await t.fits(canteen.page, "canteen-wallet");
  await canteen.page.getByRole("button", { name: "Menu & dishes" }).click();
  await t.fits(canteen.page, "canteen-menu");
  await canteen.page.getByRole("button", { name: "Register" }).click();
  await t.seen(canteen.page.getByText("42 in the register"), "Register not on screen");
  await t.fits(canteen.page, "canteen-register");
});
