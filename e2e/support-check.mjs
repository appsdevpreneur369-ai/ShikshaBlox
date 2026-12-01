// End-to-end check of student support (M24): referrals, plans and goals, classroom adjustments,
// confidential notes, reviews, family sharing and agreement, screens and permissions.
// Works on its own "qa…" records, which go when the test students are removed.
// Usage: SEED_PASSWORD=... node support-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("support");
const { check, RUN } = t;
const admin = await t.admin();
const counsellor = await t.signIn("counsellor@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

const cleanup = () => t.removeStudents(admin);

await t.run(cleanup, async () => {
  check((await teacher.api("support/overview")).status === 403, "A teacher saw support plans");
  const a = await t.student(admin, "Deepa", { parent: true });
  check(
    (await teacher.post("support/referrals", { studentId: a.id })).status === 400,
    "A referral without a reason",
  );
  const referred = await teacher.post("support/referrals", {
    studentId: a.id,
    reason: `${RUN} struggles to read the board`,
    urgent: true,
  });
  check(referred.body?.mine?.[0]?.status === "WAITING", `Referral: ${referred.status}`);
  const waiting = (await counsellor.api("support/overview")).body.waiting.find(
    (r) => r.studentId === a.id,
  );
  check(
    (await counsellor.post(`support/referrals/${waiting?.id}/decide`, { accept: false })).status ===
      400,
    "Declined without a reply",
  );
  await counsellor.post(`support/referrals/${waiting?.id}/decide`, { accept: true });
  check(
    (await counsellor.post(`support/referrals/${waiting?.id}/decide`, { accept: true })).status ===
      409,
    "Answered twice",
  );

  const plan = {
    studentId: a.id,
    kind: "ACCOMMODATION",
    title: `${RUN} Seating`,
    needs: `${RUN} secret need`,
    classroom: `${RUN} sit in the front row`,
  };
  check(
    (await counsellor.post("support/plans", { ...plan, sharedWithFamily: true })).status === 400,
    "Shared without a family summary",
  );
  const made = await counsellor.post("support/plans", plan);
  const id = made.body?.plan?.id;
  check(made.status === 201 && made.body.plan.status === "DRAFT", `Plan: ${made.status}`);
  check(
    (await counsellor.post(`support/plans/${id}/status`, { status: "ACTIVE" })).status === 409,
    "Started without a review date",
  );
  await counsellor.put(`support/plans/${id}`, {
    ...plan,
    reviewOn: t.addDays(t.today, 7),
    familySummary: `${RUN} we will seat your child near the board`,
    sharedWithFamily: true,
  });
  const active = await counsellor.post(`support/plans/${id}/status`, { status: "ACTIVE" });
  check(active.body?.plan?.reviewDue === true, "A review in a week is not marked due");
  const goal = await counsellor.post(`support/plans/${id}/goals`, { goal: `${RUN} copy notes` });
  const g = goal.body?.goals?.[0];
  const worked = await counsellor.put(`support/plans/${id}/goals/${g?.id}`, {
    progress: "WORKING",
  });
  check(worked.body?.goals?.[0]?.progress === "WORKING", "Progress not saved");
  await counsellor.post(`support/plans/${id}/sessions`, {
    kind: "SESSION",
    note: `${RUN} private talk`,
    confidential: true,
  });
  check(
    (await counsellor.post(`support/plans/${id}/sessions`, { kind: "REVIEW", note: "x" }))
      .status === 400,
    "A review without the next date",
  );
  const reviewed = await counsellor.post(`support/plans/${id}/sessions`, {
    kind: "REVIEW",
    note: `${RUN} going well`,
    nextReview: t.addDays(t.today, 60),
  });
  check(reviewed.body?.plan?.reviewDue === false, "The review date did not move");
  const asAdmin = (await admin.api(`support/plans/${id}`)).body;
  check(
    !JSON.stringify(asAdmin).includes("private talk") && asAdmin.sessions.length === 2,
    "A confidential note is readable by someone else",
  );

  const classroom = JSON.stringify((await teacher.api("support/home")).body);
  check(classroom.includes(`${RUN} sit in the front row`), "The teacher misses the adjustment");
  check(!/secret need|private talk|going well/.test(classroom), "The teacher sees too much");

  const parent = await t.parent(admin, a.guardianId);
  const view = JSON.stringify((await parent.call("x/support")).body);
  check(view.includes("near the board"), `Family view: ${view.slice(0, 200)}`);
  check(!/secret need|private talk|going well/.test(view), "The family sees internal notes");
  const agreed = await parent.call("x/support/agree", { studentId: a.id, planId: id });
  check(!!agreed.body?.data?.[0]?.plans?.[0]?.agreedAt, `Agree: ${agreed.status}`);
  const changed = await counsellor.put(`support/plans/${id}`, {
    ...plan,
    classroom: `${RUN} front row and large print`,
    reviewOn: t.addDays(t.today, 60),
    familySummary: `${RUN} we will seat your child near the board`,
    sharedWithFamily: true,
  });
  check(changed.body?.plan?.agreedAt == null, "Agreement survived a change to the plan");

  await parent.home("parent-support");
  await t.open(teacher, "/support", "teacher-support", "Student support");
  await t.open(counsellor, "/support", "counsellor-support", "Student support");
  await counsellor.page.getByText(`${RUN} Seating`).first().click();
  await t.seen(counsellor.page.getByRole("heading", { name: "Goals" }), "Plan not on screen");
  await t.fits(counsellor.page, "counsellor-plan");
});
