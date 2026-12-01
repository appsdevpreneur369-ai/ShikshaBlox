// End-to-end check of trips and excursions (M35): proposal, risk assessment, approval, who may open
// a trip, invitations, the parent's permission slip, charging fees, the medical pack, headcounts,
// the log, screens and permissions. Works on its own "qa…" records and cancels its trips.
// Usage: SEED_PASSWORD=... node trips-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("trips");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const reception = await t.signIn("reception@greenfield.test");

async function cleanup() {
  for (const trip of (await admin.api("trips")).body?.trips ?? []) {
    if (trip.title.startsWith("qa") && !["CANCELLED", "COMPLETED"].includes(trip.status))
      await admin.post(`trips/${trip.id}/close`, { cancelled: true, note: "Automated check" });
  }
  // A student with fee charges but no receipts can still be removed.
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await reception.api("trips")).status === 403, "Reception saw trips");
  const a = await t.student(admin, "Esha", { parent: true });
  const b = await t.student(admin, "Farah");
  const day = t.addDays(t.today, 10);
  const input = {
    title: `${RUN} Museum`,
    destination: "Sample Museum",
    startsAt: `${day}T09:00`,
    endsAt: `${day}T14:00`,
    feePaise: 15000,
  };
  check(
    (await teacher.post("trips", { ...input, endsAt: `${day}T08:00` })).status === 400,
    "A trip that returns before it leaves",
  );
  const made = await teacher.post("trips", input);
  const id = made.body?.trip?.id;
  check(made.status === 201 && made.body.trip.status === "PROPOSED", `Propose: ${made.status}`);
  check((await teacher.post(`trips/${id}/approve`)).status === 403, "A teacher approved");
  check((await admin.post(`trips/${id}/approve`)).status === 409, "Approved without risks");
  await teacher.post(`trips/${id}/risks`, {
    hazard: `${RUN} traffic`,
    level: "MEDIUM",
    control: "Adults at both ends",
  });
  check((await admin.post(`trips/${id}/approve`)).status === 409, "Approved without a phone");
  await teacher.put(`trips/${id}`, { ...input, emergencyPhone: "+91 90000 11111" });
  await teacher.post(`trips/${id}/students`, { studentId: a.id });
  await teacher.post(`trips/${id}/students`, { studentId: b.id });
  check(
    (
      await teacher.post(`trips/${id}/students/${a.id}/consent`, {
        given: true,
        signedName: "x",
      })
    ).status === 409,
    "Consent before approval",
  );
  const approved = await admin.post(`trips/${id}/approve`);
  check(approved.body?.trip?.status === "APPROVED", `Approve: ${approved.status}`);

  const parent = await t.parent(admin, a.guardianId);
  const slips = (await parent.call("x/trips")).body?.data ?? [];
  check(
    slips.some((s) => s.id === id && s.open),
    "The slip is not shown to the parent",
  );
  check(!JSON.stringify(slips).includes("Farah"), "Another child on the parent's slip");
  check(
    (await parent.call("x/trips/agree", { tripId: id, studentId: b.id, signedName: "x" }))
      .status === 404,
    "Signed for someone else's child",
  );
  check(
    (await parent.call("x/trips/agree", { tripId: id, studentId: a.id })).status === 400,
    "Signed without a name",
  );
  await parent.home("parent-trips");
  const slip = parent.page.getByRole("form", { name: `Permission slip for ${RUN} Museum` });
  await slip.getByLabel(/Medical or other information/).fill(`${RUN} carries an inhaler`);
  await slip.getByLabel("Type your full name to sign").fill(`${RUN} Mother`);
  await slip.getByRole("button", { name: "I give permission" }).click();
  await t.seen(parent.page.getByText("You gave permission."), "Consent not confirmed on screen");

  check(
    (await teacher.post(`trips/${id}/headcounts`, { label: "Bus", present: [b.id] })).status ===
      409,
    "A child without consent was counted",
  );
  const count = await teacher.post(`trips/${id}/headcounts`, { label: `${RUN} Bus`, present: [] });
  check(count.body?.checks?.[0]?.missing === a.name, `Headcount: ${count.status}`);
  const pack = await teacher.api(`trips/${id}/pack`);
  const text = JSON.stringify(pack.body);
  check(
    pack.body?.students?.length === 1 && text.includes("inhaler") && text.includes(`${RUN} Mother`),
    `Pack: ${pack.status} ${text.slice(0, 200)}`,
  );

  const heads = (await admin.api("fees/overview")).body?.heads?.filter((h) => h.active) ?? [];
  check(
    (await teacher.post(`trips/${id}/bill`, { headId: heads[0]?.id })).status === 403,
    "Billed",
  );
  const billed = await admin.post(`trips/${id}/bill`, { headId: heads[0]?.id });
  check(
    billed.body?.students?.find((s) => s.studentId === a.id)?.billed === true &&
      billed.body.students.find((s) => s.studentId === b.id).billed === false,
    `Billing: ${billed.status} ${JSON.stringify(billed.body)?.slice(0, 200)}`,
  );
  check((await teacher.del(`trips/${id}/students/${a.id}`)).status === 409, "Removed after charge");
  check(
    (await teacher.post(`trips/${id}/close`, { cancelled: false })).status === 409,
    "Completed before it started",
  );
  await teacher.post(`trips/${id}/log`, { note: `${RUN} all well`, incident: false });

  // A new time needs approval and consent again.
  const moved = await teacher.put(`trips/${id}`, {
    ...input,
    emergencyPhone: "+91 90000 11111",
    startsAt: `${day}T10:00`,
  });
  check(
    moved.body?.trip?.status === "PROPOSED" &&
      moved.body.students.every((s) => s.consent === "PENDING"),
    "A changed trip kept its approval or consent",
  );
  await admin.post(`trips/${id}/approve`);

  await t.open(teacher, "/trips", "teacher-trips", "Trips and excursions");
  await teacher.page.getByText(`${RUN} Museum`).first().click();
  await t.seen(teacher.page.getByRole("heading", { name: "Risk assessment" }), "Trip not shown");
  await t.fits(teacher.page, "teacher-trip");
  await teacher.page.goto(`${t.studio}/print/trip-pack?id=${id}`);
  await t.seen(teacher.page.getByText("Confidential"), "Pack page");
  await t.fits(teacher.page, "trip-pack");
});
