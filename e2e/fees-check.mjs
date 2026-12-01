// End-to-end check of fees (M06): the seeded plans and dues, one-off fees with a late fee, partial
// and repeated payments, two simultaneous collections, receipt cancellation, concessions and refunds
// with separate approval, day book, accounting export, cashier closing, reminders, the demo parent's
// view, the Studio screens on a phone and permissions. Works on its own "qa…" fees and removes them.
// Usage: SEED_PASSWORD=... node fees-check.mjs <site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import { randomUUID } from "node:crypto";
import fs from "node:fs";

const [site, studio, out = "fees-shots"] = process.argv.slice(2).map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node fees-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const browser = await chromium.launch();
const ist = (d) => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(d);
const today = ist(new Date());
const ago = (n) => ist(new Date(Date.now() - n * 86400000));
const ahead = (n) => ist(new Date(Date.now() + n * 86400000));
const check = (ok, message) => {
  if (!ok) problems.push(message);
};

async function signIn(ctx, email) {
  const p = await ctx.newPage();
  await p.goto(`${studio}/login`);
  await p.getByLabel("Email").fill(email);
  await p.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
  await p.getByRole("button", { name: "Sign in" }).click();
  await p.waitForURL(/dashboard/, { timeout: 60000 });
  const api = async (path, o = {}) => {
    const r = await ctx.request.fetch(`${studio}/api/backend/${path}`, {
      headers: { "X-Studio": "1" },
      ...o,
    });
    const t = r.status() === 204 ? "" : await r.text();
    let body = null;
    try {
      body = t ? JSON.parse(t) : null;
    } catch {
      body = t;
    }
    return { status: r.status(), body, headers: r.headers() };
  };
  const post = (path, data) => api(path, { method: "POST", data: data ?? {} });
  return { ctx, page: p, api, post };
}

const acc = await signIn(
  await browser.newContext({ ...devices["Galaxy S8"] }),
  "accounts@greenfield.test",
);
const admin = await signIn(await browser.newContext(), "admin@greenfield.test");

const diya = (await acc.api("fees/students?q=Diya%20Verma")).body?.[0];
if (!diya) throw new Error("Demo student Diya Verma not found");
const ledger = async () => (await acc.api(`fees/students/${diya.id}`)).body;
const mine = (l) => (l?.charges ?? []).filter((c) => c.label.includes("qa") && !c.cancelled);
const find = (l, label) => (l?.charges ?? []).find((c) => c.label === label && !c.cancelled);

// Undoes this (or an interrupted) run: refund or cancel its receipts, then remove its fees.
async function cleanup() {
  const receipts = (await acc.api(`fees/students/${diya.id}/receipts`)).body ?? [];
  for (const r of receipts) {
    if (r.status !== "VALID" || !r.lines.some((l) => l.label.includes("qa"))) continue;
    const cancelled = await acc.post(`fees/payments/${r.id}/cancel`, {
      reason: "Automated check clean-up",
    });
    if (cancelled.status === 200) continue;
    for (const f of (await acc.api("fees/refunds")).body ?? []) {
      if (f.paymentId !== r.id) continue;
      if (f.status === "REQUESTED")
        await admin.post(`fees/refunds/${f.id}/decision`, { decision: "REJECTED" });
      if (f.status === "APPROVED") await acc.post(`fees/refunds/${f.id}/pay`, { mode: "CASH" });
    }
    const left =
      r.amountPaise - ((await acc.api(`fees/payments/${r.id}`)).body?.refundedPaise ?? 0);
    if (left > 0) {
      const list =
        (
          await acc.post("fees/refunds", {
            paymentId: r.id,
            amountPaise: left,
            reason: "Automated check clean-up",
          })
        ).body ?? [];
      const f = list.find((x) => x.paymentId === r.id && x.status === "REQUESTED");
      await admin.post(`fees/refunds/${f?.id}/decision`, { decision: "APPROVED" });
      await acc.post(`fees/refunds/${f?.id}/pay`, { mode: "CASH" });
    }
  }
  for (const c of (await ledger())?.concessions ?? []) {
    if (!c.reason.startsWith("qa")) continue;
    if (c.status === "PENDING")
      await admin.post(`fees/concessions/${c.id}/decision`, { decision: "REJECTED" });
    if (c.status === "APPROVED")
      await admin.post(`fees/concessions/${c.id}/decision`, { decision: "REVOKED" });
  }
  for (const c of mine(await ledger())) {
    if (c.kind === "LATE") continue;
    const r = await acc.post(`fees/charges/${c.id}/cancel`, { reason: "Automated check clean-up" });
    if (r.status !== 200) problems.push(`Clean-up of ${c.label}: ${r.status}`);
  }
}

