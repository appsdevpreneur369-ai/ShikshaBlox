// End-to-end check of platform billing: who may open it, a school's billing details, plan terms
// (start and end date) moving the school's plan, and (on a throwaway database only) GST tax
// invoices, payments, cancellation, the school's own view and the printable invoice.
//
// Works on the fictional demo school "sunrise" and puts its plan back afterwards.
// Invoices can never be deleted and their numbers run without gaps, so they are issued only when
// BILLING_LOCAL=1 (the local stack); on staging that part, and creating a school, are skipped.
//
// The platform administrator signs in with an authenticator code: set SB_TOTP_SECRET, or on a
// fresh database the check enrols one and keeps it in <outDir>/totp-secret.txt.
// Usage: SEED_PASSWORD=... [BILLING_LOCAL=1] node billing-check.mjs <site url> <studio url> [outDir]
import crypto from "node:crypto";
import fs from "node:fs";
import { start } from "./lib/check.mjs";

const t = await start("billing");
const { check, RUN, today, addDays, out, studio } = t;
const LOCAL = process.env.BILLING_LOCAL === "1";
const SCHOOL = "sunrise";
const DESKTOP = { viewport: { width: 1280, height: 900 } };

// ------------------------------------------------------------------ platform admin sign-in

function base32(s) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  let bits = "";
  for (const c of s.replace(/[\s=]/g, "").toUpperCase())
    bits += alphabet.indexOf(c).toString(2).padStart(5, "0");
  const bytes = [];
  for (let i = 0; i + 8 <= bits.length; i += 8) bytes.push(parseInt(bits.slice(i, i + 8), 2));
  return Buffer.from(bytes);
}

function totp(secret) {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const h = crypto.createHmac("sha1", base32(secret)).update(counter).digest();
  const o = h[h.length - 1] & 0xf;
  const n = (h.readUInt32BE(o) & 0x7fffffff) % 1_000_000;
  return String(n).padStart(6, "0");
}

async function platformAdmin() {
  const secretFile = `${out}/totp-secret.txt`;
  let secret =
    process.env.SB_TOTP_SECRET ??
    (fs.existsSync(secretFile) ? fs.readFileSync(secretFile, "utf8").trim() : null);
  const ctx = await t.browser.newContext(DESKTOP);
  const page = await ctx.newPage();
  await page.goto(`${studio}/login`);
  await page
    .getByLabel("Email")
    .fill(process.env.SB_SUPERADMIN_EMAIL ?? "superadmin@shikshablox.test");
  await page.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
  await page.getByRole("button", { name: "Sign in" }).click();
  await page.waitForURL(/\/login\/mfa(-setup)?$/, { timeout: 60000 });
  if (page.url().endsWith("mfa-setup")) {
    secret = (await page.locator("code").first().innerText()).replace(/\s/g, "");
    fs.writeFileSync(secretFile, secret);
  }
  if (!secret) throw new Error("Set SB_TOTP_SECRET for the platform administrator");
  await page.getByLabel("Authenticator code").fill(totp(secret));
  await page.getByRole("button", { name: /Turn on and sign in|Verify/ }).click();
  await page.waitForURL(/dashboard/, { timeout: 60000 });
  const api = async (path, o = {}) => {
    const r = await ctx.request.fetch(`${studio}/api/backend/${path}`, {
      headers: { "X-Studio": "1" },
      ...o,
    });
    const text = r.status() === 204 ? "" : await r.text();
    let body = null;
    try {
      body = text ? JSON.parse(text) : null;
    } catch {
      body = text;
    }
    return { status: r.status(), body };
  };
  return {
    ctx,
    page,
    api,
    post: (p, d) => api(p, { method: "POST", data: d ?? {} }),
    put: (p, d) => api(p, { method: "PUT", data: d ?? {} }),
  };
}

const boss = await platformAdmin();
const greenfield = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");

