// End-to-end check of the health room (M17): who may open health records, the visit log, parent
// notices, medicines only with a parent's consent (asked on the portal and signed on paper), the
// daily limit, immunisations, health checks, the parent view, screens on a phone and permissions.
// Works on its own "qa…" students and removes them.
// Usage: SEED_PASSWORD=... node health-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "health-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node health-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const NUM = Date.now().toString().slice(-6);
const RUN = `qa${NUM}`;
const PHONE = `+91 97${NUM}11`;
const PIN = "6183";
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
const plus = (n) =>
  new Date(Date.parse(`${today}T00:00:00Z`) + n * 864e5).toISOString().slice(0, 10);

async function signIn(email, options = { ...devices["Galaxy S8"] }) {
  const ctx = await browser.newContext(options);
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
    return { status: r.status(), body };
  };
  const post = (path, data) => api(path, { method: "POST", data: data ?? {} });
  const put = (path, data) => api(path, { method: "PUT", data });
  const del = (path) => api(path, { method: "DELETE" });
  return { ctx, page: p, api, post, put, del };
}

const nurse = await signIn("nurse@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const teacher = await signIn("teacher@greenfield.test");
const office = await signIn("reception@greenfield.test");

async function cleanup() {
  for (const s of (await admin.api("sis/students?status=ALL&q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(s.name))
      check((await admin.del(`sis/students/${s.id}`)).status < 300, `Clean-up of ${s.name}`);
  }
  for (const c of (await admin.api("comms/contacts?q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(c.name)) await admin.del(`comms/contacts/${c.id}`);
  }
}

const fits = async (page, name) => {
  await page.waitForTimeout(800);
  if (await page.getByText(/Something went wrong|You do not have permission/).count())
    problems.push(`${name} shows an error`);
  const w = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check(w <= 1, `${name} scrolls sideways by ${w}px`);
  await page.screenshot({ path: `${out}/${name}.png`, fullPage: true });
};
const seen = (locator, message) =>
  locator
    .first()
    .waitFor({ timeout: 30000 })
    .catch(() => problems.push(message));

try {
  await cleanup();
  for (const [who, name] of [
    [teacher, "A teacher"],
    [office, "The front office"],
  ]) {
    check((await who.api("health/visits")).status === 403, `${name} could read the visit log`);
    check(
      (await who.api("health/students?q=qa")).status === 403,
      `${name} could search health records`,
    );
    check((await who.api("health/medicines")).status === 403, `${name} could read medicines`);
  }

  const sections =
    (await admin.api(`sis/sections?year=${(await admin.api("sis/settings")).body.currentYear}`))
      .body ?? [];
  const section = sections.find((s) => s.label === "Class 2 A");
  const student = async (name, guardians = []) =>
    (
      await admin.post("sis/students", {
        name: `${RUN} ${name}`,
        gender: "FEMALE",
        sectionId: section?.id,
        guardians,
      })
    ).body;
  const a = await student("Asha", [{ name: `${RUN} Mother`, phone: PHONE, relation: "MOTHER" }]);
  const b = await student("Bina", [
    { name: `${RUN} Father`, phone: `+91 98${NUM}22`, relation: "FATHER" },
  ]);
  const [aid, bid] = [a.student.id, b.student.id];

  // The record.
  const saved = await nurse.put(`health/students/${aid}`, {
    allergies: `${RUN} peanuts`,
    conditions: "Asthma",
    emergencyPlan: "Call home",
  });
  check(
    saved.body?.profile?.allergies === `${RUN} peanuts`,
    `Record: ${saved.status} ${JSON.stringify(saved.body)?.slice(0, 200)}`,
  );
  check(
    (await teacher.api(`health/students/${aid}`)).status === 403,
    "A teacher opened a health record",
  );
  const found = (await nurse.api(`health/students?q=${RUN}`)).body ?? [];
  check(
    found.find((p) => p.id === aid)?.flagged === true &&
      found.find((p) => p.id === bid)?.flagged === false,
    "Health alerts are wrong in search",
  );

  // Visits.
  check(
    (await nurse.post("health/visits", { studentId: aid })).status === 400,
    "A visit without a complaint",
  );
  check(
    (await nurse.post("health/visits", { studentId: aid, complaint: "Fever", temperature: 98.6 }))
      .status === 400,
    "A Fahrenheit temperature was accepted",
  );
  const visit = await nurse.post("health/visits", {
    studentId: aid,
    complaint: `${RUN} stomach ache`,
    temperature: 37.2,
  });
  check(visit.status === 201, `Arrival: ${visit.status} ${JSON.stringify(visit.body)}`);
  check(
    (await nurse.post("health/visits", { studentId: aid, complaint: "Again" })).status === 409,
    "Two open visits for one child",
  );
  check(
    (await nurse.post(`health/visits/${visit.body.id}/leave`, { outcome: "GONE" })).status === 400,
    "A made-up outcome",
  );
  const unsent = await nurse.post(`health/visits/${visit.body.id}/notify`);
  check(
    unsent.body?.sent === false && unsent.body.reason && !unsent.body.visit.parentToldAt,
    `Notice without message consent: ${JSON.stringify(unsent.body)}`,
  );
  const contact = ((await admin.api(`comms/contacts?q=${RUN}`)).body ?? []).find(
    (c) => c.name === `${RUN} Mother`,
  );
  check(contact, "Guardian not synced to message contacts");
  await admin.api(`comms/contacts/${contact?.id}`, {
    method: "PATCH",
    data: {
      ...contact,
      email: `${RUN}.mother@example.com`,
      emailOptIn: true,
      consentNote: "QA check",
    },
  });
  const told = await nurse.post(`health/visits/${visit.body.id}/notify`);
  check(
    told.status === 200 && told.body.sent === true && told.body.visit.parentToldAt,
    `Notice: ${told.status} ${JSON.stringify(told.body)}`,
  );
  check(
    (await nurse.post(`health/visits/${visit.body.id}/notify`)).status === 409,
    "A second notice",
  );
  const sent = (await admin.api("comms/broadcasts")).body ?? [];
  check(!JSON.stringify(sent).includes(`${RUN} stomach ache`), "The notice reveals the complaint");

  // Medicines.
  check(
    (
      await nurse.post(`health/students/${aid}/medicines`, {
        medicine: "X",
        dose: "1",
        instructions: "x",
        startsOn: plus(-10),
        endsOn: plus(-5),
      })
    ).status === 400,
    "Consent asked for past dates",
  );
  const asked = await nurse.post(`health/students/${aid}/medicines`, {
    medicine: `${RUN} Syrup`,
    dose: "5 ml",
    instructions: "After lunch",
    startsOn: today,
    endsOn: plus(5),
    maxPerDay: 1,
  });
  const med = asked.body?.medications?.find((m) => m.medicine === `${RUN} Syrup`);
  check(
    med?.status === "WAITING" && /not yet agreed/.test(med.blocked ?? ""),
    `Medicine: ${JSON.stringify(med)}`,
  );
  check(
    (await nurse.post(`health/medicines/${med.id}/doses`, {})).status === 409,
    "A dose without consent",
  );
  check(
    (
      await nurse.post(`health/medicines/${med.id}/written-consent`, {
        guardianId: b.guardians[0].guardianId,
        note: "file",
      })
    ).status === 400,
    "Another child's guardian consented",
  );

  const invite = await admin.post(`portal/guardians/${a.guardians[0].guardianId}/invite`);
  const parent = await browser.newContext({ ...devices["Galaxy S8"] });
  const setup = await parent.request.post(`${site}/api/portal/setup`, {
    headers: { "X-Portal": "1" },
    data: { code: invite.body?.link?.split("code=")[1], phone: PHONE, pin: PIN },
  });
  check(
    setup.ok(),
    `Parent setup: ${setup.status()} (set-up is limited to a few times in a quarter of an hour)`,
  );
  const pp = await parent.newPage();
  await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
  const sec = pp.locator('section[aria-labelledby="hlth"]');
  await seen(sec.getByText(`${RUN} stomach ache`), "The parent does not see the visit");
  await seen(sec.getByText("Needs your answer"), "The parent is not asked for consent");
  await fits(pp, "portal-ask");
  await sec.getByRole("button", { name: "I agree" }).click();
  await seen(sec.getByText("You agreed"), "Consent was not recorded");
  const given = await nurse.post(`health/medicines/${med.id}/doses`, { note: "with water" });
  check(given.status === 201, `Dose: ${given.status} ${JSON.stringify(given.body)?.slice(0, 200)}`);
  const after = given.body?.medications?.find((m) => m.id === med.id);
  check(
    after?.givenToday === 1 && /limit/.test(after.blocked ?? ""),
    `After a dose: ${JSON.stringify(after)}`,
  );
  check(
    (await nurse.post(`health/medicines/${med.id}/doses`, {})).status === 409,
    "A dose over the daily limit",
  );
  await pp.reload({ waitUntil: "networkidle" });
  await seen(sec.getByText(/^Given:/), "The parent does not see the dose");
  await sec.getByRole("button", { name: "Withdraw my agreement" }).click();
  await seen(sec.getByText("Stopped"), "Withdrawal was not recorded");

  const family = (data, id) =>
    parent.request.post(`${site}/api/portal/medicines/${id}/answer`, {
      headers: { "X-Portal": "1" },
      data,
    });
  const other = (
    await nurse.post(`health/students/${bid}/medicines`, {
      medicine: `${RUN} Drops`,
      dose: "2",
      instructions: "Morning",
      startsOn: today,
      endsOn: today,
      maxPerDay: 2,
    })
  ).body.medications[0];
  check(
    (await family({ decision: "CONSENTED" }, other.id)).status() === 404,
    "A parent consented for another child",
  );
  const view = await (await parent.request.get(`${site}/api/portal/health`)).json();
  check(
    !JSON.stringify(view).includes(`${RUN} Drops`) && !JSON.stringify(view).includes(`${RUN} Bina`),
    "A parent sees another child's health",
  );
  const paper = await nurse.post(`health/medicines/${other.id}/written-consent`, {
    guardianId: b.guardians[0].guardianId,
    note: "Health file, shelf 2",
  });
  check(
    paper.body?.medications?.[0]?.status === "CONSENTED" &&
      paper.body.medications[0].consentHow === "WRITTEN",
    "Written consent failed",
  );

  // Immunisations and checks.
  check(
    (await nurse.post(`health/students/${aid}/immunisations`, { vaccine: "MMR", givenOn: plus(3) }))
      .status === 400,
    "An immunisation in the future",
  );
  const jab = await nurse.post(`health/students/${aid}/immunisations`, {
    vaccine: `${RUN} MMR`,
    givenOn: plus(-100),
  });
  check(jab.body?.immunisations?.length === 1, "Immunisation not saved");
  check(
    (await nurse.post(`health/students/${aid}/checks`, {})).status === 400,
    "An empty health check",
  );
  check(
    (await nurse.post(`health/students/${aid}/checks`, { heightCm: 12 })).status === 400,
    "An impossible height",
  );
  await nurse.post(`health/students/${aid}/checks`, { heightCm: 120, weightKg: 20 });
  const checked = await nurse.post(`health/students/${aid}/checks`, {
    heightCm: 120,
    weightKg: 22,
  });
  check(
    checked.body?.checks?.length === 1 && checked.body.checks[0].bmi === 15.3,
    `Check: ${JSON.stringify(checked.body?.checks)}`,
  );

  // Screens.
  const n = nurse.page;
  await n.goto(`${studio}/health`, { waitUntil: "networkidle" });
  await seen(
    n.getByRole("button", { name: `End visit of ${RUN} Asha` }),
    "The open visit is not shown",
  );
  await fits(n, "room");
  await n.getByRole("button", { name: `End visit of ${RUN} Asha` }).click();
  await seen(n.getByText("Back to class"), "The visit did not end");
  await n.getByLabel("Who has come in? (name or admission number)").fill(`${RUN} Bina`);
  await n
    .getByRole("button", { name: new RegExp(`${RUN} Bina`) })
    .first()
    .click({ timeout: 30000 });
  await n.getByLabel("What is the complaint?").fill("Grazed knee");
  await n.getByRole("button", { name: "Record arrival" }).click();
  await seen(
    n.getByRole("button", { name: `End visit of ${RUN} Bina` }),
    "The arrival did not show",
  );
  await n.getByRole("button", { name: "Medicines" }).click();
  await n
    .getByRole("button", { name: `Record a dose of ${RUN} Drops for ${RUN} Bina` })
    .click({ timeout: 30000 });
  await seen(n.getByText(/given today 1/), "The dose from the screen was not recorded");
  await fits(n, "medicines");
  await n.getByRole("button", { name: "Student records" }).click();
  await n.getByLabel("Child's name or admission number").fill(`${RUN} Asha`);
  await n
    .getByRole("button", { name: new RegExp(`${RUN} Asha`) })
    .first()
    .click({ timeout: 30000 });
  await seen(n.getByText(`Allergies: ${RUN} peanuts`), "The allergy warning is missing");
  await fits(n, "record");
  await teacher.page.goto(`${studio}/health`, { waitUntil: "networkidle" });
  check(/dashboard/.test(teacher.page.url()), "A teacher reached the health screen");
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
