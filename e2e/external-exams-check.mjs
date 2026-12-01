// End-to-end check of external exam entries (M45) on staging: the seeded sample entry, a new CBSE
// List of Candidates (validation, subjects, candidates, eligibility, entry file), roll numbers and
// results import with analysis, what the demo parent sees before and after results are shown, the
// Studio screens on a phone, and permissions. Removes what it created.
// Usage: SEED_PASSWORD=... node external-exams-check.mjs <site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "external-exams-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node external-exams-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const browser = await chromium.launch();

async function signIn(ctx, email) {
  const p = await ctx.newPage();
  await p.goto(`${studio}/login`);
  await p.getByLabel("Email").fill(email);
  await p.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
  await p.getByRole("button", { name: "Sign in" }).click();
  await p.waitForURL(/dashboard/, { timeout: 30000 });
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
  return { ctx, page: p, api };
}

const cell = await signIn(
  await browser.newContext({ ...devices["Galaxy S8"] }),
  "exams@greenfield.test",
);

// Removes entries left by this or an interrupted run (imports must be cleared before deleting).
async function cleanup() {
  for (const s of (await cell.api("external-exams")).body ?? []) {
    if (!s.title.startsWith("qa")) continue;
    await cell.api(`external-exams/${s.id}/status`, { method: "POST", data: { status: "OPEN" } });
    await cell.api(`external-exams/${s.id}/imports`, { method: "DELETE" });
    const d = await cell.api(`external-exams/${s.id}`, { method: "DELETE" });
    if (d.status !== 204) problems.push(`Cleanup of ${s.title}: ${d.status}`);
  }
}
await cleanup();

