// End-to-end check of gate, visitor and pickup safety (M15): visitor passes and codes, the watch
// list, staff expecting visitors, who may collect a child, custody restrictions, early collection
// asked by a parent with a pass code, one release a day, the incident log, an emergency headcount,
// screens on a phone and permissions. Works on its own "qa…" records; incident entries stay by
// design and are closed.
// Usage: SEED_PASSWORD=... node gate-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "gate-shots"] = process.argv.slice(2).map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node gate-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const NUM = Date.now().toString().slice(-6);
const RUN = `qa${NUM}`;
const PHONE = `+91 92${NUM}11`;
const BLOCKED = `+91 93${NUM}22`;
const PIN = "7392";
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());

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
  const del = (path) => api(path, { method: "DELETE" });
  return { ctx, page: p, api, post, del };
}

const guard = await signIn("security@greenfield.test");
const office = await signIn("reception@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const teacher = await signIn("teacher@greenfield.test");
const accounts = await signIn("accounts@greenfield.test");

async function cleanup() {
  const running = (await office.api("gate/muster")).body?.muster;
  if (running?.kind === "DRILL")
    await office.post(`gate/muster/${running.id}/end`, { note: `${RUN} clean-up` });
  const gate = (await guard.api("gate/visitors")).body;
  for (const v of (gate?.inside ?? []).filter((x) => x.visitorName.startsWith("qa")))
    await guard.post(`gate/visitors/${v.id}/check-out`);
  for (const v of (gate?.expected ?? []).filter((x) => x.visitorName.startsWith("qa")))
    await guard.post(`gate/visitors/${v.id}/close`, { denied: false });
  for (const w of (await office.api("gate/watch-list")).body ?? []) {
    if (w.name.startsWith("qa")) await office.del(`gate/watch-list/${w.id}`);
  }
  for (const i of (await office.api("gate/incidents?status=OPEN")).body ?? []) {
    if (/qa\d{6}/.test(i.description))
      await office.post(`gate/incidents/${i.id}/notes`, {
        note: "Automated check record",
        close: true,
      });
  }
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
  check((await accounts.api("gate/visitors")).status === 403, "Accounts could use the gate");
  check((await teacher.api("gate/visitors")).status === 403, "A teacher could use the gate");
  check((await teacher.api("gate/muster")).status === 200, "A teacher cannot see a headcount");
  check((await guard.api("gate/watch-list")).status === 403, "The guard could read the watch list");
  check(
    (await guard.api("gate/incidents")).status === 403,
    "The guard could read the incident log",
  );
  check(
    ((await office.api("gate/watch-list")).body ?? []).length >= 1,
    "Sample watch list is empty",
  );

  // Visitors.
  const visitor = (extra) => ({
    visitorName: `${RUN} Visitor`,
    purpose: "Delivery",
    expectedOn: today,
    people: 1,
    ...extra,
  });
  check(
    (await guard.post("gate/visitors", visitor({ purpose: "" }))).status === 400,
    "A visitor without a purpose",
  );
  check(
    (await guard.post("gate/visitors", visitor({ phone: "abc" }))).status === 400,
    "A bad phone number",
  );
  check(
    (await guard.post("gate/visitors", visitor({ expectedOn: "2020-01-01" }))).status === 400,
    "A pass for the past",
  );
  const made = await guard.post("gate/visitors", visitor({ phone: "+91 90000 81111" }));
  check(
    made.status === 201 && /^[A-Z2-9]{6}$/.test(made.body?.passCode),
    `Pass: ${made.status} ${JSON.stringify(made.body)}`,
  );
  const code = made.body.passCode;
  const found = await guard.api(
    `gate/visitors/code/${code.slice(0, 3).toLowerCase()}-${code.slice(3)}`,
  );
  check(found.body?.id === made.body.id, "A typed code with a dash was not found");
  check((await guard.api("gate/visitors/code/ABC")).status === 400, "A short code");
  const inside = await guard.post(`gate/visitors/${made.body.id}/check-in`, {
    idSeen: "VOTER_ID",
    badgeNo: "V-9",
  });
  check(inside.body?.status === "INSIDE", `Check-in: ${inside.status}`);
  check(
    (await guard.post(`gate/visitors/${made.body.id}/check-in`, {})).status === 409,
    "Checked in twice",
  );
  check(
    (await guard.post(`gate/visitors/${made.body.id}/check-out`)).body?.status === "LEFT",
    "Check-out failed",
  );
  check(
    (await guard.post(`gate/visitors/${made.body.id}/check-out`)).status === 409,
    "Checked out twice",
  );
  check((await guard.api(`gate/visitors/code/${code}`)).status === 404, "A used pass still works");
  const turned = (await guard.post("gate/visitors", visitor({}))).body;
  check(
    (await guard.post(`gate/visitors/${turned.id}/close`, { denied: true })).status === 400,
    "Turned away without a reason",
  );
  check(
    (await guard.post(`gate/visitors/${turned.id}/close`, { denied: true, note: "No appointment" }))
      .body?.status === "DENIED",
    "Turning away failed",
  );

  // Watch list.
  check(
    (
      await office.post("gate/watch-list", {
        name: `${RUN} Blocked`,
        phone: BLOCKED,
        reason: "Automated check",
      })
    ).status === 201,
    "Watch entry failed",
  );
  const hit = (
    await guard.post("gate/visitors", visitor({ visitorName: `${RUN} Other Name`, phone: BLOCKED }))
  ).body;
  const refused = await guard.post(`gate/visitors/${hit.id}/check-in`, {});
  check(
    refused.status === 409 && /watch list/i.test(refused.body?.detail ?? ""),
    `A watched number was let in: ${refused.status}`,
  );
  check(
    (await guard.post(`gate/visitors/${hit.id}/check-in`, { overrideReason: "He says it is fine" }))
      .status === 409,
    "The guard overrode the watch list",
  );
  check(
    (await office.post(`gate/visitors/${hit.id}/check-in`, {})).status === 409,
    "Override without a reason",
  );
  check(
    (
      await office.post(`gate/visitors/${hit.id}/check-in`, {
        overrideReason: `${RUN} verified by principal`,
      })
    ).body?.status === "INSIDE",
    "The office override failed",
  );
  const log = (await office.api("gate/incidents")).body ?? [];
  const hits = log.filter(
    (i) => i.kind === "WATCH_LIST" && i.description.includes(`${RUN} Other Name`),
  );
  check(hits.length === 1, `Watch list attempts logged ${hits.length} times`);

  // A teacher expects someone.
  const teacherName = (await teacher.api("my-staff")).body?.name;
  const expected = await teacher.post("my-visitors", {
    visitorName: `${RUN} Guest`,
    purpose: "Guest lecture",
    expectedOn: today,
  });
  const guest = expected.body?.find((v) => v.visitorName === `${RUN} Guest`);
  check(guest?.host === teacherName, `Host: ${guest?.host}`);
  check(
    ((await guard.api("gate/visitors")).body?.expected ?? []).some((v) => v.id === guest?.id),
    "The guard does not see the teacher's visitor",
  );
  check(
    (await accounts.del(`my-visitors/${guest.id}`)).status === 404,
    "Someone else cancelled the pass",
  );
  check(
    (await teacher.del(`my-visitors/${guest.id}`)).status === 200,
    "The teacher cannot cancel their own pass",
  );

  // Children.
  const sections =
    (await admin.api(`sis/sections?year=${(await admin.api("sis/settings")).body.currentYear}`))
      .body ?? [];
  const section = sections.find((s) => s.label === "Class 2 A");
  const student = async (name, extra = {}) =>
    (
      await admin.post("sis/students", {
        name: `${RUN} ${name}`,
        gender: "MALE",
        sectionId: section?.id,
        ...extra,
      })
    ).body;
  const a = await student("Arun", {
    guardians: [
      { name: `${RUN} Mother`, phone: `+91 94${NUM}33`, relation: "MOTHER", canPickup: true },
      { name: `${RUN} Father`, phone: `+91 95${NUM}44`, relation: "FATHER", canPickup: false },
    ],
  });
  const b = await student("Bhanu", {
    custodyNote: `${RUN} court order on file`,
    guardians: [
      { name: `${RUN} Aunt`, phone: `+91 96${NUM}55`, relation: "GUARDIAN", canPickup: true },
    ],
  });
  const c = await student("Chetan", {
    guardians: [{ name: `${RUN} Parent`, phone: PHONE, relation: "MOTHER" }],
  });
  await student("Dev");
  const [aid, bid, cid] = [a, b, c].map((x) => x.student.id);

  const seenByGuard = (await guard.api(`gate/students/${aid}`)).body;
  const mother = seenByGuard?.authorised?.find((x) => x.name === `${RUN} Mother`);
  check(
    mother &&
      !seenByGuard.authorised.some((x) => x.name === `${RUN} Father`) &&
      seenByGuard.notAllowed.some((x) => x.includes("Father")),
    `Authorised list: ${JSON.stringify(seenByGuard)?.slice(0, 300)}`,
  );
  check(
    (
      await guard.post("gate/releases", {
        studentId: aid,
        otherName: "A stranger",
        reason: "asked nicely",
      })
    ).status === 409,
    "A stranger collected a child",
  );
  check(
    (await guard.post("gate/releases", { studentId: aid, collectorKey: mother.key })).status ===
      400,
    "Released without checking identity",
  );
  check(
    (await guard.post("gate/releases", { studentId: aid, passCode: "ABCDEF" })).status === 400,
    "A made-up code released a child",
  );
  check(
    (await guard.post(`gate/students/${aid}/collectors`, { name: "Someone" })).status === 403,
    "The guard added a collector",
  );
  const added = await office.post(`gate/students/${aid}/collectors`, {
    name: `${RUN} Grandmother`,
    relation: "Grandmother",
  });
  check(
    added.body?.authorised?.some((x) => x.name === `${RUN} Grandmother`),
    "The added adult is missing",
  );

  const custody = (await guard.api(`gate/students/${bid}`)).body;
  check(
    custody?.student?.custody === true && !custody.custodyNote,
    "The custody note is shown to the guard",
  );
  check(
    (await office.api(`gate/students/${bid}`)).body?.custodyNote?.includes("court order"),
    "The office cannot see the custody note",
  );
  const aunt = custody.authorised[0];
  const custodyBody = { studentId: bid, collectorKey: aunt.key, identityChecked: true };
  check(
    (await guard.post("gate/releases", { ...custodyBody, reason: "looks fine" })).status === 409,
    "The guard released a child with a custody restriction",
  );
  check(
    (await office.post("gate/releases", custodyBody)).status === 409,
    "A custody release without a reason",
  );
  const handled = await office.post("gate/releases", {
    ...custodyBody,
    reason: `${RUN} order checked`,
  });
  check(
    handled.body?.method === "OVERRIDE",
    `Custody release: ${handled.status} ${JSON.stringify(handled.body)}`,
  );

  const released = await guard.post("gate/releases", {
    studentId: aid,
    collectorKey: mother.key,
    identityChecked: true,
  });
  check(
    released.status === 201 && released.body.method === "ID_CHECK",
    `Release: ${released.status} ${JSON.stringify(released.body)}`,
  );
  const twice = await guard.post("gate/releases", {
    studentId: aid,
    collectorKey: mother.key,
    identityChecked: true,
  });
  check(
    twice.status === 409 && /already left/i.test(twice.body?.detail ?? ""),
    `Released twice: ${twice.status}`,
  );

  // A parent asks to collect early.
  const invite = await admin.post(`portal/guardians/${c.guardians[0].guardianId}/invite`);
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
  const sec = pp.locator('section[aria-labelledby="pick"]');
  await sec.getByRole("button", { name: "Ask to collect early" }).click({ timeout: 30000 });
  await sec.getByLabel(/Who will collect/).fill(`${RUN} Uncle`);
  await sec.getByLabel("Reason").fill("Dentist appointment");
  await fits(pp, "portal-request");
  await sec.getByRole("button", { name: "Send request" }).click();
  await seen(sec.getByText("Waiting for the school"), "The request did not show on the portal");
  const send = (data) =>
    parent.request.post(`${site}/api/portal/pickups`, { headers: { "X-Portal": "1" }, data });
  check(
    (
      await send({ studentId: cid, neededOn: today, collectorName: "Again", reason: "x" })
    ).status() === 409,
    "A second request for the same day",
  );
  check(
    (await send({ studentId: aid, neededOn: today, collectorName: "Me", reason: "x" })).status() ===
      404,
    "A parent asked for someone else's child",
  );
  const waiting = ((await office.api("gate/releases")).body ?? []).find((r) => r.studentId === cid);
  check(
    waiting?.fromParent && waiting.status === "REQUESTED",
    `Office list: ${JSON.stringify(waiting)}`,
  );
  check(
    (await guard.post(`gate/collections/${waiting.id}/decision`, { approve: true })).status === 403,
    "The guard approved a request",
  );
  check(
    (await office.post(`gate/collections/${waiting.id}/decision`, { approve: false })).status ===
      400,
    "Refused without a reason",
  );
  check(
    (await office.post(`gate/collections/${waiting.id}/decision`, { approve: true })).body
      ?.status === "APPROVED",
    "Approval failed",
  );
  const family = await (await parent.request.get(`${site}/api/portal/pickups`)).json();
  const pass = family?.[0]?.pickup?.requests?.find((r) => r.status === "APPROVED")?.passCode;
  check(
    /^[A-Z2-9]{6}$/.test(pass ?? ""),
    `Parent pass code: ${JSON.stringify(family)?.slice(0, 200)}`,
  );
  check(
    ((await guard.api("gate/releases")).body ?? []).every((r) => !r.passCode),
    "The guard is shown pass codes",
  );
  await pp.reload({ waitUntil: "networkidle" });
  await seen(pp.getByText(pass), "The portal does not show the code");
  await sec.screenshot({ path: `${out}/portal-code.png` }).catch(() => {});
  check(
    (await guard.post("gate/releases", { studentId: bid, passCode: pass })).status >= 400,
    "A code worked for another child",
  );
  const byCode = await guard.post("gate/releases", { studentId: cid, passCode: pass });
  check(
    byCode.body?.method === "PASS_CODE" && byCode.body.status === "RELEASED",
    `Release by code: ${byCode.status} ${JSON.stringify(byCode.body)}`,
  );

  // Incidents.
  const report = await guard.post("gate/incidents", {
    kind: "TRESPASS",
    description: `${RUN} a person climbed the side fence`,
  });
  check(report.status === 201, `Report: ${report.status}`);
  check(
    (
      await teacher.post("gate/incidents", {
        kind: "INJURY",
        description: `${RUN} child fell near the gate`,
      })
    ).status === 201,
    "A teacher cannot report",
  );
  const noted = await office.post(`gate/incidents/${report.body.id}/notes`, {
    note: "Spoke to the neighbour",
    close: true,
  });
  const entry = noted.body?.find((i) => i.id === report.body.id);
  check(
    entry?.status === "CLOSED" && entry.notes.length === 1,
    `Follow-up: ${JSON.stringify(entry)}`,
  );

  // Headcount, started on the guard's phone.
  const g = guard.page;
  await g.goto(`${studio}/gate`, { waitUntil: "networkidle" });
  await g.getByRole("button", { name: "New visitor" }).click({ timeout: 30000 });
  await g.getByLabel("Visitor's name").fill(`${RUN} Walk In`);
  await g.getByLabel("Why are they coming?").fill("Fee enquiry");
  await g.getByRole("button", { name: "Make pass" }).click();
  await seen(
    g.getByRole("heading", { name: new RegExp(`Arriving: ${RUN} Walk In`) }),
    "The walk-in was not offered for letting in",
  );
  await fits(g, "arrival");
  await g.getByRole("button", { name: "Let in", exact: true }).first().click();
  await seen(
    g.getByRole("button", { name: `${RUN} Walk In has left` }),
    "The walk-in is not shown inside",
  );
  await fits(g, "visitors");
  await g.getByRole("button", { name: "Collect a child" }).click();
  await g.getByLabel("Child's name or admission number").fill(`${RUN} Bhanu`);
  await g.getByRole("button", { name: new RegExp(`${RUN} Bhanu`) }).click({ timeout: 30000 });
  await seen(g.getByText(/Custody restriction/), "The custody warning is missing");
  await fits(g, "collect");
  await g.getByRole("button", { name: "Headcount" }).click();
  await g.getByRole("button", { name: "Start a drill" }).click({ timeout: 30000 });
  await seen(g.getByRole("heading", { name: /Drill headcount/ }), "The headcount did not start");
  check(
    (await office.post("gate/muster", { kind: "DRILL" })).status === 409,
    "Two headcounts at once",
  );
  const muster = (await teacher.api("gate/muster")).body?.muster;
  const names = muster?.people?.map((p) => p.name) ?? [];
  check(
    names.includes(`${RUN} Dev`) &&
      !names.includes(`${RUN} Arun`) &&
      !names.includes(`${RUN} Chetan`),
    "The headcount list is wrong about who is on site",
  );
  check(
    names.some((x) => x.startsWith(`${RUN} Walk In`)),
    "A visitor inside is not on the headcount",
  );
  const t = teacher.page;
  await t.goto(`${studio}/gate`, { waitUntil: "networkidle" });
  check(
    (await t.getByRole("button", { name: "Visitors" }).count()) === 0,
    "A teacher sees the visitor screen",
  );
  await t.getByLabel("Class or group to count").selectOption("Class 2 A", { timeout: 30000 });
  await t.getByRole("button", { name: `Safe: ${RUN} Dev` }).click();
  await t.waitForTimeout(1000);
  check(
    (await teacher.api("gate/muster")).body.muster.people.find((p) => p.name === `${RUN} Dev`)
      ?.state === "SAFE",
    "The teacher's mark was not saved",
  );
  await t.getByLabel("Class or group to count").selectOption("Staff");
  await t.getByRole("button", { name: "Mark the rest of Staff safe" }).click();
  await t.waitForTimeout(1500);
  const staffLeft = (await teacher.api("gate/muster")).body.muster.people.filter(
    (p) => p.group === "Staff" && p.state === "UNKNOWN",
  );
  check(staffLeft.length === 0, `Marking a whole group left ${staffLeft.length} uncounted`);
  await fits(t, "headcount");
  check(
    (await t.getByRole("button", { name: "End headcount" }).count()) === 0,
    "A teacher can end the headcount",
  );
  check(
    (await guard.post(`gate/muster/${muster.id}/end`, { note: "x" })).status === 403,
    "The guard ended the headcount",
  );
  check(
    (await office.post(`gate/muster/${muster.id}/end`, {})).status === 409,
    "Ended with people unaccounted and no note",
  );
  const ended = await office.post(`gate/muster/${muster.id}/end`, {
    note: `${RUN} drill complete`,
  });
  check(ended.body?.endedAt && ended.body.safe >= 1, `End: ${ended.status}`);
  check(
    (
      await teacher.post(`gate/muster/${muster.id}/marks`, {
        marks: [{ id: muster.people[0].id, state: "SAFE" }],
      })
    ).status === 409,
    "Marked after the end",
  );

  // Office screens, staff card and the printed pass.
  const o = office.page;
  await o.goto(`${studio}/gate`, { waitUntil: "networkidle" });
  await o.getByRole("button", { name: "Incidents" }).click();
  await seen(
    o.getByText(`${RUN} a person climbed the side fence`),
    "The incident log is missing the entry",
  );
  await fits(o, "incidents");
  await o.getByRole("button", { name: "Watch list" }).click();
  await seen(o.getByText(`${RUN} Blocked`), "The watch list screen is incomplete");
  await fits(o, "watch-list");
  await t.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await t.getByRole("button", { name: "Expect a visitor" }).click({ timeout: 30000 });
  await t.getByLabel("Visitor's name").fill(`${RUN} Friend`);
  await t.getByLabel("Why are they coming?").fill("Meeting");
  await t.getByRole("button", { name: "Make pass" }).click();
  await seen(t.getByText(`${RUN} Friend`), "The staff visitor card did not update");
  await fits(t, "my-visitors");
  const walk = (await guard.api("gate/visitors")).body.inside.find(
    (v) => v.visitorName === `${RUN} Walk In`,
  );
  await g.goto(`${studio}/print/visitor-pass?id=${walk.id}`, { waitUntil: "networkidle" });
  await seen(g.getByText(walk.passCode), "The pass did not print");
  await fits(g, "pass");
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
