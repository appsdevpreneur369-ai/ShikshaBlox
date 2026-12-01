// End-to-end check of facilities (M41): repair requests with due times, progress and closing,
// bookings without double use and with approval, inspections with certificates, screens and
// permissions. Requests and inspection records are kept by design; the check closes its requests,
// cancels its bookings and switches off its spaces and inspections ("qa…").
// Usage: SEED_PASSWORD=... node facilities-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("facilities");
const { check, RUN } = t;
const admin = await t.admin();
const manager = await t.signIn("facilities@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  const home = (await manager.api("facilities")).body;
  const work = (await manager.api("facilities/work")).body;
  for (const b of home?.bookings ?? [])
    if (b.purpose.startsWith("qa")) await manager.post(`facilities/bookings/${b.id}/cancel`);
  for (const x of work?.tickets ?? [])
    if (x.title.startsWith("qa") && !["RESOLVED", "CANCELLED"].includes(x.status))
      await manager.put(`facilities/requests/${x.id}`, {
        status: "CANCELLED",
        note: "Automated check",
      });
  for (const s of home?.spaces ?? [])
    if (s.name.startsWith("qa") && s.active)
      await manager.put(`facilities/spaces/${s.id}`, { ...s, active: false });
  for (const c of work?.checks ?? [])
    if (c.title.startsWith("qa") && c.active)
      await manager.put(`facilities/inspections/${c.id}`, { ...c, active: false });
}

await t.run(cleanup, async () => {
  check((await teacher.api("facilities/work")).status === 403, "A teacher saw the work list");
  const reported = await teacher.post("facilities/requests", {
    title: `${RUN} broken window`,
    location: "Room 4",
    category: "CIVIL",
    priority: "URGENT",
  });
  const mine = reported.body?.mine?.find((x) => x.title === `${RUN} broken window`);
  const hours = (new Date(mine?.dueAt) - Date.now()) / 3600e3;
  check(reported.status === 201 && hours > 3 && hours <= 4, `Report: ${reported.status}`);
  check(
    (await manager.put(`facilities/requests/${mine.id}`, { status: "RESOLVED" })).status === 400,
    "Closed without saying what was done",
  );
  await manager.put(`facilities/requests/${mine.id}`, {
    status: "IN_PROGRESS",
    assignee: "Caretaker",
  });
  const fixed = await manager.put(`facilities/requests/${mine.id}`, {
    status: "RESOLVED",
    costPaise: 45000,
    note: `${RUN} glass replaced`,
  });
  check(fixed.body?.tickets?.find((x) => x.id === mine.id)?.status === "RESOLVED", "Not resolved");
  check(
    (await manager.put(`facilities/requests/${mine.id}`, { status: "OPEN" })).status === 409,
    "Reopened a closed request",
  );

  const spaces = await manager.post("facilities/spaces", {
    name: `${RUN} Hall`,
    kind: "HALL",
    capacity: 100,
    needsApproval: true,
  });
  const hall = spaces.body?.spaces?.find((s) => s.name === `${RUN} Hall`);
  const day = t.addDays(t.today, 3);
  const booking = (from, to, extra = {}) => ({
    spaceId: hall.id,
    startsAt: `${day}T${from}`,
    endsAt: `${day}T${to}`,
    purpose: `${RUN} rehearsal`,
    ...extra,
  });
  check(
    (await teacher.post("facilities/bookings", booking("10:00", "09:00"))).status === 400,
    "Ends before it starts",
  );
  check(
    (await teacher.post("facilities/bookings", booking("10:00", "11:00", { attendees: 200 })))
      .status === 409,
    "Over capacity",
  );
  const asked = await teacher.post("facilities/bookings", booking("10:00", "11:00"));
  const b = asked.body?.bookings?.find((x) => x.purpose === `${RUN} rehearsal`);
  check(b?.status === "REQUESTED" && b.mine, `Booking: ${asked.status} ${JSON.stringify(b)}`);
  check(
    (await admin.post("facilities/bookings", booking("10:30", "11:30"))).status === 409,
    "Double booked",
  );
  check(
    (await admin.post("facilities/bookings", booking("11:00", "12:00", { purpose: `${RUN} next` })))
      .status === 201,
    "A back-to-back booking was refused",
  );
  check(
    (await teacher.post(`facilities/bookings/${b.id}/approve`)).status === 403,
    "Approved own booking",
  );
  const ok = await manager.post(`facilities/bookings/${b.id}/approve`);
  check(ok.body?.bookings?.find((x) => x.id === b.id)?.status === "APPROVED", "Not approved");

  const planned = await manager.post("facilities/inspections", {
    title: `${RUN} Extinguishers`,
    kind: "FIRE",
    statutory: true,
    everyDays: 180,
    nextDue: t.today,
  });
  const c = planned.body?.checks?.find((x) => x.title === `${RUN} Extinguishers`);
  check(c?.due === true, "Not shown as due");
  const failed = await manager.post(`facilities/inspections/${c.id}/records`, {
    result: "FAIL",
    note: "Two empty",
  });
  check(failed.body?.check?.nextDue === t.today, "A failed inspection moved on");
  const passed = await manager.post(`facilities/inspections/${c.id}/records`, {
    result: "PASS",
    note: "Refilled",
    certificateNo: RUN,
    certificateExpires: t.addDays(t.today, 10),
  });
  check(
    passed.body?.check?.nextDue === t.addDays(t.today, 180) && passed.body.check.expiring,
    `Inspection: ${passed.status}`,
  );

  await t.open(teacher, "/facilities", "teacher-report", "Facilities");
  await teacher.page.getByRole("button", { name: "Book a space" }).click();
  await t.seen(teacher.page.getByText(`${RUN} Hall · ${RUN} rehearsal`), "Booking not shown");
  await t.fits(teacher.page, "teacher-book");
  await t.open(manager, "/facilities", "manager-work", "Facilities");
  await t.seen(manager.page.getByText(`${RUN} glass replaced`), "Work note not shown");
  await manager.page.getByRole("button", { name: "Inspections" }).click();
  await t.seen(manager.page.getByText(`${RUN} Extinguishers`), "Inspection not shown");
  await t.fits(manager.page, "manager-inspections");
});
