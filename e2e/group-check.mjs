// End-to-end check of multi-campus (M30): invitation and consent, what the lead may see and when,
// policies with local notes, student transfers between two schools, leaving, screens and
// permissions. Uses the demo group (Greenfield leads, Greenfield North is a member) and restores
// it. Works on its own "qa…" students and removes them from both schools.
// Usage: SEED_PASSWORD=... node group-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("group");
const { check, RUN } = t;
const admin = await t.admin();
const north = await t.signIn("admin@greenfield-north.test", {
  viewport: { width: 1280, height: 900 },
});
const teacher = await t.signIn("teacher@greenfield.test");

const group = async (who) => (await who.api("group")).body;
const NORTH = "greenfield-north";

/** Puts the demo membership back: invited and joined, sharing numbers and attendance. */
async function restore() {
  await admin.post("group/invitations", { code: NORTH });
  const m = (await group(north)).memberships[0];
  if (m)
    await north.post(`group/memberships/${m.id}`, {
      accept: true,
      students: true,
      attendance: true,
      fees: false,
    });
}

async function cleanup() {
  for (const x of (await group(admin))?.transfers ?? [])
    if (x.status === "OFFERED" && x.studentName.startsWith("qa"))
      await admin.post(`group/transfers/${x.id}/withdraw`);
  await t.removeStudents(admin);
  await t.removeStudents(north);
  await restore();
}

await t.run(cleanup, async () => {
  check((await teacher.api("group")).status === 403, "A teacher opened the group");
  const home = await group(admin);
  const member = home?.members?.find((m) => m.status === "JOINED");
  check(!!home?.group && !!member, `Demo group: ${JSON.stringify(home?.members)}`);
  const theirs = await group(north);
  check(theirs?.entitled === false && !theirs.group, "The member sees leader controls");
  check((await north.post("group", { name: `${RUN}` })).status === 403, "Led without the add-on");
  check((await north.api("group/report")).status >= 403, "The member saw the totals");

  // Sharing decides what the lead sees.
  let report = (await admin.api("group/report")).body;
  let row = report?.find((r) => r.school.includes("North"));
  check(row?.students != null && row.collectedPaise == null, `Report: ${JSON.stringify(row)}`);
  const mid = theirs.memberships[0].id;
  await north.post(`group/memberships/${mid}`, { accept: true, fees: true });
  row = (await admin.api("group/report")).body.find((r) => r.school.includes("North"));
  check(row?.students == null && row.collectedPaise === 0, `After change: ${JSON.stringify(row)}`);

  // Policy.
  const published = await admin.post("group/policies", {
    title: `${RUN} Uniform`,
    body: "Plain white shirts.",
  });
  const policy = published.body.policies.find((p) => p.title === `${RUN} Uniform`);
  const adopted = await north.post(`group/policies/${policy.id}/adopt`, {
    note: `${RUN} sweaters in winter`,
  });
  check(
    adopted.body?.policies?.find((p) => p.id === policy.id)?.adoptedVersion === 1,
    `Adopt: ${adopted.status}`,
  );
  await admin.put(`group/policies/${policy.id}`, { body: "White or blue shirts." });
  const newer = (await group(north)).policies.find((p) => p.id === policy.id);
  check(newer.version === 2 && newer.adoptedVersion === 1, "Version not tracked");
  check(
    (await north.put(`group/policies/${policy.id}`, { body: "x" })).status >= 403,
    "A member rewrote the group policy",
  );

  // Transfer.
  const a = await t.student(admin, "Quin", { parent: true });
  const campus = (await group(admin)).campuses.find((c) => c.name.includes("North"));
  check(
    (
      await admin.post("group/transfers", {
        studentId: a.id,
        toOrganization: "00000000-0000-0000-0000-000000000000",
      })
    ).status === 404,
    "Offered outside the group",
  );
  const offered = await admin.post("group/transfers", {
    studentId: a.id,
    toOrganization: campus.organizationId,
  });
  const offer = offered.body?.transfers?.find((x) => x.studentName === a.name);
  check(offered.status === 201 && offer?.status === "OFFERED", `Offer: ${offered.status}`);
  check(
    (
      await admin.post("group/transfers", {
        studentId: a.id,
        toOrganization: campus.organizationId,
      })
    ).status === 409,
    "Offered twice",
  );
  check(
    (await admin.post(`group/transfers/${offer.id}/respond`, { accept: true })).status === 409,
    "The sender accepted its own offer",
  );
  const incoming = (await group(north)).transfers.find((x) => x.id === offer.id);
  check(incoming?.incoming && incoming.details.guardians[0].phone, "Offer not received");
  check(
    (await north.api(`sis/students/${a.id}`)).status === 404,
    "The other school can open the record",
  );
  check(
    (await north.post(`group/transfers/${offer.id}/respond`, { accept: true })).status === 400,
    "Accepted without a class",
  );

  await t.open(north, "/group", "north-group", "Group of schools");
  await north.page.getByRole("button", { name: "Transfers" }).click();
  await north.page.getByRole("button", { name: `Accept ${a.name}` }).click();
  await north.page.getByLabel("Into which class").selectOption({ index: 1 });
  await north.page.getByRole("button", { name: "Admit the student" }).click();
  await t.seen(north.page.getByText("Accepted", { exact: true }), "Acceptance not shown");
  await t.fits(north.page, "north-accepted");
  const arrived = (await north.api(`sis/students?status=ALL&q=${RUN}`)).body ?? [];
  check(
    arrived.some((s) => s.name === a.name),
    "The student was not admitted",
  );
  const gone = (await admin.api(`sis/students/${a.id}`)).body?.student;
  check(gone?.status === "WITHDRAWN", `Sender status: ${gone?.status}`);
  const after = (await group(north)).transfers.find((x) => x.id === offer.id);
  check(after.details == null, "Details stay open after the answer");

  await t.open(admin, "/group", "lead-group", "Group of schools");
  await admin.page.getByRole("button", { name: "Shared totals" }).click();
  await t.seen(admin.page.getByText("Not shared"), "Totals not shown");
  await t.fits(admin.page, "lead-report");

  // Leaving ends everything.
  await north.post(`group/memberships/${mid}`, { accept: false });
  const left = await group(admin);
  check(!left.members.some((m) => m.school.includes("North")), "Still listed after leaving");
  check(
    !(await admin.api("group/report")).body.some((r) => r.school.includes("North")),
    "Totals after leaving",
  );
  check((await group(north)).policies.length === 0, "Policies still visible after leaving");
  check(
    (await admin.post("group/invitations", { code: `${RUN}-nobody` })).status === 200,
    "An unknown code gave itself away",
  );
});
