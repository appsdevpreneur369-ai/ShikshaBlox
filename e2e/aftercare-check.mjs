// End-to-end check of after-school care (M36): programmes, eligibility, places and waiting list,
// the lottery, the parent's booking, check-in and collection, charges, screens and permissions.
// Works on its own "qa…" records. Programmes with a register or charges are kept by design; the
// check marks them as not running.
// Usage: SEED_PASSWORD=... node aftercare-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("aftercare");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const nurse = await t.signIn("nurse@greenfield.test");

const base = {
  kind: "ACTIVITY",
  capacity: 1,
  allocation: "FIRST_COME",
  feeBasis: "TERM",
  feePaise: 100000,
  bookingCloses: t.addDays(t.today, 5),
};

async function cleanup() {
  for (const p of (await admin.api("aftercare")).body?.programs ?? []) {
    if (!p.name.startsWith("qa") || !p.active) continue;
    await admin.put(`aftercare/programs/${p.id}`, {
      ...p,
      active: false,
    });
  }
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await nurse.api("aftercare")).status === 403, "The nurse saw after-school care");
  check(
    (await teacher.post("aftercare/programs", { ...base, name: `${RUN} X` })).status === 403,
    "A teacher added a programme",
  );
  const a = await t.student(admin, "Gita", { parent: true });
  const b = await t.student(admin, "Hema");
  check(
    (
      await admin.post("aftercare/programs", {
        ...base,
        name: `${RUN} Bad`,
        feeBasis: "HOUR",
      })
    ).status === 400,
    "Hourly charging for an activity",
  );
  const art = (
    await admin.post("aftercare/programs", { ...base, name: `${RUN} Art`, grades: "Class 2" })
  ).body?.program;
  const older = (
    await admin.post("aftercare/programs", { ...base, name: `${RUN} Seniors`, grades: "Class 5" })
  ).body?.program;
  const care = (
    await admin.post("aftercare/programs", {
      ...base,
      name: `${RUN} Care`,
      kind: "DAYCARE",
      capacity: 5,
      feeBasis: "HOUR",
      feePaise: 10000,
    })
  ).body?.program;
  check(art && older && care, "Programmes not created");
  check(
    (await admin.post(`aftercare/programs/${older.id}/bookings`, { studentId: a.id })).status ===
      409,
    "Booked outside the eligible classes",
  );
  await admin.post(`aftercare/programs/${art.id}/bookings`, { studentId: b.id });

  const parent = await t.parent(admin, a.guardianId);
  const view = (await parent.call("x/aftercare")).body?.data?.[0];
  check(
    view?.programs?.some((p) => p.id === art.id),
    "The programme is not offered",
  );
  check(!view?.programs?.some((p) => p.id === older.id), "An ineligible programme is offered");
  const booked = await parent.call("x/aftercare/book", { studentId: a.id, programId: art.id });
  check(
    booked.body?.data?.[0]?.programs?.find((p) => p.id === art.id)?.status === "WAITING",
    `Book: ${booked.status}`,
  );
  check(
    (await parent.call("x/aftercare/book", { studentId: b.id, programId: care.id })).status === 404,
    "Booked someone else's child",
  );
  const removed = await admin.del(`aftercare/programs/${art.id}/bookings/${b.id}`);
  check(
    removed.body?.places?.find((x) => x.studentId === a.id)?.status === "BOOKED",
    "The waiting child did not get the place",
  );

  // Lottery.
  const draw = (
    await admin.post("aftercare/programs", {
      ...base,
      name: `${RUN} Draw`,
      allocation: "LOTTERY",
    })
  ).body?.program;
  await admin.post(`aftercare/programs/${draw.id}/bookings`, { studentId: a.id });
  await admin.post(`aftercare/programs/${draw.id}/bookings`, { studentId: b.id });
  check(
    (await admin.post(`aftercare/programs/${draw.id}/draw`)).status === 409,
    "Drawn while booking is open",
  );
  await admin.put(`aftercare/programs/${draw.id}`, {
    ...draw,
    bookingOpens: t.addDays(t.today, -5),
    bookingCloses: t.addDays(t.today, -1),
  });
  const drawn = await admin.post(`aftercare/programs/${draw.id}/draw`);
  const states = drawn.body?.places?.map((x) => x.status).sort();
  check(JSON.stringify(states) === '["BOOKED","WAITING"]', `Draw: ${JSON.stringify(states)}`);
  check((await admin.post(`aftercare/programs/${draw.id}/draw`)).status === 409, "Drawn twice");

  // Day-care register.
  check(
    (await teacher.post(`aftercare/programs/${care.id}/arrivals`, { studentId: a.id })).status ===
      409,
    "Checked in without a place",
  );
  await admin.post(`aftercare/programs/${care.id}/bookings`, { studentId: a.id });
  const inn = await teacher.post(`aftercare/programs/${care.id}/arrivals`, {
    studentId: a.id,
    at: "00:01",
  });
  check(inn.status === 200, `Arrival: ${inn.status}`);
  check(
    (await teacher.post(`aftercare/programs/${care.id}/collections`, { studentId: a.id }))
      .status === 400,
    "Collected by nobody",
  );
  const out = await teacher.post(`aftercare/programs/${care.id}/collections`, {
    studentId: a.id,
    at: "01:10",
    collectedBy: `${RUN} Mother`,
  });
  check(
    out.body?.places?.[0]?.collectedBy === `${RUN} Mother`,
    `Collection: ${out.status} ${JSON.stringify(out.body)?.slice(0, 200)}`,
  );
  const month = t.today.slice(0, 7);
  const dues = (await admin.api(`aftercare/programs/${care.id}/dues?period=${month}`)).body;
  check(dues?.[0]?.amountPaise === 15000, `Hourly dues: ${JSON.stringify(dues)}`);
  const heads = (await admin.api("fees/overview")).body?.heads?.filter((h) => h.active) ?? [];
  check(
    (
      await admin.post(`aftercare/programs/${care.id}/bill`, {
        headId: heads[0]?.id,
        period: month,
      })
    ).status === 409,
    "Charged hours before the month ended",
  );
  const billed = await admin.post(`aftercare/programs/${art.id}/bill`, { headId: heads[0]?.id });
  check(billed.body?.[0]?.billed === true, `Term charge: ${billed.status}`);
  await admin.post(`aftercare/programs/${art.id}/bill`, { headId: heads[0]?.id });
  const ledger = JSON.stringify((await admin.api(`fees/students/${a.id}`)).body);
  check(ledger.split(`${RUN} Art`).length - 1 === 1, "The term was not charged exactly once");

  await parent.home("parent-aftercare");
  await t.open(teacher, "/aftercare", "teacher-aftercare", "After school and day-care");
  await teacher.page.getByText(`${RUN} Care`).first().click();
  await t.seen(teacher.page.getByText(`with ${RUN} Mother`), "Register not on screen");
  await t.fits(teacher.page, "teacher-register");
  await t.open(admin, "/aftercare", "admin-aftercare", "After school and day-care");
  await admin.page.getByText(`${RUN} Art`).first().click();
  await t.seen(admin.page.getByRole("heading", { name: "Charges" }), "Charges not shown");
  await t.fits(admin.page, "admin-program");
});