try {
  const seeded = (await cell.api("external-exams")).body?.find((s) => s.title.includes("Olympiad"));
  if (!seeded || seeded.candidates < 3)
    problems.push(`Seeded entry: ${seeded?.candidates} candidates`);
  const grades = (await cell.api("external-exams/grades")).body ?? [];
  if (!grades.includes("Class 1")) problems.push(`Classes: ${grades}`);

  // Validation.
  const base = {
    board: "CBSE",
    kind: "LOC",
    title: `${RUN} List of Candidates`,
    grades: ["Class 1"],
    feePaise: 150000,
    deadline: "2099-01-31",
    minSubjects: 2,
    maxSubjects: 3,
  };
  const badClass = await cell.api("external-exams", {
    method: "POST",
    data: { ...base, grades: ["Class 99"] },
  });
  if (badClass.status !== 400) problems.push(`Unknown class returned ${badClass.status}`);
  const badRange = await cell.api("external-exams", {
    method: "POST",
    data: { ...base, minSubjects: 4, maxSubjects: 2 },
  });
  if (badRange.status !== 400) problems.push(`Bad subject range returned ${badRange.status}`);

  const made = await cell.api("external-exams", { method: "POST", data: base });
  if (made.status !== 201)
    throw new Error(`Create entry: ${made.status} ${JSON.stringify(made.body)?.slice(0, 200)}`);
  const id = made.body.id;

  // Subjects: a bad line must add nothing.
  const bad = await cell.api(`external-exams/${id}/subjects`, {
    method: "POST",
    data: { lines: ["999, Ghost", "nonsense"] },
  });
  if (bad.status !== 400) problems.push(`Bad subject line returned ${bad.status}`);
  const after = (await cell.api("external-exams")).body?.find((s) => s.id === id);
  if (after?.subjects?.length !== 0)
    problems.push(`A bad line left ${after?.subjects?.length} subject(s) behind`);
  const subs = await cell.api(`external-exams/${id}/subjects`, {
    method: "POST",
    data: { lines: ["184, English *", "041, Mathematics", "086, Science"] },
  });
  const code = Object.fromEntries((subs.body?.subjects ?? []).map((s) => [s.code, s.id]));
  if (Object.keys(code).length !== 3) problems.push(`Subjects added: ${Object.keys(code)}`);

  // Candidates and eligibility.
  const built = (await cell.api(`external-exams/${id}/build`, { method: "POST" })).body ?? [];
  const aarav = built.find((c) => c.name === "Aarav Sharma");
  if (!aarav) throw new Error(`Aarav is not a candidate (${built.length} built)`);
  for (const want of ["Exam fee not paid", "Choose 2–3 subjects (now 1)"])
    if (!aarav.problems.includes(want))
      problems.push(`Missing problem "${want}": ${aarav.problems.join("; ")}`);
  const again = (await cell.api(`external-exams/${id}/build`, { method: "POST" })).body ?? [];
  if (again.length !== built.length)
    problems.push(`Building twice changed the list: ${built.length} -> ${again.length}`);

  const saved = await cell.api(`external-exams/candidates/${aarav.id}`, {
    method: "PUT",
    data: {
      subjectIds: [code["184"], code["041"]],
      category: "GENERAL",
      cwsn: "Extra time, scribe",
      feePaid: true,
      receiptNo: `${RUN}-R1`,
      excluded: false,
    },
  });
  const left = (saved.body?.problems ?? []).filter((p) => /fee|subjects|compulsory/i.test(p));
  if (saved.status !== 200 || left.length)
    problems.push(`Candidate save: ${saved.status} ${left.join("; ")}`);
  const foreign = await cell.api(`external-exams/candidates/${aarav.id}`, {
    method: "PUT",
    data: { subjectIds: [seeded?.subjects?.[0]?.id] },
  });
  if (foreign.status !== 400) problems.push(`Another entry's subject returned ${foreign.status}`);
  // The rejected change must not have touched the candidate.
  const other = built.find((c) => c.id !== aarav.id);
  if (other)
    await cell.api(`external-exams/candidates/${other.id}`, {
      method: "PUT",
      data: { excluded: true },
    });

  const csv = await cell.api(`external-exams/${id}/entry.csv`);
  const text = typeof csv.body === "string" ? csv.body : "";
  if (!csv.headers["content-type"]?.includes("text/csv"))
    problems.push(`Entry file type: ${csv.headers["content-type"]}`);
  for (const want of [
    "Candidate name",
    "AARAV SHARMA",
    "184 041",
    '"Extra time, scribe"',
    `${RUN}-R1`,
  ])
    if (!text.includes(want)) problems.push(`Entry file lacks ${want}`);
  if (other && text.includes(other.admissionNo + ","))
    problems.push("Entry file includes a candidate who is not appearing");

  // Roll numbers and results.
  const roll = `${RUN}01`;
  const rolls = (
    await cell.api(`external-exams/${id}/rolls`, {
      method: "POST",
      data: { csv: `admission no, roll no\n${aarav.admissionNo}, ${roll}\nNOPE-1, 5` },
    })
  ).body;
  if (rolls?.updated !== 1 || rolls?.errors?.length !== 1)
    problems.push(`Roll import: ${JSON.stringify(rolls)}`);
  if ((await cell.api(`external-exams/${id}`, { method: "DELETE" })).status !== 409)
    problems.push("Entry with roll numbers could be deleted");
  const res = (
    await cell.api(`external-exams/${id}/results`, {
      method: "POST",
      data: {
        csv: `${roll},184,88,A2\n${roll},041,91,A1\n${roll},RESULT,,PASS\n${roll},086,abc\nUNKNOWN,184,10`,
      },
    })
  ).body;
  if (res?.updated !== 1 || res?.errors?.length !== 2)
    problems.push(`Result import: ${JSON.stringify(res)}`);
  const an = (await cell.api(`external-exams/${id}/analysis`)).body;
  if (an?.appeared !== 1 || an?.passed !== 1 || an?.subjects?.length !== 2)
    problems.push(`Analysis: ${JSON.stringify(an)}`);

  // Parent view: roll number before publishing, marks only after.
  await cell.api(`external-exams/${id}/status`, { method: "POST", data: { status: "SUBMITTED" } });
  const parent = await browser.newContext({ ...devices["Galaxy S8"] });
  const login = await parent.request.post(`${site}/api/portal/login`, {
    headers: { "X-Portal": "1" },
    data: { phone: "+91 90000 50001", pin: "2468" },
  });
  const mine = async () => {
    const r = await parent.request.get(`${site}/api/portal/board-exams`);
    const kids = r.ok() ? await r.json() : [];
    return kids
      .find((k) => k.name === "Aarav Sharma")
      ?.entries?.find((e) => e.title.startsWith(RUN));
  };
  if (!login.ok()) problems.push(`Demo parent sign-in: ${login.status()}`);
  else {
    const before = await mine();
    if (before?.rollNo !== roll) problems.push(`Parent roll number: ${before?.rollNo}`);
    if (before?.result || Object.keys(before?.results ?? {}).length)
      problems.push("Parent saw results before they were shown");
    await cell.api(`external-exams/${id}/status`, { method: "POST", data: { status: "RESULTS" } });
    const shown = await mine();
    if (shown?.result !== "PASS" || shown?.results?.["184"] !== "88 A2")
      problems.push(`Parent results: ${JSON.stringify(shown)}`);
    if ((await cell.api(`external-exams/${id}/imports`, { method: "DELETE" })).status !== 409)
      problems.push("Published results could be removed");
    const pp = await parent.newPage();
    await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
    const sec = pp.getByRole("region", { name: "Board & external exams" });
    await sec
      .waitFor({ timeout: 15000 })
      .catch(() => problems.push("Portal has no board exams section"));
    const t = (await sec.textContent().catch(() => "")) ?? "";
    for (const w of [RUN, `Roll number ${roll}`, "88 A2"])
      if (!t.includes(w)) problems.push(`Portal section lacks "${w}"`);
    const ow = await pp.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    if (ow > 1) problems.push(`Portal scrolls sideways by ${ow}px`);
    await sec.screenshot({ path: `${out}/portal.png` }).catch(() => {});
  }

  // Studio screens on a phone.
  const p = cell.page;
  await p.goto(`${studio}/external-exams`, { waitUntil: "networkidle" });
  await p.getByText(`${RUN} List of Candidates`).click();
  await p.getByRole("button", { name: "Edit Aarav Sharma" }).click({ timeout: 15000 });
  await p.getByLabel("Fee receipt no").fill(`${RUN}-R2`);
  await p.getByRole("button", { name: "Save candidate" }).click();
  await p
    .getByText("Saved", { exact: true })
    .waitFor({ timeout: 10000 })
    .catch(() => problems.push("Saving a candidate on screen showed no confirmation"));
  const onScreen = (await cell.api(`external-exams/${id}/candidates`)).body?.find(
    (c) => c.id === aarav.id,
  );
  if (onScreen?.receiptNo !== `${RUN}-R2` || onScreen?.cwsn !== "Extra time, scribe")
    problems.push(
      `Screen save changed the wrong fields: ${JSON.stringify(onScreen)?.slice(0, 200)}`,
    );
  for (const tab of [/^Candidates/, /^Subjects/, /^Roll numbers & results/]) {
    await p.getByRole("button", { name: tab }).click();
    await p.waitForTimeout(1200);
    if (await p.getByText(/Something went wrong|You do not have permission/).count())
      problems.push(`Tab ${tab} shows an error`);
    const ow = await p.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    if (ow > 1) problems.push(`Tab ${tab} scrolls sideways by ${ow}px`);
    await p.screenshot({
      path: `${out}/${String(tab).replace(/\W+/g, "-").toLowerCase()}.png`,
      fullPage: true,
    });
  }
  await p.getByRole("button", { name: "Edit details" }).click();
  await p
    .getByLabel("Class 1", { exact: true })
    .waitFor({ timeout: 10000 })
    .catch(() => problems.push("Edit form has no class list"));
  await p.screenshot({ path: `${out}/edit-entry.png`, fullPage: true });

  // Permissions.
  for (const email of ["teacher@greenfield.test", "reception@greenfield.test"]) {
    const u = await signIn(await browser.newContext(), email);
    const r = await u.api("external-exams");
    if (r.status !== 403) problems.push(`${email} could open board entries (${r.status})`);
  }
  const anon = await browser.newContext();
  const noAuth = await anon.request.get(`${site}/api/portal/board-exams`);
  if (noAuth.status() !== 401)
    problems.push(`Signed-out portal request returned ${noAuth.status()}`);
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  await cleanup();
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
