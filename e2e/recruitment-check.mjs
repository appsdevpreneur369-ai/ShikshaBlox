// End-to-end check of recruitment & onboarding (M39): vacancy approval, the careers page and an
// online application with a résumé, the pipeline, an interview scored by a panellist who sees only
// their own panel, an offer with approval, the joining checklist with guarded waivers, conversion to
// a staff record, screens on a phone and permissions. Cleans up after itself.
// Usage: SEED_PASSWORD=... node recruitment-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "recruitment-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node recruitment-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
const pdf = fs.readFileSync(new URL("./fixtures/tiny.pdf", import.meta.url));
const phoneNo = `+91 9${Date.now().toString().slice(-9)}`;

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
const accounts = await signIn("accounts@greenfield.test");
const visitor = await browser.newContext({ ...devices["Galaxy S8"] });

async function cleanup() {
  const vacancies = (await hr.api("recruitment/vacancies")).body ?? [];
  for (const v of vacancies.filter((x) => x.title.startsWith("qa"))) {
    for (const row of (await hr.api(`recruitment/applications?vacancyId=${v.id}`)).body ?? []) {
      const joining = (await admin.api(`recruitment/applications/${row.id}/joining`)).body;
      if (row.stage !== "JOINED") {
        for (const o of joining?.offers ?? []) {
          if (["DRAFT", "APPROVED", "ACCEPTED"].includes(o.status))
            await admin.post(`recruitment/offers/${o.id}/withdraw`, { reason: `${RUN} clean-up` });
        }
      }
      const a = (await hr.api(`recruitment/applications/${row.id}`)).body;
      if (a?.staffId) {
        const gone = await hr.del(`hr/staff/${a.staffId}`);
        check(gone.status === 204, `Clean-up of the staff record: ${gone.status}`);
      }
      const erased = await hr.del(`recruitment/applications/${row.id}`);
      check(
        erased.status === 204,
        `Clean-up of an application: ${erased.status} ${JSON.stringify(erased.body)}`,
      );
    }
    await hr.post(`recruitment/vacancies/${v.id}/close`);
    const gone = await hr.del(`recruitment/vacancies/${v.id}`);
    check(
      gone.status === 204,
      `Clean-up of a vacancy: ${gone.status} ${JSON.stringify(gone.body)}`,
    );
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
/** The school site may keep the careers list for a minute; reload until the change shows. */
async function eventually(page, url, test) {
  const until = Date.now() + 200000;
  do {
    await page.goto(url, { waitUntil: "networkidle" });
    if (await test()) return true;
    await page.waitForTimeout(5000);
  } while (Date.now() < until);
  return false;
}

try {
  await cleanup();
  const ov = (await hr.api("recruitment/overview")).body;
  check(
    ov?.settings?.criteria?.length >= 3 && ov.settings.checklist.length >= 5,
    "Hiring setup missing",
  );
  check(((await hr.api("recruitment/vacancies")).body ?? []).length >= 3, "No sample vacancies");
  check(
    (await teacher.api("recruitment/overview")).status === 403,
    "A teacher could open recruitment",
  );
  check(
    (await accounts.api("recruitment/applications")).status === 403,
    "Accounts could read applicants",
  );
  const badLetter = await hr.put("recruitment/settings", {
    ...ov.settings,
    offerTemplate: "Dear {{salary}}",
  });
  check(badLetter.status === 400, "An unknown letter field was accepted");

  // Vacancy with approval.
  const title = `${RUN} Science teacher`;
  const input = {
    title,
    department: "Academics",
    location: "Main campus",
    employmentType: "PERMANENT",
    teaching: true,
    openings: 1,
    description: "Teach science to classes 6 to 8.",
    requirements: "B.Ed.",
    closesOn: null,
    onWebsite: true,
  };
  const made = await hr.post("recruitment/vacancies", input);
  if (made.status !== 201) throw new Error(`Vacancy: ${made.status} ${JSON.stringify(made.body)}`);
  const vacancyId = made.body.id;
  const site1 = await visitor.newPage();
  const listed = () => site1.getByRole("link", { name: `View and apply: ${title}` }).count();
  await site1.goto(`${site}/careers`, { waitUntil: "networkidle" });
  check((await listed()) === 0, "A draft vacancy is on the website");
  check(
    (await hr.post(`recruitment/vacancies/${vacancyId}/approve`)).status === 403,
    "HR could approve a vacancy",
  );
  check(
    (await admin.post(`recruitment/vacancies/${vacancyId}/approve`)).status === 409,
    "A draft was approved without being sent",
  );
  await hr.post(`recruitment/vacancies/${vacancyId}/submit`);
  check(
    (await admin.post(`recruitment/vacancies/${vacancyId}/reject`, { note: "" })).status === 400,
    "Sent back without a reason",
  );
  await admin.post(`recruitment/vacancies/${vacancyId}/reject`, { note: "Add the subject" });
  await hr.post(`recruitment/vacancies/${vacancyId}/submit`);
  const open = await admin.post(`recruitment/vacancies/${vacancyId}/approve`);
  check(open.body?.status === "OPEN", `Approval: ${open.status}`);
  check(
    (await hr.put(`recruitment/vacancies/${vacancyId}`, input)).status === 409,
    "HR reworded a published vacancy",
  );

  // The careers page and an online application.
  check(
    await eventually(site1, `${site}/careers`, async () => (await listed()) > 0),
    "The open vacancy is not on the careers page",
  );
  await fits(site1, "careers");
  await site1.getByRole("link", { name: `View and apply: ${title}` }).click();
  await seen(
    site1.getByRole("heading", { name: "Apply for this position" }),
    "The job page did not open",
  );
  await site1.getByLabel("Your name *").fill(`${RUN} Applicant`);
  await site1.getByLabel("Mobile number *").fill(phoneNo);
  await site1.getByLabel("Highest qualification").fill("M.Sc., B.Ed.");
  await site1.getByLabel("Years of experience").fill("4");
  await site1
    .locator('input[name="resume"]')
    .setInputFiles({ name: "resume.pdf", mimeType: "application/pdf", buffer: pdf });
  await site1.locator('input[name="consent"]').check();
  await fits(site1, "job");
  await site1.getByRole("button", { name: "Send application" }).click();
  await seen(
    site1.getByRole("heading", { name: "Application sent" }),
    "The online application was not accepted (this check can only apply a few times in half an hour)",
  );
  const noResume = await visitor.request.post(`${site}/api/job-application/${vacancyId}`, {
    multipart: { data: JSON.stringify({ name: `${RUN} None`, phone: phoneNo, consent: true }) },
  });
  check(
    [400, 429].includes(noResume.status()),
    `An application without a résumé returned ${noResume.status()}`,
  );

  const rows = (await hr.api(`recruitment/applications?vacancyId=${vacancyId}`)).body ?? [];
  const row = rows.find((r) => r.name === `${RUN} Applicant`);
  if (!row) throw new Error("The online application did not arrive");
  check(row.source === "WEBSITE" && row.stage === "NEW", `Arrived as ${row.source}/${row.stage}`);
  const id = row.id;
  let a = (await hr.api(`recruitment/applications/${id}`)).body;
  const file = a.files[0];
  check(file?.label === "Résumé", "The résumé is missing");
  const link = file && (await hr.api(`recruitment/files/${file.id}/download`)).body?.url;
  check(link && (await hr.ctx.request.get(link)).ok(), "The résumé does not download");
  const walk = await hr.post(`recruitment/vacancies/${vacancyId}/applications`, {
    name: `${RUN} Walkin`,
    phone: phoneNo,
    source: "WALK_IN",
  });
  check(walk.status === 201, `Walk-in: ${walk.status}`);
  check(
    ((await hr.api(`recruitment/applications?vacancyId=${vacancyId}`)).body ?? []).some(
      (r) => r.repeat,
    ),
    "A repeat mobile number is not flagged",
  );

  // Pipeline and interview.
  check(
    (await hr.post(`recruitment/applications/${id}/stage`, { stage: "OFFERED" })).status === 409,
    "Offered by hand",
  );
  a = (await hr.post(`recruitment/applications/${id}/stage`, { stage: "SHORTLISTED" })).body;
  check(a?.stage === "SHORTLISTED", "Shortlisting failed");
  const teacherName = (await teacher.api("my-staff")).body?.name;
  const panelist = ((await hr.api("recruitment/interviewers")).body ?? []).find(
    (p) => p.name === teacherName,
  );
  if (!panelist) throw new Error(`No interviewer called ${teacherName}`);
  const scheduled = await hr.post(`recruitment/applications/${id}/interviews`, {
    startsAt: new Date(Date.now() + 2 * 86400000).toISOString(),
    kind: "DEMO_CLASS",
    place: "Room 4",
    panel: [panelist.userId],
  });
  check(
    scheduled.status === 201,
    `Interview: ${scheduled.status} ${JSON.stringify(scheduled.body)}`,
  );
  const interviewId = scheduled.body?.[0]?.id;
  const duty = ((await teacher.api("my-interviews")).body ?? []).find((m) => m.id === interviewId);
  check(duty && duty.applicant === `${RUN} Applicant`, "The panellist does not see the interview");
  check(
    duty && !JSON.stringify(duty).includes(phoneNo),
    "The panellist sees the candidate's phone number",
  );
  check(
    (await teacher.api(`my-interviews/files/${file.id}/download`)).status === 200,
    "The panellist cannot read the résumé",
  );
  check(
    (await teacher.api(`recruitment/files/${file.id}/download`)).status === 403,
    "A teacher could use the office download",
  );
  check(
    (await accounts.api(`my-interviews/files/${file.id}/download`)).status === 404,
    "Someone off the panel could read the résumé",
  );
  check(
    (
      await accounts.put(`my-interviews/${interviewId}/scorecard`, {
        scores: {},
        recommendation: "YES",
      })
    ).status === 404,
    "Someone off the panel could score",
  );
  const criterion = ov.settings.criteria[0];
  check(
    (
      await teacher.put(`my-interviews/${interviewId}/scorecard`, {
        scores: { [criterion]: 7 },
        recommendation: "YES",
      })
    ).status === 400,
    "A score of 7 was accepted",
  );
  const tp = teacher.page;
  await tp.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await tp.getByRole("button", { name: `Score ${RUN} Applicant` }).click({ timeout: 30000 });
  await tp.getByLabel(criterion).selectOption("4");
  await tp.getByLabel("My recommendation").selectOption("YES");
  await fits(tp, "scorecard");
  await tp.getByRole("button", { name: "Save scorecard" }).click();
  await seen(tp.getByText("Scored"), "The scorecard was not saved from the screen");
  const cards = (await hr.api(`recruitment/interviews?applicationId=${id}`)).body ?? [];
  check(cards[0]?.averages?.[criterion] === 4, `Average: ${JSON.stringify(cards[0]?.averages)}`);

  // Offer.
  const offerInput = {
    designation: "Science teacher",
    joiningDate: today,
    monthlyGross: rupees(35000),
    respondBy: today,
    letter: null,
  };
  check(
    (await hr.post(`recruitment/applications/${id}/offers`, offerInput)).status === 409,
    "An offer before selection",
  );
  await hr.post(`recruitment/applications/${id}/stage`, { stage: "SELECTED" });
  const prepared = await hr.post(`recruitment/applications/${id}/offers`, offerInput);
  const offer = prepared.body?.offers?.[0];
  check(
    offer?.letter?.includes(`${RUN} Applicant`) && offer.letter.includes("35,000"),
    `Letter: ${offer?.letter?.slice(0, 200)}`,
  );
  check(
    (await hr.post(`recruitment/offers/${offer.id}/approve`)).status === 403,
    "HR could approve an offer",
  );
  check(
    (await hr.post(`recruitment/offers/${offer.id}/answer`, { accepted: true })).status === 409,
    "Accepted before approval",
  );
  check(
    (await admin.post(`recruitment/offers/${offer.id}/approve`)).status === 200,
    "Offer approval failed",
  );
  check(
    (await hr.post(`recruitment/offers/${offer.id}/withdraw`, { reason: "x" })).status === 403,
    "HR withdrew an approved offer",
  );
  const accepted = await hr.post(`recruitment/offers/${offer.id}/answer`, { accepted: true });
  const items = accepted.body?.items ?? [];
  check(items.length >= 5, `Checklist: ${items.length}`);

  // Joining checklist and the staff record.
  check(
    (await hr.post(`recruitment/applications/${id}/hire`, {})).status === 409,
    "Joined with open checks",
  );
  const required = items.filter((i) => i.required && i.stage === "PRE_JOINING");
  const last = required.at(-1);
  const others = required.slice(0, -1);
  check(
    (await hr.post(`recruitment/items/${last.id}`, { status: "WAIVED", note: "later" })).status ===
      403,
    "HR waived a required check",
  );
  check(
    (await admin.post(`recruitment/items/${last.id}`, { status: "WAIVED" })).status === 400,
    "Waived without a reason",
  );
  for (const i of others) await hr.post(`recruitment/items/${i.id}`, { status: "DONE" });
  await admin.post(`recruitment/items/${last.id}`, {
    status: "WAIVED",
    note: `${RUN} seen last year`,
  });
  const joined = await hr.post(`recruitment/applications/${id}/hire`, {});
  check(
    joined.body?.stage === "JOINED" && joined.body.staffId,
    `Hire: ${joined.status} ${JSON.stringify(joined.body)?.slice(0, 200)}`,
  );
  const record = (await hr.api(`hr/staff/${joined.body.staffId}`)).body;
  check(
    record?.name === `${RUN} Applicant` &&
      record.designation === "Science teacher" &&
      record.teaching === true,
    "Staff record is wrong",
  );
  check(
    record?.checks?.some((c) => c.kind === "POLICE" && c.status === "CLEARED"),
    "Verifications not carried over",
  );
  check(
    (await hr.del(`recruitment/applications/${id}`)).status === 409,
    "A joined applicant was erased",
  );
  const filled = ((await hr.api("recruitment/vacancies")).body ?? []).find(
    (v) => v.id === vacancyId,
  );
  check(filled?.status === "CLOSED", `A filled vacancy stayed ${filled?.status}`);
  check(
    await eventually(site1, `${site}/careers`, async () => (await listed()) === 0),
    "A closed vacancy stays on the careers page",
  );

  // Screens.
  const p = hr.page;
  await p.goto(`${studio}/recruitment`, { waitUntil: "networkidle" });
  await seen(p.getByRole("button", { name: "New vacancy" }), "Vacancies did not load");
  await fits(p, "vacancies");
  await p.getByRole("button", { name: `Applications for ${title}` }).click();
  await p.getByRole("button", { name: new RegExp(`${RUN} Applicant`) }).click({ timeout: 30000 });
  await seen(
    p.getByRole("heading", { name: "Joining checklist" }),
    "The applicant screen is incomplete",
  );
  await fits(p, "applicant");
  await p.getByRole("button", { name: "Interviews", exact: true }).click();
  await seen(p.getByText(`${RUN} Applicant`), "Interview list missing");
  await fits(p, "interviews");
  await p.getByRole("button", { name: "Hiring setup" }).click();
  await seen(p.getByRole("button", { name: "Save hiring setup" }), "Setup missing");
  await fits(p, "setup");
  const a2 = admin.page;
  await a2.goto(`${studio}/print/offer-letter?id=${offer.id}`, { waitUntil: "networkidle" });
  await seen(a2.getByText(/We are pleased to offer you/), "Offer letter did not print");
  await a2.screenshot({ path: `${out}/offer-letter.png`, fullPage: true });
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  await cleanup().catch((e) => problems.push(`Clean-up failed: ${e.message}`));
}

function rupees(n) {
  return n * 100;
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
