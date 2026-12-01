// End-to-end check of behaviour and pastoral care (M33): categories, praise with house points,
// concerns, cancelling, follow-up suggestions, actions, private notes, the parent view, screens and
// permissions. Works on its own "qa…" records, which go when the test students are removed.
// Usage: SEED_PASSWORD=... node behaviour-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("behaviour");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const reception = await t.signIn("reception@greenfield.test");

const cleanup = () => t.removeStudents(admin);

await t.run(cleanup, async () => {
  check((await reception.api("behaviour/overview")).status === 403, "Reception saw behaviour");
  const o = (await teacher.api("behaviour/overview")).body;
  check(o?.categories?.length >= 5 && o.steps.length >= 2, "Sample categories or steps missing");
  const praise = o.categories.find((c) => c.kind === "POSITIVE" && c.active);
  const serious = o.categories.find((c) => c.name === "Hurtful behaviour");
  check(
    (await teacher.post("behaviour/categories", { name: `${RUN}`, kind: "POSITIVE", points: 1 }))
      .status === 403,
    "A teacher added a category",
  );

  const a = await t.student(admin, "Charu", { parent: true });
  const house = (await admin.api("activities/overview")).body?.houses?.[0];
  if (house) await admin.post("activities/houses/members", { studentId: a.id, houseId: house.id });
  const total = async () =>
    (await admin.api("activities/overview")).body?.houses?.find((h) => h.id === house?.id)?.points;
  const before = await total();

  const good = await teacher.post("behaviour/entries", {
    studentId: a.id,
    categoryId: praise?.id,
    note: `${RUN} helped`,
    housePoints: true,
  });
  check(
    good.status === 201 && good.body.positivePoints === praise.points,
    `Praise: ${good.status}`,
  );
  check(good.body.entries[0].familyVisible === true, "Praise hidden from the family");
  if (house) check((await total()) === before + praise.points, "House points not added");
  const cancelled = await teacher.post(`behaviour/entries/${good.body.entries[0].id}/cancel`, {
    reason: "Wrong student",
  });
  check(cancelled.body?.positivePoints === 0, "Cancelled praise still counts");
  if (house) check((await total()) === before, "House points not taken back");

  check(
    (
      await teacher.post("behaviour/entries", {
        studentId: a.id,
        categoryId: serious?.id,
        happenedOn: t.addDays(t.today, 1),
      })
    ).status === 400,
    "A record dated tomorrow",
  );
  await teacher.post("behaviour/entries", {
    studentId: a.id,
    categoryId: serious?.id,
    note: `${RUN} private worry`,
  });
  const bad = await teacher.post("behaviour/entries", {
    studentId: a.id,
    categoryId: serious?.id,
    note: `${RUN} shared concern`,
    familyVisible: true,
  });
  check(bad.body?.concernPoints === 10, `Concern points: ${bad.body?.concernPoints}`);
  const due = (await teacher.api("behaviour/overview")).body.followUps.find(
    (f) => f.studentId === a.id,
  );
  check(/parents/.test(due?.suggestion ?? ""), `Follow-up: ${JSON.stringify(due)}`);

  check(
    (
      await teacher.post("behaviour/actions", {
        studentId: a.id,
        kind: "DETENTION",
        scheduledAt: `${t.addDays(t.today, 2)}T15:00`,
        reason: "x",
      })
    ).status === 403,
    "A teacher set a detention",
  );
  const planned = await teacher.post("behaviour/actions", {
    studentId: a.id,
    kind: "PARENT_MEETING",
    scheduledAt: `${t.addDays(t.today, 2)}T15:00`,
    reason: `${RUN} agree a plan`,
  });
  const action = planned.body?.actions?.[0];
  check(planned.status === 201 && action?.status === "PLANNED", `Plan: ${planned.status}`);
  check(
    !(await teacher.api("behaviour/overview")).body.followUps.some((f) => f.studentId === a.id),
    "The suggestion stays after a plan was made",
  );

  await admin.post(`behaviour/students/${a.id}/notes`, { body: `${RUN} office note` });
  const own = await teacher.post(`behaviour/students/${a.id}/notes`, {
    body: `${RUN} teacher note`,
  });
  check(
    own.body?.notes?.length === 1 && !JSON.stringify(own.body).includes("office note"),
    "A teacher reads other people's notes",
  );
  check(
    (await admin.api(`behaviour/students/${a.id}`)).body.notes.length === 2,
    "The office cannot read the notes",
  );

  const parent = await t.parent(admin, a.guardianId);
  const view = (await parent.call("x/behaviour")).body?.data;
  const text = JSON.stringify(view);
  check(text?.includes("shared concern"), `Family view: ${text?.slice(0, 200)}`);
  check(
    !/private worry|office note|teacher note|helped|Anita/.test(text ?? ""),
    "The family sees something private, cancelled or a staff name",
  );
  const seen = await parent.call("x/behaviour/seen", { studentId: a.id, actionId: action?.id });
  check(
    !!seen.body?.data?.[0]?.record?.actions?.[0]?.acknowledgedAt,
    `Acknowledge: ${seen.status}`,
  );
  const closed = await teacher.post(`behaviour/actions/${action?.id}/close`, {
    status: "DONE",
    outcome: "Agreed a weekly check-in.",
  });
  check(closed.body?.actions?.[0]?.status === "DONE", `Close: ${closed.status}`);
  check(
    (await teacher.post(`behaviour/actions/${action?.id}/close`, { status: "DONE" })).status ===
      409,
    "Closed twice",
  );

  await parent.home("parent-behaviour");
  await t.open(teacher, "/behaviour", "teacher-behaviour", "Behaviour");
  await teacher.page.getByLabel("Student").fill(a.name);
  await teacher.page
    .getByRole("button", { name: new RegExp(a.name) })
    .first()
    .click();
  await t.seen(teacher.page.getByText(`${RUN} shared concern`), "History not on screen");
  await t.fits(teacher.page, "teacher-record");
  await t.open(admin, "/behaviour", "admin-behaviour", "Behaviour");
  await admin.page.getByRole("button", { name: "Set-up" }).click();
  await t.seen(admin.page.getByRole("heading", { name: "Categories" }), "Set-up not shown");
  await t.fits(admin.page, "admin-setup");
});
