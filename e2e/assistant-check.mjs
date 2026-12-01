// End-to-end check of drafting help (M28): drafts from one's own points, report comments with the
// evidence shown, approval by the writer only, the school's switch and monthly limit, screens and
// permissions. No outside service is called. The settings are put back afterwards.
// Usage: SEED_PASSWORD=... node assistant-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("assistant");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const nurse = await t.signIn("nurse@greenfield.test");
let before = null;

async function cleanup() {
  if (before) await admin.put("assistant/settings", before);
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await nurse.api("assistant")).status === 403, "The nurse used drafting help");
  const home = (await admin.api("assistant")).body;
  before = home?.settings;
  check(home?.tasks?.length === 4 && /test writer/.test(home.provider), `Home: ${home?.provider}`);
  check(
    (await teacher.put("assistant/settings", { enabled: true, monthlyLimit: 5 })).status === 403,
    "A teacher changed the settings",
  );
  check(
    (await teacher.post("assistant/drafts", { task: "NOTICE", points: " " })).status === 400,
    "A notice from nothing",
  );
  check(
    (await teacher.post("assistant/drafts", { task: "EXAM_PAPER", points: "x" })).status === 400,
    "An unknown task",
  );
  const asked = await teacher.post("assistant/drafts", {
    task: "NOTICE",
    points: `${RUN} sports day moves to Monday`,
    tone: "FORMAL",
  });
  const draft = asked.body?.mine?.[0];
  check(
    asked.status === 201 && draft.draft.includes("sports day moves to Monday"),
    `Draft: ${asked.status}`,
  );
  check(
    (await admin.post(`assistant/drafts/${draft.id}`, { approve: true, text: "x" })).status === 409,
    "Someone else approved the draft",
  );
  check(
    !(await admin.api("assistant")).body.mine.some((d) => d.id === draft.id),
    "Another person's draft is listed",
  );
  check(
    (await teacher.post(`assistant/drafts/${draft.id}`, { approve: true, text: " " })).status ===
      400,
    "Approved empty text",
  );

  const a = await t.student(admin, "Rhea", { parent: true });
  const comment = await teacher.post("assistant/drafts", {
    task: "REPORT_COMMENT",
    studentId: a.id,
    points: "reads with confidence",
  });
  const c = comment.body?.mine?.[0];
  check(
    comment.status === 201 && c.draft.startsWith(a.name.split(" ")[0]),
    `Comment: ${comment.status} ${JSON.stringify(comment.body)?.slice(0, 200)}`,
  );
  check(!c.draft.includes("+91") && !c.draft.includes("Mother"), "Family details in the draft");
  check(
    (await teacher.post("assistant/drafts", { task: "REPORT_COMMENT", studentId: a.id })).status ===
      409,
    "A comment with nothing recorded and no points",
  );

  const used = (await admin.api("assistant")).body.usedThisMonth;
  await admin.put("assistant/settings", { enabled: true, monthlyLimit: used });
  const over = await teacher.post("assistant/drafts", { task: "NOTICE", points: "x" });
  check(over.status === 409 && /limit/.test(over.body?.detail ?? ""), `Limit: ${over.status}`);
  await admin.put("assistant/settings", { enabled: false, monthlyLimit: 1000 });
  check(
    (await teacher.post("assistant/drafts", { task: "NOTICE", points: "x" })).status === 409,
    "Drafted while switched off",
  );
  await admin.put("assistant/settings", { enabled: true, monthlyLimit: 1000 });

  await t.open(teacher, "/assistant", "teacher-assistant", "Drafting help");
  await teacher.page.getByLabel("Your points, one per line").fill(`${RUN} library closes early`);
  await teacher.page.getByRole("button", { name: "Write a draft" }).click();
  const box = teacher.page.getByLabel("Draft: Notice to families").first();
  await t.seen(box, "No draft on screen");
  await box.fill(`${RUN} Final wording`);
  await teacher.page.getByRole("button", { name: "Approve this wording" }).first().click();
  await t.seen(teacher.page.getByText(`${RUN} Final wording`), "Approval not shown");
  await t.fits(teacher.page, "teacher-approved");
});