const schools = async () => (await boss.api("platform/billing/schools")).body ?? [];
const sunrise = (await schools()).find((s) => s.slug === SCHOOL);
if (!sunrise) throw new Error(`No demo school ${SCHOOL}`);
const ORG = sunrise.organizationId;
const originalPlan = sunrise.plan ?? "WEB_FREE";
const detail = async () => (await boss.api(`platform/billing/schools/${ORG}`)).body;
const gstin = (body) => {
  // A made-up GSTIN with a correct check character (Luhn mod 36).
  const chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  let sum = 0;
  for (let i = 0; i < 14; i++) {
    const p = chars.indexOf(body[i]) * (i % 2 === 0 ? 1 : 2);
    sum += Math.floor(p / 36) + (p % 36);
  }
  return body + chars[(36 - (sum % 36)) % 36];
};

const account = (state = "27") => ({
  legalName: "Sunrise Education Trust",
  address: "12 Demo Road, Kothrud, Pune",
  stateCode: state,
  pincode: "411038",
  gstin: null,
  contactName: "Office manager",
  contactEmail: "office@sunrise.test",
  contactPhone: "+91 90000 00000",
  notes: RUN,
});

const term = (o = {}) => ({
  planCode: "WEB_PRO",
  billingCycle: "YEARLY",
  startsOn: today,
  endsOn: addDays(today, 364),
  listPricePaise: 799900,
  pricePaise: 599900,
  onboardingFeePaise: 0,
  discountNote: "Founding school offer, year 1",
  notes: RUN,
  ...o,
});

async function cleanup() {
  const d = await detail();
  for (const inv of d?.invoices ?? []) {
    if (inv.status !== "ISSUED" || !inv.notes?.startsWith("qa")) continue;
    for (const p of inv.payments)
      if (p.status === "RECEIVED")
        await boss.post(`platform/billing/payments/${p.id}/void`, { reason: "check clean-up" });
    await boss.post(`platform/billing/invoices/${inv.id}/cancel`, { reason: "check clean-up" });
  }
  for (const s of d?.subscriptions ?? [])
    if (s.status === "ACTIVE")
      await boss.post(`platform/billing/subscriptions/${s.id}/cancel`, {
        reason: "check clean-up",
      });
  await boss.put(`platform/organizations/${ORG}/plan`, { planCode: originalPlan });
}

