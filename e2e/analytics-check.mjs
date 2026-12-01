// End-to-end check of analytics (M27): figures with definitions, charts, permissions per figure,
// the report builder (columns, class and date filters, refusal of anything outside the lists),
// saved reports, screens. Works on its own "qa…" records and removes them.
// Usage: SEED_PASSWORD=... node analytics-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("analytics");
const { check, RUN } = t;
const admin = await t.admin();
const accounts = await t.signIn("accounts@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  for (const s of (await admin.api("analytics/reports")).body?.saved ?? [])
    if (s.name.startsWith("qa")) await admin.del(`analytics/reports/${s.id}`);
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await teacher.api("analytics/centre")).status === 403, "A teacher saw analytics");
  const a = await t.student(admin, "=Nina");
  const centre = (await admin.api("analytics/centre")).body;
  check(
    centre?.figures?.every((f) => f.definition),
    "A figure without a definition",
  );
  const students = Number(centre?.figures?.find((f) => f.key === "students")?.value);
  check(students > 10, `Students: ${students}`);
  check(
    centre?.charts?.some((c) => c.key === "byClass" && c.points.length),
    "No class chart",
  );
  const forAccounts = (await accounts.api("analytics/centre")).body;
  check(
    forAccounts?.figures?.some((f) => f.key === "overdue"),
    "Accounts miss the dues",
  );
  check(
    !forAccounts?.charts?.some((c) => c.key === "funnel") &&
      !forAccounts?.figures?.some((f) => f.key === "leave"),
    "Accounts see figures they have no right to",
  );

  const builder = (await admin.api("analytics/reports")).body;
  check(builder?.datasets?.length >= 5, `Datasets: ${builder?.datasets?.length}`);
  const mine = (await accounts.api("analytics/reports")).body?.datasets.map((d) => d.key);
  check(mine?.includes("FEE_DUES") && !mine.includes("STAFF"), `Accounts datasets: ${mine}`);
  check(
    (await accounts.post("analytics/reports/run", { dataset: "STAFF" })).status === 400,
    "Accounts ran the staff report",
  );
  for (const bad of [
    { dataset: "STUDENTS", columns: ["name; drop table student"] },
    { dataset: "student" },
    { dataset: "STUDENTS", from: t.today, to: t.addDays(t.today, -1) },
    { dataset: "STAFF", sectionId: a.sectionId },
  ])
    check(
      (await admin.post("analytics/reports/run", bad)).status === 400,
      `Accepted ${JSON.stringify(bad)}`,
    );

  const run = await admin.post("analytics/reports/run", {
    dataset: "STUDENTS",
    columns: ["name", "class"],
    sectionId: a.sectionId,
  });
  check(
    run.body?.columns?.length === 2 &&
      run.body.rows.some((r) => r[0] === a.name) &&
      run.body.rows.every((r) => r[1] === "2 A" || r[1] === "Class 2 A"),
    `Run: ${run.status} ${JSON.stringify(run.body)?.slice(0, 200)}`,
  );
  for (const dataset of builder.datasets.map((d) => d.key)) {
    const r = await admin.post("analytics/reports/run", {
      dataset,
      from: t.addDays(t.today, -90),
      to: t.today,
    });
    check(r.status === 200, `${dataset}: ${r.status} ${JSON.stringify(r.body)?.slice(0, 200)}`);
  }
  const saved = await admin.post("analytics/reports", {
    name: `${RUN} class list`,
    dataset: "STUDENTS",
    columns: ["name"],
    sectionId: a.sectionId,
  });
  check(saved.status === 201, `Save: ${saved.status}`);
  check(
    (await admin.post("analytics/reports", { name: `${RUN} class list`, dataset: "STUDENTS" }))
      .status === 409,
    "Two reports with one name",
  );

  await t.open(admin, "/analytics", "admin-centre", "Analytics");
  await t.seen(admin.page.getByRole("heading", { name: "Students by class" }), "Chart missing");
  await admin.page.getByRole("button", { name: "Report builder" }).click();
  await admin.page.getByRole("button", { name: `${RUN} class list`, exact: true }).click();
  await admin.page.getByRole("button", { name: "Run report" }).click();
  await t.seen(admin.page.getByRole("cell", { name: a.name }), "Report not on screen");
  const download = admin.page.waitForEvent("download");
  await admin.page.getByRole("button", { name: "Download CSV" }).click();
  const csv = await (await (await download).createReadStream()).toArray();
  check(
    Buffer.concat(csv).toString("utf8").includes(a.name),
    "The CSV does not contain the student",
  );
  await t.fits(admin.page, "admin-report");
  await t.open(accounts, "/analytics", "accounts-phone", "Analytics");
});
