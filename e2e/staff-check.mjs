// End-to-end check of staff & HR (M05): the seeded staff and alerts, a staff record with
// qualification, verification and private document, HR attendance and the monthly register, leave
// with balances (apply, overlap, over-balance, approve, own-leave rule, substitution link, withdraw),
// self check-in by location, the Studio screens on a phone and permissions. Cleans up after itself.
// Usage: SEED_PASSWORD=... node staff-check.mjs <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [studio, out = "staff-shots"] = process.argv.slice(2).map((s) => s?.replace(/\/$/, ""));
if (!studio) throw new Error("usage: node staff-check.mjs <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const ist = (d) => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(d);
const today = ist(new Date());
const shift = (n) => ist(new Date(Date.now() + n * 86400000));
const weekday = (d) => new Date(`${d}T00:00:00Z`).getUTCDay(); // 0 = Sunday
const png = fs.readFileSync(new URL("./fixtures/tiny.png", import.meta.url));
const SCHOOL = { latitude: 17.44, longitude: 78.3489 };
const FAR = { latitude: 17.5, longitude: 78.3489 };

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
  const put = (path, data) => api(path, { method: "PUT", data });
  return { ctx, page: p, api, post, put };
}

const hr = await signIn(
  await browser.newContext({ ...devices["Galaxy S8"] }),
  "hr@greenfield.test",
);
const teacher = await signIn(
  await browser.newContext({
    ...devices["Galaxy S8"],
    permissions: ["geolocation"],
    geolocation: SCHOOL,
  }),
  "teacher@greenfield.test",
);
const admin = await signIn(await browser.newContext(), "admin@greenfield.test");

const mine = async () => (await teacher.api("my-staff")).body;
const list = async (q = "") => (await hr.api(`hr/staff?includeExited=true&q=${q}`)).body ?? [];
const me = await mine();
if (!me?.employeeCode) throw new Error(`Teacher has no staff record: ${JSON.stringify(me)}`);
const teacherRow = (await list()).find((s) => s.employeeCode === me.employeeCode);

async function cleanup() {
  for (const a of (await hr.api(`hr/leave?staffId=${teacherRow.id}`)).body ?? []) {
    if (a.reason.startsWith("qa") && (a.status === "PENDING" || a.status === "APPROVED"))
      await hr.post(`hr/leave/${a.id}/withdraw`);
  }
  if ((await mine())?.today?.checkIn)
    await hr.put("hr/attendance", {
      date: today,
      marks: [{ staffId: teacherRow.id, status: null }],
    });
  for (const s of await list("qa")) {
    if (!s.name.startsWith("qa")) continue;
    for (let n = 0; n <= 6; n++)
      await hr.put("hr/attendance", { date: shift(-n), marks: [{ staffId: s.id, status: null }] });
    const gone = await hr.api(`hr/staff/${s.id}`, { method: "DELETE" });
    check(gone.status === 204, `Clean-up of ${s.name}: ${gone.status}`);
  }
}