await t.run(cleanup, async () => {
  // Only the platform opens it; a school administrator reads only their own school's billing.
  check(
    (await greenfield.api("platform/billing/schools")).status === 403,
    "A school admin listed all schools",
  );
  check(
    (await greenfield.put("platform/billing/seller", {})).status === 403,
    "A school admin changed our details",
  );
  check((await teacher.api("billing")).status === 403, "A teacher opened the school's billing");
  check(
    (await greenfield.api("billing")).status === 200,
    "A school admin could not see their billing",
  );
  check((await boss.api("platform/billing/states")).body?.["27"] === "Maharashtra", "State list");

  // Billing details are checked.
  let r = await boss.put(`platform/billing/schools/${ORG}/account`, {
    ...account(),
    gstin: "27ABCDE1234F1ZZ",
  });
  check(r.status === 400, `A wrong GSTIN was accepted: ${r.status}`);
  r = await boss.put(`platform/billing/schools/${ORG}/account`, {
    ...account(),
    gstin: gstin("29ABCDE1234F1Z"),
  });
  check(
    r.status === 400 && /another state/.test(r.body?.detail),
    `GSTIN of another state: ${r.status}`,
  );
  r = await boss.put(`platform/billing/schools/${ORG}/account`, account());
  check(
    r.status === 200 && r.body?.stateName === "Maharashtra",
    `Save account: ${r.status} ${JSON.stringify(r.body)}`,
  );

  // A term moves the school to its plan the day it starts.
  r = await boss.post(
    `platform/billing/schools/${ORG}/subscriptions`,
    term({ endsOn: addDays(today, -1) }),
  );
  check(r.status === 400, `End before start accepted: ${r.status}`);
  r = await boss.post(`platform/billing/schools/${ORG}/subscriptions`, term({ planCode: "NOPE" }));
  check(r.status === 400, `Unknown plan accepted: ${r.status}`);
  r = await boss.post(`platform/billing/schools/${ORG}/subscriptions`, term());
  check(
    r.status === 201 && r.body?.state === "ACTIVE" && r.body.daysLeft === 364,
    `Add term: ${r.status} ${JSON.stringify(r.body)}`,
  );
  const sub = r.body;
  let row = (await schools()).find((s) => s.organizationId === ORG);
  check(
    row?.plan === "WEB_PRO" && row.current?.id === sub.id,
    `School not moved to Web Pro: ${JSON.stringify(row)}`,
  );
  r = await boss.post(
    `platform/billing/schools/${ORG}/subscriptions`,
    term({ startsOn: addDays(today, 100), endsOn: addDays(today, 400) }),
  );
  check(r.status === 409, `Overlapping term accepted: ${r.status}`);
  r = await boss.post(`platform/billing/subscriptions/${sub.id}/change`, {
    endsOn: addDays(today, 20),
    notes: RUN,
  });
  check(
    r.status === 200 && r.body?.state === "ENDING_SOON",
    `Change end date: ${JSON.stringify(r.body)}`,
  );
  r = await boss.post(`platform/billing/subscriptions/${sub.id}/change`, {
    endsOn: addDays(today, 364),
    notes: RUN,
  });
  // A renewal on another plan starts after it.
  r = await boss.post(
    `platform/billing/schools/${ORG}/subscriptions`,
    term({
      planCode: "LITE",
      startsOn: addDays(today, 365),
      endsOn: addDays(today, 729),
      pricePaise: 1999900,
    }),
  );
  check(r.status === 201 && r.body?.state === "UPCOMING", `Renewal: ${r.status}`);
  row = (await schools()).find((s) => s.organizationId === ORG);
  check(
    row?.plan === "WEB_PRO" && row.next?.planCode === "LITE",
    `Next term shown: ${JSON.stringify(row?.next)}`,
  );
  r = await boss.post(`platform/billing/subscriptions/${r.body.id}/cancel`, { reason: "" });
  check(r.status === 400, "Cancelled without a reason");

  // The school sees its own term on Plan & usage.
  const sunriseAdmin = await t.signIn(`admin@${SCHOOL}.test`, DESKTOP);
  const mine = (await sunriseAdmin.api("billing")).body;
  check(
    mine?.subscriptions?.some((s) => s.id === sub.id),
    "The school does not see its term",
  );
  await t.open(sunriseAdmin, "/plan", "plan-desktop", "Subscription");

  // Screens.
  await t.open(boss, "/billing", "billing-desktop", "Schools & billing");
  const phone = await platformAdminPhone();
  await t.open(phone, "/billing", "billing-phone", "Schools & billing");
  await boss.page
    .getByRole("tab", { name: "Our invoice details" })
    .or(boss.page.getByRole("button", { name: "Our invoice details" }))
    .first()
    .click();
  await t.fits(boss.page, "billing-seller");
  await boss.page.goto(`${studio}/billing`);
  await boss.page.getByRole("button", { name: "Onboard a school" }).click();
  await t.seen(
    boss.page.getByRole("heading", { name: "Onboard a school" }),
    "Onboard form did not open",
  );
  await t.fits(boss.page, "billing-onboard");

  if (!LOCAL) {
    console.log(
      "Invoices, payments and new schools skipped (set BILLING_LOCAL=1 on a throwaway database).",
    );
    return;
  }

  // ---------------------------------------------------------------- invoices (throwaway database)
  const before = (await boss.api("platform/billing/seller")).body;
  r = await boss.post("platform/billing/invoices", {
    requestId: crypto.randomUUID(),
    organizationId: ORG,
    subscriptionId: sub.id,
    lines: [{ description: "x", taxablePaise: 100 }],
  });
  if (before.missing.length) check(r.status === 409, `Invoice without our details: ${r.status}`);
  r = await boss.put("platform/billing/seller", { invoicePrefix: "TOOLONG" });
  check(r.status === 400, "A long prefix was accepted");
  r = await boss.put("platform/billing/seller", {
    legalName: "Demo Software Services LLP",
    gstin: gstin("29ABCDE1234F1Z"),
    pan: "ABCDE1234F",
    stateCode: "29",
    address: "1 Demo Street, Bengaluru 560001",
    email: "billing@shikshablox.test",
    sacCode: "998314",
    gstRateBp: 1800,
    invoicePrefix: "QA",
    paymentTerms: "Due within 15 days.",
    bankDetails: "Demo Bank, A/c 000000000000, IFSC DEMO0000001",
  });
  check(r.status === 200 && r.body?.missing?.length === 0, `Seller: ${JSON.stringify(r.body)}`);

  const draft = (await boss.api(`platform/billing/subscriptions/${sub.id}/draft-invoice`)).body;
  check(
    draft?.lines?.length === 1 &&
      draft.lines[0].taxablePaise === 599900 &&
      draft.lines[0].periodFrom === today,
    `Draft: ${JSON.stringify(draft)}`,
  );
  const requestId = crypto.randomUUID();
  const body = {
    requestId,
    organizationId: ORG,
    subscriptionId: sub.id,
    notes: RUN,
    lines: draft.lines,
  };
  r = await boss.post("platform/billing/invoices", body);
  const inv = r.body;
  check(
    r.status === 201 &&
      /^QA\/\d\d-\d\d\/\d{4}$/.test(inv?.invoiceNo) &&
      !inv.intraState &&
      inv.igstPaise === 107982 &&
      inv.cgstPaise === 0 &&
      inv.totalPaise === 707882 &&
      inv.totalInWords === "Rupees Seven Thousand Seventy-Eight and Eighty-Two Paise Only",
    `Invoice: ${r.status} ${JSON.stringify(inv)}`,
  );
  r = await boss.post("platform/billing/invoices", body);
  check(r.body?.id === inv.id, "The same click issued two invoices");
  r = await boss.post("platform/billing/invoices", { ...body, requestId: crypto.randomUUID() });
  check(r.status === 409, `Same period invoiced twice: ${r.status}`);
  r = await boss.post("platform/billing/invoices", {
    ...body,
    requestId: crypto.randomUUID(),
    issuedOn: addDays(today, 1),
  });
  check(r.status === 400, "Invoice dated in the future");
  r = await boss.post(`platform/billing/subscriptions/${sub.id}/cancel`, { reason: "try" });
  check(r.status === 409, `Invoiced term cancelled: ${r.status}`);
  r = await boss.post(`platform/billing/subscriptions/${sub.id}/change`, {
    endsOn: addDays(today, 10),
  });
  check(r.status === 409, `Term cut into the invoiced period: ${r.status}`);

  // The school sees and downloads its own invoice; another school cannot.
  check(
    (await sunriseAdmin.api(`billing/invoices/${inv.id}`)).status === 200,
    "School cannot open its invoice",
  );
  check(
    (await greenfield.api(`billing/invoices/${inv.id}`)).status === 404,
    "Another school opened the invoice",
  );
  await sunriseAdmin.page.goto(`${studio}/print/tax-invoice?id=${inv.id}`);
  await t.seen(sunriseAdmin.page.getByText("TAX INVOICE"), "School print page");
  await t.seen(sunriseAdmin.page.getByText(inv.invoiceNo), "Invoice number on print");
  await t.fits(sunriseAdmin.page, "invoice-print-school");
  await phone.page.goto(`${studio}/print/tax-invoice?id=${inv.id}&scope=platform`);
  await t.seen(phone.page.getByText("IGST @ 18%"), "IGST line on print");
  await t.fits(phone.page, "invoice-print-phone");

  // Payments: part, TDS, too much, void.
  const pay = (o) =>
    boss.post(`platform/billing/invoices/${inv.id}/payments`, {
      requestId: crypto.randomUUID(),
      receivedOn: today,
      method: "BANK_TRANSFER",
      reference: "UTR123",
      ...o,
    });
  r = await pay({ amountPaise: 600000, tdsPaise: 11998 });
  check(
    r.status === 200 && r.body?.balancePaise === 95884,
    `Part payment: ${JSON.stringify(r.body?.balancePaise)}`,
  );
  r = await pay({ amountPaise: 95885 });
  check(r.status === 400, `Overpaid: ${r.status}`);
  r = await boss.post(`platform/billing/invoices/${inv.id}/cancel`, { reason: "try" });
  check(r.status === 409, `Paid invoice cancelled: ${r.status}`);
  r = await pay({ amountPaise: 95884 });
  check(r.body?.balancePaise === 0, "Fully paid");
  check(
    (await schools()).find((s) => s.organizationId === ORG)?.outstandingPaise === 0,
    "Dues after payment",
  );
  for (const p of r.body.payments) {
    const v = await boss.post(`platform/billing/payments/${p.id}/void`, { reason: "check" });
    check(v.status === 200, `Void payment: ${v.status}`);
  }
  r = await boss.post(`platform/billing/invoices/${inv.id}/cancel`, { reason: "check" });
  check(r.status === 200 && r.body?.status === "CANCELLED", "Cancel invoice");
  r = await boss.post(`platform/billing/invoices/${inv.id}/cancel`, { reason: "again" });
  check(r.status === 409, "Cancelled twice");
  const again = (await boss.api(`platform/billing/subscriptions/${sub.id}/draft-invoice`)).body;
  check(again?.lines?.[0]?.periodFrom === today, "A cancelled invoice frees its period");

  // Same state: CGST + SGST.
  await boss.put(`platform/billing/schools/${ORG}/account`, account("29"));
  r = await boss.post("platform/billing/invoices", {
    requestId: crypto.randomUUID(),
    organizationId: ORG,
    notes: RUN,
    lines: [{ description: "Extra training session", taxablePaise: 100000 }],
  });
  check(
    r.body?.intraState &&
      r.body.cgstPaise === 9000 &&
      r.body.sgstPaise === 9000 &&
      r.body.igstPaise === 0,
    `Same-state invoice: ${JSON.stringify(r.body)}`,
  );
  check(r.body?.lines?.[0]?.sacCode === "998314", "SAC from our details");
  await boss.page.goto(`${studio}/print/tax-invoice?id=${r.body.id}&scope=platform`);
  await t.seen(boss.page.getByText("CGST @ 9%"), "CGST line on print");
  await t.fits(boss.page, "invoice-print-desktop");
  await boss.post(`platform/billing/invoices/${r.body.id}/cancel`, { reason: "check" });

  // School view with invoices.
  await boss.page.goto(`${studio}/billing`);
  await boss.page
    .getByRole("listitem")
    .filter({ hasText: "Sunrise High School" })
    .getByRole("button", { name: "Open" })
    .click();
  await t.seen(boss.page.getByRole("heading", { name: "Tax invoices" }), "School view");
  await t.fits(boss.page, "billing-school");

  // A brand-new school onboarded in one step through the form.
  await boss.page.goto(`${studio}/billing`);
  await boss.page.getByRole("button", { name: "Onboard a school" }).click();
  const f = boss.page.getByRole("form", { name: "Onboard a school" });
  await f.getByLabel("New school").check();
  await f.getByLabel("School name").fill(`QA School ${RUN}`);
  await f.getByLabel("Web address").fill(RUN);
  await f.getByLabel("Contact person").fill("Principal");
  await f.getByLabel("Billing address").fill("5 Test Lane, Mumbai");
  await f.getByLabel("State").selectOption("27");
  await f.getByRole("button", { name: /Use founding price/ }).click();
  await f.getByRole("button", { name: "Onboard school" }).click();
  await t.seen(
    boss.page.getByRole("heading", { name: `QA School ${RUN}` }),
    "Onboarded school did not open",
  );
  const created = (await schools()).find((s) => s.slug === RUN);
  check(
    created?.plan === "WEB_PRO" && created.current?.pricePaise === 599900 && created.hasAccount,
    `Onboarded: ${JSON.stringify(created)}`,
  );
  if (created) {
    // Leave it on Web Free with its term cancelled (schools cannot be deleted from here).
    await boss.post(`platform/billing/subscriptions/${created.current.id}/cancel`, {
      reason: "check",
    });
    await boss.put(`platform/organizations/${created.organizationId}/plan`, {
      planCode: "WEB_FREE",
    });
  }
  await boss.put("platform/billing/seller", { ...before, gstRateBp: before.gstRateBp });
});

async function platformAdminPhone() {
  // The same signed-in platform administrator, on a phone-sized screen.
  const page = await boss.ctx.newPage();
  await page.setViewportSize({ width: 360, height: 740 });
  return { ...boss, page };
}
