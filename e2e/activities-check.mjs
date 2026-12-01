// End-to-end check of activities and houses (M19): houses, point limits and cancellation, a club
// with limited places and its waiting list, attendance, fixtures, achievements and certificate,
// the parent portal, screens and permissions. Works on its own "qa…" records and removes them.
// Usage: SEED_PASSWORD=... node activities-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("activities");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const reception = await t.signIn("reception@greenfield.test");

async function cleanup() {
  await t.removeStudents(admin);
  for (const c of (await admin.api("activities/clubs")).body ?? []) {
    if (!c.name.startsWith("qa")) continue;
    // A group with history is kept by design; stop it and hide it from families.
    if ((await admin.del(`activities/clubs/${c.id}`)).status >= 300)
      await admin.put(`activities/clubs/${c.id}`, {
        name: c.name,
        kind: c.kind,
        signupOpen: false,
        active: false,
      });
  }
}

await t.run(cleanup, async () => {
  check((await reception.api("activities/overview")).status === 403, "Reception saw activities");
  const o = (await admin.api("activities/overview")).body;
  check(o?.houses?.length >= 3, `Sample houses missing: ${JSON.stringify(o)?.slice(0, 200)}`);

  const a = await t.student(admin, "Anya", { parent: true });
  const b = await t.student(admin, "Bina");
  const house = o.houses[0];
  check(
    (await teacher.post("activities/houses", { name: `${RUN} House`, colour: "#000000" }))
      .status === 403,
    "A teacher added a house",
  );
  check(
    (await teacher.post("activities/points", { studentId: a.id, points: 3, reason: "x" }))
      .status === 409,
    "Points without a house",
  );
  check(
    (await admin.post("activities/houses/members", { studentId: a.id, houseId: house.id }))
      .status === 200,
    "House not assigned",
  );
  const shared = await admin.post("activities/houses/share", { sectionId: b.sectionId });
  check(shared.body?.assigned >= 1, `Share out: ${JSON.stringify(shared.body)}`);

  check(
    (await teacher.post("activities/points", { studentId: a.id, points: 11, reason: "x" }))
      .status === 400,
    "A teacher gave 11 points",
  );
  check(
    (await teacher.post("activities/points", { studentId: a.id, points: -2, reason: "x" }))
      .status === 400,
    "A teacher took points away",
  );
  check(
    (await teacher.post("activities/points", { houseId: house.id, points: 5, reason: "x" }))
      .status === 400,
    "A teacher gave points to a house",
  );
  const given = await teacher.post("activities/points", {
    studentId: a.id,
    points: 7,
    reason: `${RUN} helping`,
  });
  const entry = given.body?.recent?.find((p) => p.reason === `${RUN} helping`);
  check(entry?.canCancel === true, `Award: ${given.status} ${JSON.stringify(entry)}`);
  const totalWith = given.body?.houses?.find((h) => h.id === house.id)?.points;
  const undone = await teacher.post(`activities/points/${entry?.id}/cancel`);
  check(
    undone.body?.houses?.find((h) => h.id === house.id)?.points === totalWith - 7,
    "The total did not go back",
  );
  check(
    (await teacher.post(`activities/points/${entry?.id}/cancel`)).status === 409,
    "Cancelled twice",
  );
  await teacher.post("activities/points", { studentId: a.id, points: 4, reason: `${RUN} quiz` });

  // A club with one place.
  const made = await admin.post("activities/clubs", {
    name: `${RUN} Chess`,
    kind: "CLUB",
    capacity: 1,
    signupOpen: true,
  });
  check(made.status === 201, `Club: ${made.status} ${JSON.stringify(made.body)}`);
  const club = made.body.club.id;
  check(
    (await teacher.post(`activities/clubs/${club}/members`, { studentId: b.id })).status === 409,
    "A teacher changed a group they do not lead",
  );
  await admin.post(`activities/clubs/${club}/members`, { studentId: b.id });

  // The parent joins the waiting list, then gets the place.
  const parent = await t.parent(admin, a.guardianId);
  const view = (await parent.call("x/activities")).body?.data;
  const child = view?.children?.[0];
  check(child?.house?.points === 4, `Family view: ${JSON.stringify(child?.house)}`);
  check(!JSON.stringify(view).includes("Bina"), "Another child is visible to the parent");
  check(
    child?.clubs?.some((c) => c.id === club && c.full),
    "The full club is not shown as full",
  );
  check(
    (await parent.call("x/activities/join", { studentId: b.id, clubId: club })).status === 404,
    "Signed up someone else's child",
  );
  const joined = await parent.call("x/activities/join", { studentId: a.id, clubId: club });
  check(
    joined.body?.data?.children?.[0]?.clubs?.find((c) => c.id === club)?.status === "WAITING",
    `Join: ${joined.status} ${JSON.stringify(joined.body)?.slice(0, 200)}`,
  );
  check(
    (await parent.call("x/activities/join", { studentId: a.id, clubId: club })).status === 409,
    "Joined twice",
  );
  const left = await admin.del(`activities/clubs/${club}/members/${b.id}`);
  check(
    left.body?.members?.find((m) => m.studentId === a.id)?.status === "ENROLLED",
    "The waiting child did not get the place",
  );

  const marked = await admin.post(`activities/clubs/${club}/attendance`, { present: [a.id] });
  check(marked.body?.members?.[0]?.attended === 1, "Attendance not saved");
  check(
    (
      await admin.post(`activities/clubs/${club}/attendance`, {
        date: t.addDays(t.today, 1),
        present: [],
      })
    ).status === 400,
    "Attendance in advance",
  );
  const soon = `${t.addDays(t.today, 5)}T10:00`;
  check(
    (
      await admin.post(`activities/clubs/${club}/fixtures`, {
        title: `${RUN} Match`,
        startsAt: soon,
        status: "PLAYED",
        result: "WON",
      })
    ).status === 400,
    "A future match was played",
  );
  check(
    (
      await admin.post(`activities/clubs/${club}/fixtures`, {
        title: `${RUN} Match`,
        startsAt: soon,
      })
    ).status === 201,
    "Fixture not added",
  );

  const won = await teacher.post("activities/achievements", {
    studentId: a.id,
    title: `${RUN} Olympiad`,
    level: "STATE",
    award: "Gold",
  });
  const prize = won.body?.find((x) => x.title === `${RUN} Olympiad`);
  check(/^ACH-\d{5}$/.test(prize?.number ?? ""), `Achievement: ${won.status}`);
  const cert = await admin.api(`activities/achievements/${prize?.id}/certificate`);
  check(cert.body?.school && cert.body.achievement.studentName === a.name, "Certificate data");

  // Screens.
  await parent.home("parent-activities");
  await t.seen(parent.page.getByText(`${RUN} Olympiad`), "Achievement not on the portal");
  await t.open(teacher, "/activities", "teacher-houses", "Activities & houses");
  await t.open(admin, "/activities", "admin-houses", "Activities & houses");
  await admin.page.getByRole("button", { name: "Clubs & teams" }).click();
  await admin.page.getByText(`${RUN} Chess`).first().click();
  await t.seen(admin.page.getByText(`${RUN} Match`), "Fixture not on screen");
  await t.fits(admin.page, "admin-club");
  await teacher.page.getByRole("button", { name: "Achievements" }).click();
  await t.seen(teacher.page.getByText(`${RUN} Olympiad`), "Achievement not on screen");
  await t.fits(teacher.page, "teacher-achievements");
  await admin.page.goto(`${t.studio}/print/achievement-certificate?id=${prize?.id}`);
  await t.seen(admin.page.getByText("Certificate of achievement"), "Certificate page");
  await t.fits(admin.page, "certificate");
});
