// End-to-end check of transport (M14): fleet and compliance alerts, routes and stops, seats within
// capacity, route fees raised once into Fees, a trip refused for expired insurance, boarding on the
// attendant's phone including without signal, a child who is not listed, no finishing until every
// child is accounted for and the vehicle checked, what a parent sees, screens on a phone and
// permissions. Works on its own "qa…" records and removes them.
// Usage: SEED_PASSWORD=... node transport-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "transport-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node transport-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const NUM = Date.now().toString().slice(-6);
const RUN = `qa${NUM}`;
const CODE = `QA${NUM.slice(-4)}`;
const PHONE = `+91 91${NUM}11`;
const PIN = "7392";
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const shift = (n) =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(
    new Date(Date.now() + n * 86400000),
  );
const today = shift(0);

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

const office = await signIn("transport@greenfield.test");
const rider = await signIn("attendant@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const accounts = await signIn("accounts@greenfield.test");
const teacher = await signIn("teacher@greenfield.test");
const overview = async () => (await office.api("transport/overview")).body;

async function cleanup() {
  let ov = await overview();
  for (const r of (ov?.routes ?? []).filter((x) => x.code.startsWith("QA"))) {
    const gone = await admin.del(`transport/routes/${r.id}?confirm=${r.code}`);
    check(gone.status === 200, `Clean-up of a route: ${gone.status} ${JSON.stringify(gone.body)}`);
  }
  ov = await overview();
  for (const v of (ov?.vehicles ?? []).filter((x) => x.registration.startsWith("QA")))
    await office.del(`transport/vehicles/${v.id}`);
  for (const c of (ov?.crew ?? []).filter((x) => x.name.startsWith("qa")))
    await office.del(`transport/crew/${c.id}`);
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
  const ov = await overview();
  check(ov?.routes?.length >= 2 && ov.vehicles.length >= 2, "Sample routes are missing");
  check(
    ov.alerts.some((a) => /Insurance/.test(a.what)) &&
      ov.alerts.some((a) => /police/i.test(a.what)),
    `Compliance alerts: ${JSON.stringify(ov.alerts)}`,
  );
  for (const [who, name] of [
    [teacher, "A teacher"],
    [rider, "The attendant"],
    [accounts, "Accounts"],
  ]) {
    check(
      (await who.api("transport/overview")).status === 403,
      `${name} could open the transport office`,
    );
  }
  check((await teacher.api("my-trips")).status === 403, "A teacher could open trips");

  // Fleet.
  const login = ov.logins.find((l) => l.name === "Bus Attendant");
  if (!login) throw new Error(`No attendant sign-in: ${JSON.stringify(ov.logins)}`);
  const vehicle = (extra) => ({
    registration: `QA ${NUM}`,
    kind: "VAN",
    capacity: 1,
    fitnessUntil: shift(200),
    permitUntil: shift(200),
    insuranceUntil: shift(-1),
    active: true,
    ...extra,
  });
  check(
    (await office.post("transport/vehicles", vehicle({ trackingUrl: "http://example.com/x" })))
      .status === 400,
    "An insecure tracking link was accepted",
  );
  const withVan = await office.post(
    "transport/vehicles",
    vehicle({ trackingUrl: "https://example.com/track" }),
  );
  const van = withVan.body?.vehicles?.find((v) => v.registration === `QA ${NUM}`);
  if (!van) throw new Error(`Vehicle: ${withVan.status} ${JSON.stringify(withVan.body)}`);
  const crew = async (kind, name, extra) =>
    (
      await office.post("transport/crew", {
        kind,
        name,
        phone: "+91 90000 70999",
        licenceUntil: kind === "DRIVER" ? shift(300) : null,
        policeCheckedUntil: shift(300),
        ...extra,
      })
    ).body.crew.find((c) => c.name === name);
  const driver = await crew("DRIVER", `${RUN} Driver`);
  const helper = await crew("ATTENDANT", `${RUN} Helper`, { userId: login.userId });
  check(
    (await office.post("transport/routes", { code: CODE, name: "Check", driverId: helper.id }))
      .status === 400,
    "An attendant was assigned as driver",
  );
  const made = await office.post("transport/routes", {
    code: CODE,
    name: `${RUN} route`,
    vehicleId: van.id,
    driverId: driver.id,
    attendantId: helper.id,
  });
  const route = made.body?.routes?.find((r) => r.code === CODE);
  if (!route) throw new Error(`Route: ${made.status} ${JSON.stringify(made.body)}`);
  check(
    (await office.post("transport/routes", { code: CODE, name: "Again" })).status === 409,
    "A route number was used twice",
  );
  await office.post(`transport/routes/${route.id}/stops`, {
    position: 1,
    name: "North gate",
    pickupTime: "07:10",
    dropTime: "15:50",
    feePaise: 100000,
  });
  const withStops = await office.post(`transport/routes/${route.id}/stops`, {
    position: 2,
    name: "South lane",
    feePaise: 80000,
  });
  const [north, south] = withStops.body.routes.find((r) => r.code === CODE).stops;

  // Children and seats.
  const sections =
    (await admin.api(`sis/sections?year=${(await admin.api("sis/settings")).body.currentYear}`))
      .body ?? [];
  const section = sections.find((s) => s.label === "Class 2 A");
  const student = async (name, guardians) =>
    (
      await admin.post("sis/students", {
        name: `${RUN} ${name}`,
        gender: "FEMALE",
        sectionId: section?.id,
        guardians,
      })
    ).body;
  const first = await student("Asha", [
    { name: `${RUN} Parent`, phone: PHONE, relation: "MOTHER" },
  ]);
  const ids = [
    first.student.id,
    (await student("Bala", [])).student.id,
    (await student("Chitra", [])).student.id,
  ];
  const seat = (i, stop, direction) =>
    office.post("transport/seats", {
      studentId: ids[i],
      routeId: route.id,
      stopId: stop.id,
      direction,
    });
  check((await seat(0, north, "BOTH")).status === 201, "The first seat failed");
  const full = await seat(1, north, "PICKUP");
  check(full.status === 409, `A second child fitted a one-seat vehicle: ${full.status}`);
  await office.put(
    `transport/vehicles/${van.id}`,
    vehicle({ capacity: 5, trackingUrl: "https://example.com/track" }),
  );
  check(
    (await seat(1, north, "PICKUP")).status === 201 &&
      (await seat(2, south, "DROP")).status === 201,
    "Seats failed after adding capacity",
  );
  check(
    (await office.put(`transport/vehicles/${van.id}`, vehicle({ capacity: 1 }))).status === 409,
    "A vehicle was shrunk below its riders",
  );
  check(
    (await office.del(`transport/stops/${north.id}`)).status === 409,
    "A stop in use was deleted",
  );

  // Route fees.
  const period = `${RUN} term`;
  const preview = (
    await accounts.api(`transport/billing?period=${encodeURIComponent(period)}&routeId=${route.id}`)
  ).body;
  const amounts = (preview?.lines ?? []).map((l) => l.amountPaise).sort((a, b) => a - b);
  check(
    JSON.stringify(amounts) === JSON.stringify([48000, 60000, 100000]),
    `Route fees: ${JSON.stringify(amounts)}`,
  );
  const head = ((await accounts.api("transport/billing/heads")).body ?? []).find((h) =>
    /transport/i.test(h.name),
  );
  const raise = { period, headId: head?.id, dueDate: shift(15), routeId: route.id };
  check(
    (await office.post("transport/billing", raise)).status === 403,
    "The transport office raised fees without the fees permission",
  );
  const raised = await accounts.post("transport/billing", raise);
  check(
    raised.body?.charges === 3,
    `Raised: ${raised.status} ${JSON.stringify(raised.body)?.slice(0, 200)}`,
  );
  check(
    (await accounts.post("transport/billing", raise)).body?.charges === 0,
    "Children were charged twice",
  );

  // The trip.
  const start = (who, leg, overrideReason) =>
    who.post("my-trips", { routeId: route.id, direction: leg, overrideReason });
  const mine = (await rider.api("my-trips")).body ?? [];
  check(
    mine.some((r) => r.id === route.id && r.problems.some((p) => /insurance/i.test(p))),
    "The expired insurance is not shown to the attendant",
  );
  check(
    (await start(rider, "PICKUP", "urgent")).status === 409,
    "The attendant ran an uninsured vehicle",
  );
  check((await start(teacher, "PICKUP")).status === 403, "A teacher started a trip");
  await office.put(
    `transport/vehicles/${van.id}`,
    vehicle({ capacity: 5, insuranceUntil: shift(300), trackingUrl: "https://example.com/track" }),
  );
  const other = ov.routes.find((r) => r.code === "R2");
  check(
    (await rider.post("my-trips", { routeId: other.id, direction: "PICKUP" })).status === 404,
    "The attendant ran someone else's route",
  );
  const trip = await start(rider, "PICKUP");
  check(
    trip.status === 201 && trip.body.riders.length === 2,
    `Pick-up trip: ${trip.status} ${trip.body?.riders?.length}`,
  );
  check((await start(rider, "PICKUP")).status === 409, "The same trip was started twice");
  const t = trip.body.id;
  const marks = (list) =>
    rider.post(`my-trips/${t}/marks`, {
      marks: list.map(([i, action]) => ({
        studentId: ids[i],
        action,
        at: new Date().toISOString(),
      })),
    });
  check(
    (await rider.post(`my-trips/${t}/end`, { checkedEmpty: true })).status === 409,
    "Finished with children not accounted for",
  );
  await marks([
    [0, "BOARD"],
    [1, "ABSENT"],
  ]);
  const odd = await marks([
    [1, "ALIGHT"],
    [0, "BOARD"],
  ]);
  check(
    odd.body?.rejected?.length === 1 &&
      odd.body.riders.find((r) => r.studentId === ids[0])?.state === "BOARDED",
    `Odd marks: ${JSON.stringify(odd.body?.rejected)}`,
  );
  check(
    (await rider.api(`my-trips/${t}/search?q=qa`)).body?.length === 0,
    "Two letters searched the school roll",
  );
  const found =
    (await rider.api(`my-trips/${t}/search?q=${encodeURIComponent(`${RUN} Chitra`)}`)).body ?? [];
  check(found.length === 1 && !("guardianPhone" in found[0]), "Unlisted child search is wrong");
  const extra = await rider.post(`my-trips/${t}/riders`, { studentId: ids[2] });
  check(
    extra.body?.riders?.find((r) => r.studentId === ids[2])?.extra === true,
    "The unlisted child was not added",
  );
  const stillOn = await rider.post(`my-trips/${t}/end`, { checkedEmpty: true });
  check(
    stillOn.status === 409 && /on board/.test(stillOn.body?.detail ?? ""),
    "Finished with children on board",
  );
  await marks([
    [0, "ALIGHT"],
    [2, "ALIGHT"],
  ]);
  check(
    (await rider.post(`my-trips/${t}/end`, { checkedEmpty: false })).status === 400,
    "Finished without checking the vehicle",
  );
  check(
    (await rider.post(`my-trips/${t}/end`, { checkedEmpty: true })).body?.status === "ENDED",
    "The trip did not finish",
  );
  check((await marks([[0, "UNDO"]])).status === 409, "A finished trip was changed");
  check((await rider.del(`my-trips/${t}`)).status === 409, "A finished trip was removed");

  // The way home, run on the phone screen, with the signal lost part way.
  const home = await start(rider, "DROP");
  check(home.body?.riders?.length === 2, `Drop trip riders: ${home.body?.riders?.length}`);
  const h = home.body.id;
  check(
    (await rider.post(`my-trips/${h}/delay`, { minutes: 3 })).status === 400,
    "A three minute delay was accepted",
  );
  check(
    (await rider.post(`my-trips/${h}/delay`, { minutes: 15 })).body?.delayMinutes === 15,
    "The delay was not recorded",
  );
  check(
    (await rider.post(`my-trips/${h}/delay`, { minutes: 20 })).status === 409,
    "A second delay message at once",
  );
  const p = rider.page;
  await p.goto(`${studio}/my-trips`, { waitUntil: "networkidle" });
  await fits(p, "my-trips");
  await p
    .getByRole("button", { name: `Open the from school trip of route ${CODE}` })
    .click({ timeout: 30000 });
  await p.getByRole("button", { name: `Boarded: ${RUN} Asha` }).click({ timeout: 30000 });
  await seen(p.getByText("1 on board"), "Boarding on screen did not show");
  await p.waitForTimeout(1500);
  // What the parent sees, while the child is on the bus.
  const gid = first.guardians?.[0]?.guardianId;
  const invite = await admin.post(`portal/guardians/${gid}/invite`);
  const parent = await browser.newContext({ ...devices["Galaxy S8"] });
  const setup = await parent.request.post(`${site}/api/portal/setup`, {
    headers: { "X-Portal": "1" },
    data: { code: invite.body?.link?.split("code=")[1], phone: PHONE, pin: PIN },
  });
  check(
    setup.ok(),
    `Parent setup: ${setup.status()} (set-up is limited to a few times in a quarter of an hour)`,
  );
  const familyView = async () =>
    (await parent.request.get(`${site}/api/portal/transport`)).json().catch(() => []);
  const view = await familyView();
  const bus = view?.[0]?.transport;
  check(
    view.length === 1 && bus?.route.startsWith(CODE),
    `Parent view: ${JSON.stringify(view)?.slice(0, 200)}`,
  );
  const running = bus?.today?.find((d) => d.direction === "DROP");
  check(
    running?.state === "BOARDED" &&
      running.trackingUrl === "https://example.com/track" &&
      running.delayMinutes === 15,
    `On board: ${JSON.stringify(running)}`,
  );
  check(
    bus?.today?.find((d) => d.direction === "PICKUP")?.trackingUrl == null,
    "A tracking link is shown after the trip",
  );
  const pp = await parent.newPage();
  await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
  const sec = pp.locator('section[aria-labelledby="bus"]');
  await seen(sec.getByText("See where the bus is"), "The portal has no tracking link");
  await fits(pp, "portal");
  await sec.screenshot({ path: `${out}/portal-bus.png` }).catch(() => {});

  await rider.ctx.setOffline(true);
  await p.getByRole("button", { name: `Got off: ${RUN} Asha` }).click();
  await p.getByRole("button", { name: `Not travelling: ${RUN} Chitra` }).click();
  await seen(p.getByText(/2 mark\(s\) saved on this phone/), "Marks without signal are not kept");
  check(
    await p.getByRole("button", { name: "Finish trip" }).isDisabled(),
    "A trip could be finished with unsent marks",
  );
  const meanwhile = (await office.api(`my-trips/${h}`)).body;
  check(
    meanwhile.riders.find((r) => r.studentId === ids[0]).state === "BOARDED",
    "An offline mark reached the school",
  );
  await fits(p, "offline");
  await rider.ctx.setOffline(false);
  await p
    .getByText(/saved on this phone/)
    .first()
    .waitFor({ state: "detached", timeout: 40000 })
    .catch(() => problems.push("Waiting marks were not sent when the signal returned"));
  const synced = (await office.api(`my-trips/${h}`)).body;
  check(
    synced.riders.find((r) => r.studentId === ids[0]).state === "ALIGHTED" &&
      synced.riders.find((r) => r.studentId === ids[2]).state === "ABSENT",
    `After reconnecting: ${JSON.stringify(synced.riders.map((r) => r.state))}`,
  );

  const gotOff = (await familyView())?.[0]?.transport?.today?.find((d) => d.direction === "DROP");
  check(
    gotOff?.state === "ALIGHTED" && gotOff.trackingUrl == null && gotOff.delayMinutes == null,
    `After getting off: ${JSON.stringify(gotOff)}`,
  );

  await p.getByRole("checkbox").check();
  await p.getByRole("button", { name: "Finish trip" }).click();
  await seen(p.getByText(/finished/), "Finishing on the phone failed");
  await fits(p, "finished");
  const after = (await familyView())?.[0]?.transport;
  check(
    after?.today?.every((d) => d.trackingUrl == null),
    "The tracking link stayed after the trips",
  );

  // The office.
  const day = (await office.api(`transport/trips?date=${today}`)).body ?? [];
  const morning = day.find((x) => x.route === CODE && x.direction === "PICKUP");
  check(
    morning?.extras === 1 && morning.travelled === 2 && morning.absent === 1,
    `Day summary: ${JSON.stringify(morning)}`,
  );
  const o = office.page;
  await o.goto(`${studio}/transport`, { waitUntil: "networkidle" });
  await seen(o.getByRole("heading", { name: "Needs attention" }), "The office screen did not load");
  await fits(o, "today");
  for (const tab of ["Routes & stops", "Children", "Vehicles & crew"]) {
    await o.getByRole("button", { name: tab, exact: true }).click();
    await o.waitForTimeout(1200);
    await fits(o, tab.replace(/\W+/g, "-").toLowerCase());
  }
  const a = accounts.page;
  await a.goto(`${studio}/transport`, { waitUntil: "networkidle" });
  await a.getByLabel("Period").fill(period);
  await a.getByRole("button", { name: "Show the list" }).click();
  await seen(a.getByText("Raised").first(), "The route fee list did not show");
  await fits(a, "route-fees");

  check(
    (await office.del(`transport/routes/${route.id}`)).status === 409,
    "A route with records was deleted",
  );
  check(
    (await office.del(`transport/routes/${route.id}?confirm=${CODE}`)).status === 403,
    "The transport office deleted boarding records",
  );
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
