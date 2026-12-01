// End-to-end check of hostel and boarding (M20): hostel, rooms and beds, gender rule, one bed per
// boarder, outing requests and their steps, roll calls with everyone accounted for, visitors,
// messages, boarding charges, the parent portal, screens and permissions. Works on its own "qa…"
// records; the test hostel is emptied of boarders and kept (its name starts with "qa").
// Usage: SEED_PASSWORD=... node hostel-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("hostel");
const { check, RUN } = t;
const admin = await t.admin();
const warden = await t.signIn("warden@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  const home = (await warden.api("hostel")).body;
  for (const b of home?.boarders ?? []) {
    if (!/^qa\d{6} /.test(b.name)) continue;
    for (const o of home.outings.filter((x) => x.studentId === b.studentId && x.status === "OUT"))
      await warden.post(`hostel/outings/${o.id}/back`);
    await warden.post(`hostel/boarders/${b.studentId}/leave`);
  }
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await teacher.api("hostel")).status === 403, "A teacher opened the hostel");
  const a = await t.student(admin, "Kavya", { parent: true });
  const b = await t.student(admin, "Lata");
  const boys = await warden.post("hostel/houses", { name: `${RUN} Boys`, kind: "BOYS" });
  const boysHouse = boys.body?.houses?.find((h) => h.name === `${RUN} Boys`);
  const made = await warden.post("hostel/houses", { name: `${RUN} House`, kind: "GIRLS" });
  const house = made.body?.houses?.find((h) => h.name === `${RUN} House`);
  const rooms = await warden.post(`hostel/houses/${house.id}/rooms`, { name: "1", beds: 2 });
  const room = rooms.body.houses.find((h) => h.id === house.id).rooms[0];
  const boysRoom = (
    await warden.post(`hostel/houses/${boysHouse.id}/rooms`, { name: "1", beds: 2 })
  ).body.houses.find((h) => h.id === boysHouse.id).rooms[0];
  const admit = (studentId, roomId, bed) =>
    warden.post("hostel/boarders", { studentId, roomId, bed, monthlyPaise: 500000 });
  check((await admit(a.id, boysRoom.id, 1)).status === 409, "A girl in the boys' hostel");
  check((await admit(a.id, room.id, 3)).status === 400, "A bed that does not exist");
  check((await admit(a.id, room.id, 1)).status === 201, "Admission");
  check((await admit(b.id, room.id, 1)).status === 409, "Two in one bed");
  check((await admit(a.id, room.id, 2)).status === 409, "Two beds for one");
  await admit(b.id, room.id, 2);

  // The parent asks for an outing; the warden handles it.
  const parent = await t.parent(admin, a.guardianId);
  await parent.home("parent-hostel");
  await parent.page.getByText("Ask for an outing or home leave").click();
  const form = parent.page.getByRole("form", { name: `Outing for ${a.name}` });
  const soon = new Date(Date.now() + 3600e3 + 330 * 60e3).toISOString().slice(0, 16);
  const later = new Date(Date.now() + 5 * 3600e3 + 330 * 60e3).toISOString().slice(0, 16);
  await form.getByLabel("Leaves").fill(soon);
  await form.getByLabel("Returns").fill(later);
  await form.getByLabel("Who will your child go with?").fill(`${RUN} Mother`);
  await form.getByLabel("Reason").fill(`${RUN} family lunch`);
  await form.getByRole("button", { name: "Send request" }).click();
  await t.seen(parent.page.getByText("Waiting for the warden"), "Request not shown");
  await t.fits(parent.page, "parent-outing");

  const find = async () =>
    (await warden.api("hostel")).body.outings.find((o) => o.studentId === a.id);
  const outing = await find();
  check(
    (
      await warden.post("hostel/outings", {
        studentId: a.id,
        leavesAt: soon,
        returnsAt: later,
        reason: "x",
        goingWith: "x",
      })
    ).status === 409,
    "Overlapping outings",
  );
  check(
    (await warden.post(`hostel/outings/${outing.id}/out`)).status === 409,
    "Left without approval",
  );
  check(
    (await warden.post(`hostel/outings/${outing.id}/reject`)).status === 400,
    "Refused without a reason",
  );
  await warden.post(`hostel/outings/${outing.id}/approve`);
  check((await warden.post(`hostel/outings/${outing.id}/out`)).status === 200, "Leaving");
  check(
    (await warden.post(`hostel/boarders/${a.id}/leave`)).status === 409,
    "Ended boarding while out",
  );

  const roll = (await warden.api(`hostel/roll-call?hostelId=${house.id}&slot=NIGHT`)).body;
  check(
    roll?.marks.find((m) => m.studentId === a.id)?.status === "OUT" &&
      !roll.marks.find((m) => m.studentId === b.id)?.status,
    `Roll call start: ${JSON.stringify(roll?.marks)}`,
  );
  check(
    (
      await warden.post("hostel/roll-call", {
        hostelId: house.id,
        slot: "NIGHT",
        marks: [{ studentId: a.id, status: "OUT" }],
      })
    ).status === 400,
    "A roll call with someone unmarked",
  );
  const saved = await warden.post("hostel/roll-call", {
    hostelId: house.id,
    slot: "NIGHT",
    marks: [
      { studentId: a.id, status: "OUT" },
      { studentId: b.id, status: "PRESENT" },
    ],
  });
  check(!!saved.body?.takenAt, `Roll call: ${saved.status}`);
  await warden.post(`hostel/outings/${outing.id}/back`);

  const visit = await warden.post("hostel/visitors", {
    studentId: b.id,
    visitor: `${RUN} Uncle`,
    relation: "Uncle",
  });
  const visitor = visit.body?.visitors?.find((v) => v.visitor === `${RUN} Uncle`);
  await warden.post(`hostel/visitors/${visitor?.id}/left`);
  check((await warden.post(`hostel/visitors/${visitor?.id}/left`)).status === 409, "Left twice");

  await warden.post(`hostel/boarders/${a.id}/messages`, { body: `${RUN} settled in well` });
  await parent.call("x/hostel/message", { studentId: a.id, body: `${RUN} thank you` });
  check(
    (await parent.call("x/hostel/message", { studentId: b.id, body: "x" })).status === 404,
    "Wrote about another child",
  );
  const thread = (await warden.api(`hostel/boarders/${a.id}/messages`)).body;
  check(thread?.length === 2, `Messages: ${thread?.length}`);
  const view = JSON.stringify((await parent.call("x/hostel")).body);
  check(!view.includes("Lata") && !view.includes("Uncle"), "Family sees another boarder");

  const month = t.today.slice(0, 7);
  const heads = (await admin.api("fees/overview")).body?.heads?.filter((h) => h.active) ?? [];
  const billed = await admin.post("hostel/bill", { period: month, headId: heads[0]?.id });
  check(
    billed.body?.find((d) => d.studentId === a.id)?.billed === true,
    `Billing: ${billed.status}`,
  );
  await admin.post("hostel/bill", { period: month, headId: heads[0]?.id });
  const ledger = JSON.stringify((await admin.api(`fees/students/${a.id}`)).body);
  check(ledger.split(`Boarding ${month}`).length - 1 === 1, "Boarding not charged exactly once");

  await t.open(warden, "/hostel", "warden-roll", "Hostel");
  await warden.page.getByLabel("Hostel").selectOption({ label: `${RUN} House` });
  await t.seen(warden.page.getByText(/Everyone marked/), "Roll call not on screen");
  await t.fits(warden.page, "warden-roll-house");
  await warden.page.getByRole("button", { name: "Outings & visitors" }).click();
  await t.seen(warden.page.getByText(`${RUN} Uncle`), "Visitor not on screen");
  await t.fits(warden.page, "warden-outings");
  await warden.page.getByRole("button", { name: "Boarders" }).click();
  await warden.page.getByRole("button", { name: `Messages of ${a.name}` }).click();
  await t.seen(warden.page.getByText(`${RUN} thank you`), "Reply not on screen");
  await t.fits(warden.page, "warden-boarders");
});
