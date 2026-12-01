// End-to-end check of staff growth & appraisal (M40): the catalogue and required training, a person's
// own record with certificate that HR verifies (never their own), an appraisal cycle with goals,
// self-assessment, hidden review drafts, anonymous peer comments, weighted score and sign-off, the
// screens on a phone and permissions. Cleans up after itself.
// Usage: SEED_PASSWORD=... node growth-check.mjs <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [studio, out = "growth-shots"] = process.argv.slice(2).map((s) => s?.replace(/\/$/, ""));
if (!studio) throw new Error("usage: node growth-check.mjs <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
const pdf = fs.readFileSync(new URL("./fixtures/tiny.pdf", import.meta.url));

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

const hr = await signIn("hr@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const teacher = await signIn("teacher@greenfield.test");
const exams = await signIn("exams@greenfield.test");
const accounts = await signIn("accounts@greenfield.test");

async function cleanup() {
  for (const c of ((await hr.api("growth/cycles")).body ?? []).filter((x) =>
    x.name.startsWith("qa"),
  )) {
    if (c.status === "OPEN") await hr.post(`growth/cycles/${c.id}/status`, { status: "CLOSED" });
    const gone = await admin.del(`growth/cycles/${c.id}?confirm=${encodeURIComponent(c.name)}`);
    check(gone.status === 204, `Clean-up of a cycle: ${gone.status} ${JSON.stringify(gone.body)}`);
  }
  for (const r of ((await hr.api("growth/records")).body ?? []).filter((x) =>
    x.title.startsWith("qa"),
  )) {
    check((await hr.del(`growth/records/${r.id}`)).status === 204, "Clean-up of a training record");
  }
  for (const c of ((await hr.api("growth/courses")).body ?? []).filter((x) =>
    x.title.startsWith("qa"),
  )) {
    check((await hr.del(`growth/courses/${c.id}`)).status === 200, "Clean-up of a course");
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
const myGrowth = async (who) => (await who.api("my-growth")).body;

try {
  await cleanup();
  const summary = (await hr.api("growth/summary")).body;
  check(summary?.due?.length >= 1 && summary.hours.length >= 5, "Sample training summary is empty");
  check(
    (await teacher.api("growth/summary")).status === 403,
    "A teacher could open the HR training screen",
  );
  check(
    (await accounts.api("growth/cycles")).status === 403,
    "Accounts could read appraisal cycles",
  );

  // Catalogue.
  const courseInput = {
    title: `${RUN} course`,
    category: "SAFETY",
    hours: 5,
    validMonths: 12,
    mandatoryFor: "ALL",
  };
  const made = await hr.post("growth/courses", courseInput);
  const course = made.body?.find?.((c) => c.title === courseInput.title);
  if (!course) throw new Error(`Course: ${made.status} ${JSON.stringify(made.body)}`);
  check(
    (await hr.post("growth/courses", courseInput)).status === 409,
    "A second course with the same title",
  );
  check(
    (await hr.post("growth/courses", { ...courseInput, title: `${RUN} bad`, validMonths: 999 }))
      .status === 400,
    "999 months accepted",
  );

  // My own training, checked by HR.
  const before = (await myGrowth(teacher)).verifiedHours;
  check(
    (
      await teacher.post("my-growth/training", {
        title: `${RUN} future`,
        category: "OTHER",
        completedOn: "2099-01-01",
        hours: 1,
      })
    ).status === 400,
    "Training in the future accepted",
  );
  const added = await teacher.post("my-growth/training", {
    title: `${RUN} own`,
    category: "TEACHING",
    completedOn: today,
    hours: 5,
  });
  const own = added.body?.records?.find((r) => r.title === `${RUN} own`);
  check(
    own?.status === "PENDING" && added.body.verifiedHours === before,
    `Own entry: ${added.status} ${own?.status}`,
  );
  const withFile = await teacher.api(`my-growth/training/${own.id}/certificate`, {
    method: "POST",
    multipart: { file: { name: "certificate.pdf", mimeType: "application/pdf", buffer: pdf } },
  });
  check(
    withFile.body?.records?.find((r) => r.id === own.id)?.fileName,
    `Certificate: ${withFile.status}`,
  );
  const link = (await teacher.api(`my-growth/training/${own.id}/certificate`)).body?.url;
  check(link && (await teacher.ctx.request.get(link)).ok(), "The certificate does not download");
  check(
    (await accounts.api(`my-growth/training/${own.id}/certificate`)).status === 404,
    "Someone else could open the certificate",
  );
  check(
    (await accounts.del(`my-growth/training/${own.id}`)).status === 404,
    "Someone else could remove the record",
  );
  check(
    (await hr.post(`growth/records/${own.id}/decision`, { decision: "REJECTED" })).status === 400,
    "Rejected without a reason",
  );
  await hr.post(`growth/records/${own.id}/decision`, { decision: "VERIFIED" });
  check((await myGrowth(teacher)).verifiedHours === before + 5, "Verified hours did not rise");
  check(
    (await teacher.del(`my-growth/training/${own.id}`)).status === 409,
    "A verified record was removed by its owner",
  );

  // Required training.
  const teacherStaff = (await teacher.api("my-staff")).body;
  const staff = (await hr.api("growth/staff")).body ?? [];
  const tId = staff.find((s) => s.name === teacherStaff.name)?.id;
  const hrName = (await hr.api("my-staff")).body.name;
  const hrId = staff.find((s) => s.name === hrName)?.id;
  const dueFor = async (id) =>
    ((await hr.api("growth/summary")).body.due ?? []).some(
      (d) => d.staffId === id && d.courseId === course.id,
    );
  check(await dueFor(tId), "A required course is not due");
  const recorded = await hr.post("growth/records", {
    staffIds: [tId, hrId],
    training: { courseId: course.id, completedOn: today },
  });
  check(recorded.status === 201, `Record training: ${recorded.status}`);
  check(!(await dueFor(tId)), "Still due after being recorded");
  const hrOwn = (await hr.api(`growth/records?staffId=${hrId}`)).body.find(
    (r) => r.title === courseInput.title,
  );
  check(hrOwn?.status === "PENDING", "HR's own record was verified automatically");
  check(
    (await hr.post(`growth/records/${hrOwn.id}/decision`, { decision: "VERIFIED" })).status === 409,
    "HR verified their own record",
  );
  check(
    (await hr.del(`growth/courses/${course.id}`)).status === 409,
    "A course with records was deleted",
  );

  // Appraisal.
  const people = (await hr.api("growth/reviewers")).body ?? [];
  const userOf = (name) => people.find((p) => p.name === name)?.userId;
  const adminName = (await admin.api("my-staff")).body.name;
  const reviewerId = userOf(adminName);
  const input = {
    name: `${RUN} cycle`,
    startsOn: "2026-04-01",
    endsOn: "2027-03-31",
    criteria: [
      { name: "Teaching", weight: 60 },
      { name: "Care", weight: 40 },
    ],
    peerReviews: true,
  };
  const cycle = (await hr.post("growth/cycles", input)).body;
  check(cycle?.status === "DRAFT", "Cycle not created");
  check(
    (await hr.post(`growth/cycles/${cycle.id}/status`, { status: "OPEN" })).status === 409,
    "An empty cycle opened",
  );
  check(
    (
      await hr.post(`growth/cycles/${cycle.id}/people`, {
        staffIds: [tId],
        reviewerId: userOf(teacherStaff.name),
      })
    ).body?.[0]?.reviewerId == null,
    "A person became their own reviewer",
  );
  const rows = (await hr.post(`growth/cycles/${cycle.id}/people`, { staffIds: [hrId], reviewerId }))
    .body;
  const hrRow = rows.find((r) => r.staffId === hrId);
  check(
    (await hr.put(`growth/appraisals/${hrRow.id}/reviewer`, { reviewerId })).status === 409,
    "HR chose their own reviewer",
  );
  await hr.del(`growth/appraisals/${rows.find((r) => r.staffId === tId).id}`);
  const people2 = (
    await hr.post(`growth/cycles/${cycle.id}/people`, { staffIds: [tId], reviewerId })
  ).body;
  const row = people2.find((r) => r.staffId === tId);
  check(
    (await teacher.api(`my-growth/appraisals/${row.id}`)).status === 200,
    "The person cannot see their appraisal",
  );
  await hr.post(`growth/cycles/${cycle.id}/status`, { status: "OPEN" });
  check(
    (await exams.api(`my-growth/appraisals/${row.id}`)).status === 404,
    "Someone else could read the appraisal",
  );
  check(
    (await exams.api(`my-growth/reviews/${row.id}`)).status === 404,
    "Someone else could review it",
  );
  const draft = await admin.put(`my-growth/reviews/${row.id}`, {
    scores: { Teaching: 2 },
    summary: `${RUN} draft review`,
    submit: false,
  });
  check(draft.status === 200, `Review draft: ${draft.status} ${JSON.stringify(draft.body)}`);
  let seenByTeacher = (await teacher.api(`my-growth/appraisals/${row.id}`)).body;
  check(
    seenByTeacher.review == null && !JSON.stringify(seenByTeacher).includes("draft review"),
    "The person can read a review draft",
  );
  check(
    (
      await admin.put(`my-growth/reviews/${row.id}`, {
        scores: { Teaching: 5, Care: 3 },
        summary: "x",
        submit: true,
      })
    ).status === 409,
    "Review sent before the self-assessment",
  );
  const goal = await teacher.post(`my-growth/appraisals/${row.id}/goals`, {
    title: `${RUN} goal`,
    measure: "A check",
  });
  const goalId = goal.body?.goals?.find((g) => g.title === `${RUN} goal`)?.id;
  check(goalId, "Goal not added");
  check(
    (await teacher.put(`my-growth/goals/${goalId}`, { progress: 140 })).status === 400,
    "140% accepted",
  );
  await teacher.put(`my-growth/goals/${goalId}`, { progress: 40, note: "On the way" });
  check(
    (
      await teacher.put(`my-growth/appraisals/${row.id}/self`, {
        scores: { Teaching: 4 },
        summary: "x",
        submit: true,
      })
    ).status === 400,
    "An incomplete self-assessment was sent",
  );
  check(
    (await admin.api(`my-growth/reviews/${row.id}`)).body.self == null,
    "The reviewer sees an unsent self-assessment",
  );
  const selfDraft = await teacher.put(`my-growth/appraisals/${row.id}/self`, {
    scores: { Teaching: 4 },
    summary: `${RUN} self`,
    submit: false,
  });
  check(selfDraft.status === 200, "Draft self-assessment failed");

  // Peers.
  const peerIds = [
    userOf((await exams.api("my-staff")).body.name),
    userOf((await accounts.api("my-staff")).body.name),
  ];
  check(
    (await hr.put(`growth/appraisals/${row.id}/peers`, { userIds: [reviewerId] })).status === 400,
    "The reviewer was asked as a peer",
  );
  await hr.put(`growth/appraisals/${row.id}/peers`, { userIds: peerIds });
  check(
    (await myGrowth(exams)).peerRequests.some((p) => p.id === row.id),
    "The peer request is missing",
  );
  check((await exams.post(`my-growth/peer/${row.id}`, {})).status === 400, "An empty peer comment");
  await exams.post(`my-growth/peer/${row.id}`, { strengths: `${RUN} shares resources` });
  await accounts.post(`my-growth/peer/${row.id}`, { suggestions: `${RUN} start meetings on time` });

  // Screens: the person sends the self-assessment on a phone.
  const tp = teacher.page;
  await tp.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await tp.getByRole("link", { name: "Open training and appraisal" }).click({ timeout: 30000 });
  await seen(tp.getByRole("heading", { name: "My training" }), "My training screen missing");
  await fits(tp, "my-growth");
  await tp.getByRole("button", { name: `Open: ${RUN} cycle` }).click();
  await tp.getByLabel("Self-assessment: Care").selectOption("5", { timeout: 30000 });
  await tp.getByLabel("Self-assessment summary").fill(`${RUN} self`);
  await fits(tp, "self");
  await tp.getByRole("button", { name: "Send self-assessment" }).click();
  await seen(tp.getByText(/Sent on/), "The self-assessment was not sent from the screen");
  check(
    (
      await teacher.put(`my-growth/appraisals/${row.id}/self`, {
        scores: {},
        summary: "y",
        submit: false,
      })
    ).status === 409,
    "A sent self-assessment was changed",
  );
  seenByTeacher = (await teacher.api(`my-growth/appraisals/${row.id}`)).body;
  check(seenByTeacher.peers.length === 0, "Peer comments shown before the review");
  const review = await admin.put(`my-growth/reviews/${row.id}`, {
    scores: { Teaching: 5, Care: 3 },
    summary: `${RUN} final review`,
    developmentPlan: "Visit a colleague's class",
    submit: true,
  });
  check(review.body?.overall === 4.2, `Overall: ${review.body?.overall} ${review.status}`);
  check(review.body?.self?.scores?.Care === 5, "The reviewer does not see the self-assessment");
  check(
    (await admin.put(`my-growth/reviews/${row.id}`, { scores: {}, summary: "z", submit: false }))
      .status === 409,
    "A sent review was changed",
  );
  seenByTeacher = (await teacher.api(`my-growth/appraisals/${row.id}`)).body;
  check(
    seenByTeacher.overall === 4.2 && seenByTeacher.peers.length === 2,
    `Person's view: ${seenByTeacher.overall} / ${seenByTeacher.peers.length} peers`,
  );
  check(
    seenByTeacher.peers.every((p) => !p.name),
    "Peer names are shown to the person",
  );
  const office = (await hr.api(`growth/appraisals/${row.id}`)).body;
  check(
    office.peers.every((p) => p.name),
    "The office does not see who commented",
  );
  await tp.goto(`${studio}/my-work/growth`, { waitUntil: "networkidle" });
  await tp.getByRole("button", { name: `Open: ${RUN} cycle` }).click({ timeout: 30000 });
  await tp.getByLabel("My comment (optional)").fill(`${RUN} thank you`, { timeout: 30000 });
  await tp.getByRole("button", { name: "I have read this appraisal" }).click();
  await seen(tp.getByText(/Read and signed off/), "Sign-off from the screen failed");
  await fits(tp, "signed-off");
  check(
    (await teacher.post(`my-growth/appraisals/${row.id}/acknowledge`, {})).status === 409,
    "Signed off twice",
  );

  // Office screens on a phone.
  const p = hr.page;
  await p.goto(`${studio}/growth`, { waitUntil: "networkidle" });
  await seen(p.getByRole("button", { name: "New appraisal cycle" }), "Cycles did not load");
  await fits(p, "cycles");
  await p.getByRole("button", { name: new RegExp(`${RUN} cycle`) }).click();
  await p
    .getByRole("button", { name: `Open appraisal of ${teacherStaff.name}` })
    .click({ timeout: 30000 });
  await seen(p.getByText(`${RUN} final review`), "The office view is incomplete");
  await fits(p, "appraisal");
  await p.getByRole("button", { name: "Training records" }).click();
  await seen(p.getByRole("heading", { name: "Waiting to be checked" }), "Training tab missing");
  await fits(p, "training");
  await p.getByRole("button", { name: "Courses & target" }).click();
  await seen(p.getByRole("button", { name: "Add course" }), "Catalogue missing");
  await fits(p, "catalogue");

  // Closed cycles are kept unless the administrator types the name.
  await hr.post(`growth/cycles/${cycle.id}/status`, { status: "CLOSED" });
  check(
    (await hr.del(`growth/cycles/${cycle.id}?confirm=${encodeURIComponent(input.name)}`)).status ===
      403,
    "HR deleted a closed cycle",
  );
  check(
    (await admin.del(`growth/cycles/${cycle.id}?confirm=wrong`)).status === 400,
    "Deleted without the right name",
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
