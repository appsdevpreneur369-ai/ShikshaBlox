// End-to-end check of safeguarding (M34): reporting by any staff member, who may and may not open a
// case, the chronology, referrals, named and emergency access, the policy acknowledgement, the
// protection of the student record, screens and permissions.
// A safeguarding record cannot be deleted by design, so this check keeps one clearly named test
// student ("Safeguarding Test Child", marked as having left) and adds a closed test case each time it runs.
// Usage: SEED_PASSWORD=... node safeguarding-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("safeguarding");
const { check, RUN } = t;
const admin = await t.admin();
const lead = await t.signIn("safeguarding@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");
const reception = await t.signIn("reception@greenfield.test");

const CHILD = "Safeguarding Test Child";
const open = [];

async function cleanup() {
  for (const id of open.splice(0))
    await lead.put(`safeguarding/cases/${id}`, { status: "CLOSED", reason: "Automated check" });
}

await t.run(cleanup, async () => {
  // Kept as a student who has left, so that class lists and fee plans do not count the record.
  let child = (
    await admin.api(`sis/students?status=ALL&q=${encodeURIComponent(CHILD)}`)
  ).body?.find((x) => x.name === CHILD);
  if (!child) {
    const sections = (await admin.api("lookup/sections")).body;
    const made = await admin.post("sis/students", {
      name: CHILD,
      gender: "OTHER",
      sectionId: sections[0].id,
    });
    child = { id: made.body.student.id };
    const gone = await admin.post(`sis/students/${child.id}/withdraw`, {
      date: t.today,
      reason: "Record kept for automated checks",
      alumni: false,
    });
    check(gone.status < 300, `Could not withdraw the test child: ${gone.status}`);
  }
  const home = (await teacher.api("safeguarding/home")).body;
  check(
    home?.contacts?.some((c) => c.duty === "LEAD"),
    "No safeguarding lead appointed",
  );
  const people = (await teacher.api("safeguarding/people")).body ?? [];
  const reporter = people.find((p) => p.name === "Anita Desai");

  const report = (extra = {}) => ({
    studentId: child.id,
    category: "NEGLECT",
    urgency: "URGENT",
    account: `${RUN} came to school without breakfast again`,
    ...extra,
  });
  check(
    (await teacher.post("safeguarding/concerns", report({ studentId: null }))).status === 400,
    "A concern about nobody",
  );
  const sent = await teacher.post("safeguarding/concerns", report());
  const mine = sent.body?.mine?.[0];
  check(sent.status === 201 && mine?.progress === "Received", `Report: ${sent.status}`);
  open.push(mine.id);

  // Nobody outside the team can open it, and "not allowed" looks like "not there".
  for (const [name, who] of [
    ["teacher", teacher],
    ["reception", reception],
    ["administrator", admin],
  ]) {
    check((await who.api(`safeguarding/cases/${mine.id}`)).status === 404, `${name} opened a case`);
    check(
      !(await who.api("safeguarding/cases")).body?.some((c) => c.id === mine.id),
      `${name} sees the case in a list`,
    );
  }
  const opened = await lead.api(`safeguarding/cases/${mine.id}`);
  check(opened.status === 200 && opened.body.account.includes(RUN), `Lead open: ${opened.status}`);
  check(
    (await teacher.post("safeguarding/team", { userId: reporter?.userId, duty: "LEAD" })).status ===
      403,
    "A teacher appointed themselves",
  );

  // Chronology, referral and status.
  await lead.put(`safeguarding/cases/${mine.id}`, { status: "OPEN", pocso: false });
  check(
    (
      await lead.post(`safeguarding/cases/${mine.id}/entries`, {
        kind: "REFERRAL",
        body: "x",
      })
    ).status === 400,
    "A referral to nobody",
  );
  await lead.post(`safeguarding/cases/${mine.id}/entries`, {
    kind: "REFERRAL",
    body: `${RUN} spoke to the committee`,
    agency: "Child Welfare Committee",
    reference: RUN,
  });
  const action = await lead.post(`safeguarding/cases/${mine.id}/entries`, {
    kind: "ACTION",
    body: `${RUN} call the guardian`,
    dueOn: t.today,
  });
  const task = action.body?.chronology?.find((e) => e.kind === "ACTION");
  const finished = await lead.post(`safeguarding/cases/${mine.id}/entries/${task?.id}/done`);
  check(!!finished.body?.chronology?.find((e) => e.id === task?.id)?.doneAt, "Action not done");
  check(
    (await lead.put(`safeguarding/cases/${mine.id}`, { status: "CLOSED" })).status === 400,
    "Closed without a reason",
  );

  // Named access for one teacher, then ended.
  await lead.post(`safeguarding/cases/${mine.id}/access`, {
    userId: reporter?.userId,
    reason: "Class teacher",
    days: 1,
  });
  const named = await teacher.api(`safeguarding/cases/${mine.id}`);
  check(named.status === 200 && named.body.team === false, `Named access: ${named.status}`);
  check(
    (await teacher.put(`safeguarding/cases/${mine.id}`, { status: "CLOSED", reason: "x" }))
      .status === 403,
    "A named reader closed the case",
  );
  await lead.del(`safeguarding/cases/${mine.id}/access/${reporter?.userId}`);
  check((await teacher.api(`safeguarding/cases/${mine.id}`)).status === 404, "Access did not end");

  // The head: numbers only, then recorded emergency access.
  const register = (await admin.api("safeguarding/register")).body;
  check(
    register?.some((r) => r.id === mine.id) && !JSON.stringify(register).includes(CHILD),
    "The register names the child",
  );
  check(
    (await admin.post(`safeguarding/cases/${mine.id}/emergency-access`, {})).status === 400,
    "Emergency access without a reason",
  );
  const glass = await admin.post(`safeguarding/cases/${mine.id}/emergency-access`, {
    reason: `${RUN} lead unreachable`,
  });
  check(glass.status === 200, `Emergency access: ${glass.status}`);
  const seen = (await lead.api(`safeguarding/cases/${mine.id}`)).body;
  check(
    seen.chronology.some((e) => e.kind === "ACCESS" && e.body.includes("Emergency access")),
    "The team cannot see the emergency access",
  );
  await lead.del(
    `safeguarding/cases/${mine.id}/access/${seen.access.find((a) => a.emergency)?.userId}`,
  );

  // A concern about the lead is hidden from the lead.
  const leadUser = people.find((p) => p.duty === "LEAD");
  const about = await teacher.post(
    "safeguarding/concerns",
    report({ aboutUserId: leadUser?.userId, account: `${RUN} about a colleague` }),
  );
  const hidden = about.body?.mine?.[0]?.id;
  check((await lead.api(`safeguarding/cases/${hidden}`)).status === 404, "The accused opened it");
  check(
    !(await admin.api("safeguarding/register")).body.every((r) => r.id !== hidden),
    "The head cannot see that it exists",
  );

  check(
    (await admin.del(`sis/students/${child.id}`)).status === 409,
    "A student with a safeguarding record was deleted",
  );

  // Policy.
  const policy = await lead.post("safeguarding/policy", {
    title: "Child protection policy",
    body: `Test text ${RUN}. Report every worry the same day.`,
  });
  const version = policy.body?.policy?.version;
  check(
    (await teacher.post("safeguarding/policy/acknowledge", { version: version - 1 })).status ===
      409,
    "Acknowledged an old version",
  );
  const ack = await teacher.post("safeguarding/policy/acknowledge", { version });
  check(ack.body?.policy?.acknowledged === true, "Acknowledgement not saved");
  check(
    (await reception.api("safeguarding/policy/acknowledgements")).status === 403,
    "Reception saw who has read the policy",
  );

  await t.open(teacher, "/safeguarding", "teacher-report", "Safeguarding");
  await t.open(lead, "/safeguarding", "lead-home", "Safeguarding");
  await lead.page.getByRole("button", { name: "My cases" }).click();
  await lead.page.getByText(mine.number).first().click();
  await t.seen(lead.page.getByRole("heading", { name: "Chronology" }), "Case not on screen");
  await t.fits(lead.page, "lead-case");
  await t.open(admin, "/safeguarding", "admin-home", "Safeguarding");
  await admin.page.getByRole("button", { name: "Team & policy" }).click();
  await t.seen(admin.page.getByRole("heading", { name: "Case register" }), "Register not shown");
  await t.fits(admin.page, "admin-office");
});