try {
  await cleanup();

  // Seeded set-up.
  const ov = (await acc.api("fees/overview")).body;
  check(ov?.plans?.length >= 8, `Seeded plans: ${ov?.plans?.length}`);
  check(
    ov?.plans?.every((p) => p.assigned === p.students),
    "A seeded plan was not applied to every student",
  );
  check(ov?.settings?.upiId?.endsWith("@notarealbank"), "Demo UPI ID must be a fake one");
  const dues = (await acc.api("fees/dues?overdueOnly=true")).body ?? [];
  check(
    dues.some((d) => d.name === "Aarav Sharma" && d.overduePaise > 0),
    "Aarav has no overdue fee",
  );
  const summary = (await acc.api("fees/summary")).body;
  check(
    summary &&
      summary.billedPaise ===
        summary.concessionPaise + summary.collectedPaise + summary.outstandingPaise,
    `Summary does not add up: ${JSON.stringify(summary)}`,
  );
  const badUpi = await acc.api("fees/settings", {
    method: "PUT",
    data: { ...ov.settings, upiId: "not a upi id" },
  });
  check(badUpi.status === 400, `Bad UPI ID returned ${badUpi.status}`);

  // One-off fees.
  let head = ov.heads.find((h) => h.name === "Activity fee");
  const oldLabel = `${RUN} old fee`;
  const newLabel = `${RUN} new fee`;
  await acc.post(`fees/students/${diya.id}/charges`, {
    headId: head.id,
    label: oldLabel,
    amountPaise: 100000,
    dueDate: ago(40),
  });
  await acc.post(`fees/students/${diya.id}/charges`, {
    headId: head.id,
    label: newLabel,
    amountPaise: 50000,
    dueDate: ahead(20),
  });
  const negative = await acc.post(`fees/students/${diya.id}/charges`, {
    headId: head.id,
    label: `${RUN} bad`,
    amountPaise: -5,
  });
  check(negative.status === 400, `Negative fee returned ${negative.status}`);
  let l = await ledger();
  let a = find(l, oldLabel);
  let b = find(l, newLabel);
  check(
    a?.overdue && a.lateFeeNowPaise === 10000,
    `Late fee on the old fee: ${a?.lateFeeNowPaise}`,
  );
  check(b && !b.overdue && b.lateFeeNowPaise === 0, "The new fee should not be overdue");
  const pay = (amountPaise, extra = {}) =>
    acc.post("fees/payments", {
      studentId: diya.id,
      chargeIds: [a.id, b.id],
      amountPaise,
      mode: "CASH",
      requestId: randomUUID(),
      ...extra,
    });

  check((await pay(999999)).status === 400, "Overpayment was accepted");
  check((await pay(1000, { mode: "UPI" })).status === 400, "UPI without a reference was accepted");
  check(
    (await pay(1000, { paidOn: ahead(2) })).status === 400,
    "A future payment date was accepted",
  );
  check(
    find(await ledger(), `Late fee: ${oldLabel}`) === undefined,
    "A rejected payment left a late fee behind",
  );

  // Part payment: oldest first, late fee raised, same request twice gives one receipt.
  const requestId = randomUUID();
  const first = await pay(70000, { requestId });
  check(
    first.status === 201 && first.body?.receiptNo?.startsWith("GDS-R"),
    `First receipt: ${first.status} ${JSON.stringify(first.body)?.slice(0, 200)}`,
  );
  const again = await pay(70000, { requestId });
  check(again.body?.id === first.body?.id, "A repeated request made a second receipt");
  l = await ledger();
  check(
    find(l, oldLabel)?.balancePaise === 30000,
    `Old fee balance: ${find(l, oldLabel)?.balancePaise}`,
  );
  check(find(l, newLabel)?.balancePaise === 50000, "Money went to the newer fee first");
  check(find(l, `Late fee: ${oldLabel}`)?.balancePaise === 10000, "Late fee not raised once");

  // Two cashiers at the same moment: only one can take the remaining 900.
  const both = await Promise.all([pay(90000), pay(90000)]);
  const won = both.filter((r) => r.status === 201);
  check(won.length === 1, `Simultaneous collections: ${both.map((r) => r.status)}`);
  check(
    mine(await ledger()).every((c) => c.balancePaise === 0),
    "Fees not settled after collection",
  );
  const second = won[0]?.body;
  check(
    Number(second?.receiptNo?.slice(5)) > Number(first.body?.receiptNo?.slice(5)),
    "Receipt numbers are not increasing",
  );

  // Cancelling receipts restores the balances and withdraws the late fee they raised.
  check(
    (await acc.post(`fees/payments/${second.id}/cancel`, { reason: "" })).status === 400,
    "Cancel without a reason was accepted",
  );
  await acc.post(`fees/payments/${second.id}/cancel`, { reason: `${RUN} wrong` });
  check(
    (await acc.post(`fees/payments/${second.id}/cancel`, { reason: "again" })).status === 409,
    "A receipt was cancelled twice",
  );
  await acc.post(`fees/payments/${first.body.id}/cancel`, { reason: `${RUN} wrong` });
  l = await ledger();
  check(
    find(l, oldLabel)?.balancePaise === 100000 && find(l, newLabel)?.balancePaise === 50000,
    "Balances not restored after cancelling",
  );
  check(
    find(l, `Late fee: ${oldLabel}`) === undefined,
    "Late fee stayed after its receipt was cancelled",
  );
  check(find(l, oldLabel)?.lateFeeNowPaise === 10000, "Late fee should apply again");

  // Concession: asked by accounts, approved only by the school admin.
  const asked = await acc.post("fees/concessions", {
    studentId: diya.id,
    headId: head.id,
    kind: "SCHOLARSHIP",
    percent: 10,
    reason: `${RUN} merit`,
  });
  const con = asked.body?.concessions?.find((c) => c.reason === `${RUN} merit`);
  check(con?.status === "PENDING", `Concession request: ${asked.status}`);
  check(
    (await acc.post(`fees/concessions/${con?.id}/decision`, { decision: "APPROVED" })).status ===
      403,
    "Accounts could approve a concession",
  );
  await admin.post(`fees/concessions/${con?.id}/decision`, { decision: "APPROVED" });
  l = await ledger();
  check(
    find(l, oldLabel)?.concessionPaise === 10000 && find(l, newLabel)?.concessionPaise === 5000,
    `Concession amounts: ${find(l, oldLabel)?.concessionPaise}, ${find(l, newLabel)?.concessionPaise}`,
  );
  check(
    (await admin.post(`fees/concessions/${con?.id}/decision`, { decision: "APPROVED" })).status ===
      409,
    "A concession was approved twice",
  );
  await admin.post(`fees/concessions/${con?.id}/decision`, { decision: "REVOKED" });
  check(
    find(await ledger(), oldLabel)?.concessionPaise === 0,
    "Withdrawn concession still applied",
  );

  // Full payment with the late fee waived, then a refund.
  a = find(await ledger(), oldLabel);
  b = find(await ledger(), newLabel);
  const full = await pay(150000, { waiveLateFee: true, mode: "UPI", reference: `${RUN}-UTR` });
  check(full.status === 201 && full.body?.lines?.length === 2, `Full payment: ${full.status}`);
  check(
    (await acc.post("fees/refunds", { paymentId: full.body.id, amountPaise: 150001, reason: "x" }))
      .status === 400,
    "Refund above the receipt was accepted",
  );
  const rq = await acc.post("fees/refunds", {
    paymentId: full.body.id,
    amountPaise: 20000,
    reason: `${RUN} refund`,
  });
  const refund = rq.body?.find((f) => f.reason === `${RUN} refund`);
  check(refund?.status === "REQUESTED", `Refund request: ${rq.status}`);
  check(
    (await acc.post(`fees/refunds/${refund?.id}/pay`, { mode: "CASH" })).status === 409,
    "An unapproved refund was paid",
  );
  check(
    (await acc.post(`fees/refunds/${refund?.id}/decision`, { decision: "APPROVED" })).status ===
      403,
    "Accounts could approve a refund",
  );
  await admin.post(`fees/refunds/${refund?.id}/decision`, { decision: "APPROVED" });
  const paid = (await acc.post(`fees/refunds/${refund?.id}/pay`, { mode: "CASH" })).body?.find(
    (f) => f.id === refund?.id,
  );
  check(
    paid?.status === "PAID" && paid.creditNoteNo?.startsWith("CN-"),
    `Refund payout: ${JSON.stringify(paid)}`,
  );
  l = await ledger();
  check(
    find(l, newLabel)?.balancePaise === 20000 && find(l, oldLabel)?.balancePaise === 0,
    "Refund should reopen the latest fee",
  );
  check(
    (await acc.post(`fees/payments/${full.body.id}/cancel`, { reason: "x" })).status === 409,
    "A refunded receipt was cancelled",
  );
  check(
    (await acc.post(`fees/charges/${find(l, oldLabel)?.id}/cancel`, { reason: "x" })).status ===
      409,
    "A paid fee was removed",
  );
  const kept = await admin.api(`sis/students/${diya.id}`, { method: "DELETE" });
  check(kept.status === 409, `Deleting a student with receipts returned ${kept.status}`);

  // Day book, export, closing.
  const book = (await acc.api(`fees/day-book?from=${today}&to=${today}`)).body;
  check(
    book?.receipts?.some((r) => r.id === full.body.id),
    "Day book lacks today's receipt",
  );
  check(
    book && book.netPaise === book.collectedPaise - book.refundedPaise,
    "Day book net is wrong",
  );
  check(
    book?.byMode?.reduce((s, x) => s + x.amountPaise, 0) ===
      book?.byHead?.reduce((s, x) => s + x.amountPaise, 0),
    "Totals by mode and by head differ",
  );
  const csv = await acc.api(`fees/export.csv?from=${today}&to=${today}`);
  const text = typeof csv.body === "string" ? csv.body : "";
  check(
    csv.headers["content-type"]?.includes("text/csv"),
    `Export type: ${csv.headers["content-type"]}`,
  );
  for (const want of [
    "Voucher type",
    full.body.receiptNo,
    paid?.creditNoteNo,
    "Activity fee",
    "1500.00",
    "200.00",
  ])
    check(text.includes(want), `Export lacks ${want}`);
  check(!text.includes(first.body.receiptNo + ","), "Export includes a cancelled receipt");
  let closing = (await acc.api("fees/closing")).body;
  if (!closing?.closed) {
    const wrong = await acc.post("fees/closing", { countedPaise: closing.expectedPaise + 100 });
    check(wrong.status === 400, `Closing with a difference and no note returned ${wrong.status}`);
    const done = await acc.post("fees/closing", {
      countedPaise: Math.max(0, closing.expectedPaise),
      note: "Automated check",
    });
    check(done.body?.closed, `Closing: ${done.status}`);
    check(
      (await acc.post("fees/closing", { countedPaise: 0, note: "x" })).status === 409,
      "A day was closed twice",
    );
  }

  // Reminders go through the communication hub (test provider on demo data).
  const aarav = dues.find((d) => d.name === "Aarav Sharma");
  const r1 = (await acc.post("fees/reminders", { studentIds: [aarav?.studentId] })).body;
  check(r1 && r1.sent + r1.skipped.length === 1, `Reminder: ${JSON.stringify(r1)}`);
  if (r1?.sent === 1) {
    const r2 = (await acc.post("fees/reminders", { studentIds: [aarav.studentId] })).body;
    check(
      r2?.sent === 0 && /recently/.test(r2.skipped.join()),
      `Repeat reminder: ${JSON.stringify(r2)}`,
    );
  }
  console.log(`reminder result: sent ${r1?.sent}, skipped ${r1?.skipped?.join("; ")}`);

  // Parent portal.
  const parent = await browser.newContext({ ...devices["Galaxy S8"] });
  const login = await parent.request.post(`${site}/api/portal/login`, {
    headers: { "X-Portal": "1" },
    data: { phone: "+91 90000 50001", pin: "2468" },
  });
  check(login.ok(), `Demo parent sign-in: ${login.status()}`);
  const kids = await (await parent.request.get(`${site}/api/portal/fees`)).json();
  check(
    Array.isArray(kids) &&
      kids.some(
        (k) =>
          k.name === "Aarav Sharma" &&
          k.fees.overduePaise > 0 &&
          k.fees.upiLink?.startsWith("upi://pay?pa=") &&
          k.fees.receipts.length > 0,
      ),
    "Parent view of Aarav's fees is incomplete",
  );
  check(
    Array.isArray(kids) && !kids.some((k) => k.name === "Diya Verma"),
    "Parent can see another family's child",
  );
  const pp = await parent.newPage();
  await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
  const sec = pp.getByRole("region", { name: "Fees" });
  await sec.waitFor({ timeout: 20000 }).catch(() => problems.push("Portal has no fees section"));
  const portalText = (await sec.textContent().catch(() => "")) ?? "";
  for (const w of ["Aarav Sharma", "past its due date", "by UPI", "Receipts ("])
    check(portalText.includes(w), `Portal section lacks "${w}"`);
  const ow = await pp.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check(ow <= 1, `Portal scrolls sideways by ${ow}px`);
  await sec.screenshot({ path: `${out}/portal.png` }).catch(() => {});
  const anon = await browser.newContext();
  check(
    (await anon.request.get(`${site}/api/portal/fees`)).status() === 401,
    "Signed-out portal request was allowed",
  );

  // Studio on a phone: collect a payment on screen, print it, open every tab.
  const uiLabel = `${RUN} counter fee`;
  await acc.post(`fees/students/${diya.id}/charges`, {
    headId: head.id,
    label: uiLabel,
    amountPaise: 25000,
    dueDate: today,
  });
  const p = acc.page;
  await p.goto(`${studio}/fees`, { waitUntil: "networkidle" });
  await p.getByLabel("Find a student").fill("Diya");
  await p.getByRole("button", { name: /Diya Verma/ }).click({ timeout: 20000 });
  await p.getByLabel(`Pay ${uiLabel}`).waitFor({ timeout: 20000 });
  for (const box of await p.getByRole("checkbox", { name: /^Pay / }).all())
    if (await box.isChecked()) await box.uncheck();
  await p.getByLabel(`Pay ${uiLabel}`).check();
  await p.getByRole("button", { name: /^Issue receipt for/ }).click();
  const status = p.getByRole("status").filter({ hasText: "issued for" });
  await status
    .waitFor({ timeout: 20000 })
    .catch(() => problems.push("No receipt confirmation on screen"));
  check(
    find(await ledger(), uiLabel)?.balancePaise === 0,
    "On-screen payment did not settle the fee",
  );
  await p.screenshot({ path: `${out}/collect.png`, fullPage: true });
  const latest = ((await acc.api(`fees/students/${diya.id}/receipts`)).body ?? []).find((r) =>
    r.lines.some((x) => x.label === uiLabel),
  );
  const print = await acc.ctx.newPage();
  await print.goto(`${studio}/print/fee-receipt?id=${latest?.id}`, { waitUntil: "networkidle" });
  await print
    .getByText("Total received")
    .waitFor({ timeout: 20000 })
    .catch(() => problems.push("Receipt print page did not render"));
  await print.screenshot({ path: `${out}/receipt.png`, fullPage: true });
  for (const tab of ["Dues", "Day book", "Concessions & refunds", "Fee setup"]) {
    await p.getByRole("button", { name: tab, exact: true }).click();
    await p.waitForTimeout(1500);
    if (await p.getByText(/Something went wrong|You do not have permission/).count())
      problems.push(`Tab "${tab}" shows an error`);
    const w = await p.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    check(w <= 1, `Tab "${tab}" scrolls sideways by ${w}px`);
    await p.screenshot({
      path: `${out}/${tab.replace(/\W+/g, "-").toLowerCase()}.png`,
      fullPage: true,
    });
  }

  // Permissions.
  for (const email of [
    "teacher@greenfield.test",
    "reception@greenfield.test",
    "exams@greenfield.test",
  ]) {
    const u = await signIn(await browser.newContext(), email);
    const r = await u.api("fees/overview");
    check(r.status === 403, `${email} could open fees (${r.status})`);
  }
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  await cleanup().catch((e) => problems.push(`Clean-up failed: ${e.message}`));
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