try {
  await cleanup();
  const ov = (await hr.api("hr/overview")).body;
  check(ov?.leaveTypes?.length >= 4, `Leave types: ${ov?.leaveTypes?.length}`);
  check(ov?.active >= 9, `Active staff: ${ov?.active}`);
  const alerts = (await hr.api("hr/alerts")).body ?? [];
  for (const [who, what] of [
    ["Ramesh Yadav", /expires soon/],
    ["Ramesh Yadav", /Contract ends soon/],
    ["Lakshmi Bai", /pending/],
  ])
    check(
      alerts.some((a) => a.name === who && what.test(a.what)),
      `Missing alert for ${who}: ${what}`,
    );

  // A staff record.
  const base = {
    name: `${RUN} Person`,
    designation: "Helper",
    department: "Support",
    employmentType: "CONTRACT",
    joinDate: shift(-6),
    phone: "+91 90000 79999",
  };
  const made = await hr.post("hr/staff", base);
  if (made.status !== 201)
    throw new Error(`Add staff: ${made.status} ${JSON.stringify(made.body)?.slice(0, 200)}`);
  const id = made.body.id;
  check(made.body.employeeCode?.startsWith("GDS-E"), `Employee code: ${made.body.employeeCode}`);
  check(
    (await hr.post("hr/staff", { ...base, employeeCode: made.body.employeeCode })).status === 409,
    "Duplicate employee code accepted",
  );
  check(
    (await hr.post("hr/staff", { ...base, phone: "abc" })).status === 400,
    "Bad phone accepted",
  );
  const stranger = await hr.post("hr/staff", {
    ...base,
    userId: "00000000-0000-0000-0000-000000000001",
  });
  check(stranger.status === 400, `Another school's sign-in returned ${stranger.status}`);
  const edited = await hr.put(`hr/staff/${id}`, { ...base, designation: "Senior helper" });
  check(
    edited.body?.designation === "Senior helper" &&
      edited.body?.employeeCode === made.body.employeeCode,
    "Edit lost data",
  );
  const q = await hr.post(`hr/staff/${id}/qualifications`, {
    title: "First aid",
    institution: "Sample",
    year: 2025,
  });
  check(q.body?.qualifications?.length === 1, "Qualification not added");
  const c = await hr.post(`hr/staff/${id}/checks`, {
    kind: "POLICE",
    status: "CLEARED",
    checkedOn: shift(-30),
    expiresOn: shift(-1),
  });
  check(c.body?.checks?.[0]?.expired === true, "Expired check not flagged");
  const doc = await hr.api(`hr/staff/${id}/documents?title=${RUN}`, {
    method: "POST",
    multipart: {
      title: `${RUN} ID proof`,
      file: { name: "id.png", mimeType: "image/png", buffer: png },
    },
  });
  const file = doc.body?.documents?.[0];
  check(file, `Document upload: ${doc.status}`);
  if (file) {
    const link = (await hr.api(`hr/documents/${file.id}/download`)).body?.url;
    check(link && (await hr.ctx.request.get(link)).ok(), "Document does not download");
    check(
      (await teacher.api(`hr/documents/${file.id}/download`)).status === 403,
      "A teacher could download a staff document",
    );
    await hr.api(`hr/documents/${file.id}`, { method: "DELETE" });
  }

  // Attendance and register.
  let past = shift(-1);
  for (let n = 1; weekday(past) === 0; n++) past = shift(-1 - n);
  check(
    (await hr.put("hr/attendance", { date: shift(2), marks: [{ staffId: id, status: "P" }] }))
      .status === 400,
    "Future attendance accepted",
  );
  check(
    (await hr.put("hr/attendance", { date: shift(-20), marks: [{ staffId: id, status: "P" }] }))
      .status === 400,
    "Attendance before joining accepted",
  );
  const sheet = (
    await hr.put("hr/attendance", {
      date: past,
      marks: [{ staffId: id, status: "A", note: `${RUN}` }],
    })
  ).body;
  check(sheet?.staff?.find((s) => s.staffId === id)?.status === "A", "Attendance not saved");
  const month = past.slice(0, 7);
  const reg = (await hr.api(`hr/register?month=${month}`)).body;
  const line = reg?.rows?.find((r) => r.staffId === id);
  check(line?.absent === 1 && line?.lossOfPay === 1, `Register: ${JSON.stringify(line)}`);
  check(
    line &&
      line.present + line.paidLeave + line.unpaidLeave + line.absent + line.unmarked ===
        line.workingDays,
    "Register days do not add up",
  );
  const csv = await hr.api(`hr/register.csv?month=${month}`);
  check(
    csv.headers["content-type"]?.includes("text/csv") &&
      String(csv.body).includes(`${RUN} Person`) &&
      String(csv.body).includes("Loss of pay days"),
    "Payroll export incomplete",
  );

  // Leave.
  const casual = me.balances.find((b) => b.code === "CL");
  const holidays = new Set(ov.holidays.map((h) => h.date));
  const free = (from) => {
    let n = from;
    while (weekday(shift(n)) === 0 || holidays.has(shift(n))) n++;
    return n;
  };
  const d1 = free(30);
  const date = shift(d1);
  const apply = (extra) =>
    teacher.post("my-staff/leave", {
      typeId: casual.typeId,
      from: date,
      to: date,
      halfDay: false,
      reason: `${RUN} leave`,
      ...extra,
    });
  check((await apply({ to: shift(d1 + 40) })).status === 409, "Leave above the balance accepted");
  const applied = await apply({});
  const req = applied.body?.applications?.find(
    (a) => a.reason === `${RUN} leave` && a.status === "PENDING",
  );
  check(
    applied.status === 201 && req?.days === 1,
    `Apply: ${applied.status} ${JSON.stringify(applied.body)?.slice(0, 200)}`,
  );
  check(
    applied.body?.balances?.find((b) => b.code === "CL")?.pending >= casual.pending + 1,
    "Pending leave not counted",
  );
  check((await apply({})).status === 409, "Overlapping leave accepted");
  check(
    (await teacher.post(`hr/leave/${req?.id}/decision`, { decision: "APPROVED" })).status === 403,
    "A teacher could approve leave",
  );
  const ok = await hr.post(`hr/leave/${req?.id}/decision`, { decision: "APPROVED", note: "Fine" });
  check(ok.status === 200, `Approve: ${ok.status} ${JSON.stringify(ok.body)?.slice(0, 160)}`);
  check(
    (await hr.post(`hr/leave/${req?.id}/decision`, { decision: "APPROVED" })).status === 409,
    "Leave approved twice",
  );
  check(
    (await mine()).balances.find((b) => b.code === "CL")?.used === casual.used + 1,
    "Approved leave not deducted",
  );
  const onDay = (await hr.api(`hr/attendance?date=${date}`)).status;
  check(onDay === 200, `Attendance sheet for a future leave day: ${onDay}`);
  const subs = (await admin.api(`timetable/substitutions?date=${date}`)).body;
  check(
    subs?.absences?.some((a) => a.name === me.name),
    `Approved leave did not reach substitutions: ${JSON.stringify(subs?.absences)}`,
  );
  const withdrawn = await teacher.post(`my-staff/leave/${req?.id}/cancel`);
  check(
    withdrawn.body?.balances?.find((b) => b.code === "CL")?.used === casual.used,
    "Withdrawn leave still deducted",
  );
  const after = (await admin.api(`timetable/substitutions?date=${date}`)).body;
  check(
    !after?.absences?.some((a) => a.name === me.name),
    "Withdrawn leave still marks the teacher away",
  );

  const half = await apply({ halfDay: true, reason: `${RUN} half` });
  const h = half.body?.applications?.find((a) => a.reason === `${RUN} half`);
  check(h?.days === 0.5, `Half day: ${h?.days}`);
  await teacher.post(`my-staff/leave/${h?.id}/cancel`);
  const before = (await hr.api(`hr/staff/${teacherRow.id}/balances`)).body.find(
    (b) => b.code === "CL",
  ).available;
  const plus = (
    await hr.post(`hr/staff/${teacherRow.id}/adjustments`, {
      typeId: casual.typeId,
      days: 2,
      reason: `${RUN} comp off`,
    })
  ).body;
  check(plus?.find((b) => b.code === "CL")?.available === before + 2, "Balance adjustment");
  await hr.post(`hr/staff/${teacherRow.id}/adjustments`, {
    typeId: casual.typeId,
    days: -2,
    reason: `${RUN} undo`,
  });

  const own = (
    await hr.post("my-staff/leave", {
      typeId: casual.typeId,
      from: date,
      to: date,
      reason: `${RUN} hr own`,
    })
  ).body?.applications?.find((a) => a.reason === `${RUN} hr own`);
  const self = await hr.post(`hr/leave/${own?.id}/decision`, { decision: "APPROVED" });
  check(self.status === 409, `HR could approve their own leave (${self.status})`);
  await hr.post(`my-staff/leave/${own?.id}/cancel`);

  // Self check-in.
  if (!(await mine()).today.status) {
    const away = await teacher.post("my-staff/check-in", FAR);
    check(
      away.status === 409 && /from the school/.test(away.body?.detail ?? ""),
      `Far check-in: ${away.status}`,
    );
    const p = teacher.page;
    await p.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
    await p.getByRole("button", { name: "Check in" }).click({ timeout: 20000 });
    await p
      .getByRole("button", { name: "Check out" })
      .waitFor({ timeout: 20000 })
      .catch(() => problems.push("On-screen check-in did not work"));
    check((await teacher.post("my-staff/check-in", SCHOOL)).status === 409, "Checked in twice");
    await p
      .getByRole("button", { name: "Check out" })
      .click()
      .catch(() => {});
    await p
      .getByText(/out at/)
      .first()
      .waitFor({ timeout: 20000 })
      .catch(() => problems.push("On-screen check-out did not work"));
  } else console.log("check-in skipped: today is already marked");

  // Teacher applies on the phone screen.
  const tp = teacher.page;
  await tp.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await tp.getByLabel("Type of leave").selectOption({ label: "Casual leave" });
  await tp.getByLabel("From", { exact: true }).fill(date);
  await tp.getByLabel("Reason", { exact: true }).fill(`${RUN} from phone`);
  await tp.getByRole("button", { name: "Apply for leave" }).click();
  await tp
    .getByText(`${RUN} from phone`)
    .waitFor({ timeout: 20000 })
    .catch(() => problems.push("Application from the screen not shown"));
  const tw = await tp.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check(tw <= 1, `My work scrolls sideways by ${tw}px`);
  await tp.screenshot({ path: `${out}/my-work.png`, fullPage: true });

  // HR screens on a phone.
  const p = hr.page;
  await p.goto(`${studio}/staff`, { waitUntil: "networkidle" });
  await p.getByRole("button", { name: new RegExp(`${RUN} Person`) }).click({ timeout: 20000 });
  await p
    .getByText("Leave this year")
    .waitFor({ timeout: 20000 })
    .catch(() => problems.push("Staff profile did not open"));
  await p.screenshot({ path: `${out}/profile.png`, fullPage: true });
  await p.getByRole("button", { name: "All staff" }).click();
  for (const tab of ["Attendance", "Leave", "Register & alerts", "HR setup"]) {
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
    if (tab === "Leave") {
      await p
        .getByText(`${RUN} from phone`)
        .waitFor({ timeout: 10000 })
        .catch(() => problems.push("HR does not see the new application"));
    }
  }

  // Exit, history and permissions.
  const left = await hr.post(`hr/staff/${id}/exit`, { date: today, reason: `${RUN} moved` });
  check(left.body?.status === "EXITED", "Exit not recorded");
  check(
    (await hr.api(`hr/staff/${id}`, { method: "DELETE" })).status === 409,
    "A person with attendance was deleted",
  );
  check(
    !((await hr.api(`hr/staff?q=${RUN}`)).body ?? []).length,
    "Someone who left is still in the default list",
  );
  for (const email of [
    "teacher@greenfield.test",
    "reception@greenfield.test",
    "accounts@greenfield.test",
  ]) {
    const u = email.startsWith("teacher")
      ? teacher
      : await signIn(await browser.newContext(), email);
    check((await u.api("hr/staff")).status === 403, `${email} could open staff records`);
    check((await u.api("my-staff")).status === 200, `${email} could not open their own page`);
  }
  const viewer = await signIn(await browser.newContext(), "viewer@greenfield.test");
  check((await viewer.api("my-staff")).status === 403, "A viewer could use staff self-service");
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
