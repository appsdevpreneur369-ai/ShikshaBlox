// End-to-end check of international programmes (M38): course setup, enrolment, criterion
// assessment by the course teacher, results and predicted grades with approval, the diploma check,
// projects, service with the learner's reflection from the family portal, the transcript, screens
// and permissions. Works on its own "qa…" students; its courses are switched off afterwards.
// Usage: SEED_PASSWORD=... node programmes-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("programmes");
const { check, RUN } = t;
const admin = await t.admin();
const coordinator = await t.signIn("coordinator@greenfield.test", {
  viewport: { width: 1280, height: 900 },
});
const teacher = await t.signIn("teacher@greenfield.test");
const nurse = await t.signIn("nurse@greenfield.test");
const courses = [];

async function cleanup() {
  await t.removeStudents(admin);
  // Courses with a kept prediction cannot go; switch the check's courses off.
  for (const c of (await admin.api("programmes")).body?.courses ?? [])
    if (c.name.startsWith("qa") && c.active)
      await admin.put(`programmes/courses/${c.id}`, {
        programme: c.programme,
        name: c.name,
        grading: c.grading,
        criteria: c.criteria.join("\n"),
        boundaries: c.boundaries.join(","),
        credits: c.credits,
        weighted: false,
        active: false,
      });
}

await t.run(cleanup, async () => {
  check((await nurse.api("programmes")).status === 403, "The nurse saw programmes");
  const home = (await coordinator.api("programmes")).body;
  check(home?.coordinator === true, "Coordinator not recognised");
  const me = home.teachers.find((x) => x.name === "Anita Desai")?.id;
  check(!!me, `No teacher to assign: ${JSON.stringify(home.teachers)}`);

  const add = async (programme, name, grading, extra = {}) => {
    const r = await coordinator.post("programmes/courses", {
      programme,
      name: `${RUN} ${name}`,
      grading,
      active: true,
      credits: 1,
      teacherId: me,
      ...extra,
    });
    check(r.status === 201, `Course ${name}: ${r.status} ${JSON.stringify(r.body)}`);
    courses.push(r.body?.id);
    return r.body?.id;
  };
  check(
    (
      await coordinator.post("programmes/courses", {
        programme: "MYP",
        name: `${RUN} bad`,
        grading: "CRITERIA",
        criteria: "A\nB",
        active: true,
      })
    ).status === 400,
    "Two criteria were accepted",
  );
  check(
    (await teacher.post("programmes/courses", { programme: "DP", name: "x", grading: "SEVEN" }))
      .status === 403,
    "A teacher added a course",
  );
  const science = await add("MYP", "Science", "CRITERIA", {
    criteria: "Knowledge\nInquiry\nEvaluation\nReflection",
  });
  const maths = await add("DP", "Maths", "SEVEN");

  const m = await t.student(admin, "Mira", { parent: true });
  const d = await t.student(admin, "Dev");
  await coordinator.post("programmes/students", { studentId: m.id, programme: "MYP" });
  await coordinator.post("programmes/students", { studentId: d.id, programme: "DP" });
  check(
    (await coordinator.post(`programmes/students/${m.id}/courses`, { courseId: maths })).status ===
      400,
    "A diploma course given to a middle years student",
  );
  await coordinator.post(`programmes/students/${m.id}/courses`, { courseId: science });
  check(
    (await coordinator.post(`programmes/students/${d.id}/courses`, { courseId: maths })).status ===
      400,
    "Diploma course without a level",
  );
  await coordinator.post(`programmes/students/${d.id}/courses`, { courseId: maths, level: "HL" });

  const rows = (await teacher.api(`programmes/courses/${science}`)).body;
  const enrolment = rows?.[0]?.enrolmentId;
  check(!!enrolment, "The teacher cannot see the course");
  for (const [i, l] of [
    [4, 5, 4, 3],
    [6, 5, 5, 4],
    [6, 5, 5, 4],
  ].entries())
    await teacher.post(`programmes/enrolments/${enrolment}/judgements`, {
      title: `${RUN} task ${i + 1}`,
      a: l[0],
      b: l[1],
      c: l[2],
      d: l[3],
    });
  const after = (await teacher.api(`programmes/courses/${science}`)).body[0];
  check(
    JSON.stringify(after.suggested) === "[6,5,5,4]" && after.judgements.length === 3,
    `Suggestion: ${JSON.stringify(after.suggested)}`,
  );
  check(
    (
      await teacher.post(`programmes/enrolments/${enrolment}/judgements`, {
        title: "x",
        a: 9,
      })
    ).status === 400,
    "A level of 9 was accepted",
  );
  await teacher.put(`programmes/enrolments/${enrolment}/results`, {
    term: `${RUN} Term 1`,
    a: 6,
    b: 5,
    c: 5,
    d: 4,
    comment: `${RUN} careful work`,
  });
  let row = (await teacher.api(`programmes/courses/${science}`)).body[0];
  check(row.results[0]?.grade === "5", `Computed grade: ${row.results[0]?.grade}`);
  const result = row.results[0].id;
  check(
    (await teacher.post(`programmes/results/${result}/decide`, { approve: true })).status === 403,
    "A teacher approved a result",
  );

  // The family sees nothing unapproved.
  const family = await t.parent(admin, m.guardianId);
  const view = async () => (await family.call("x/programme")).body?.data?.[0];
  check((await view())?.grades.length === 0, "A draft result reached the family");
  await coordinator.post(`programmes/results/${result}/decide`, { approve: true });
  check((await view())?.grades[0]?.grade === "5", "The approved result is not shown");
  check(
    (
      await teacher.put(`programmes/enrolments/${enrolment}/results`, {
        term: `${RUN} Term 1`,
        a: 8,
        b: 8,
        c: 8,
        d: 8,
      })
    ).status === 409,
    "An approved result was overwritten",
  );

  // Predicted grades: proposed, decided by someone else, kept.
  await teacher.post(`programmes/enrolments/${enrolment}/predictions`, {
    grade: "6",
    rationale: `${RUN} recent tasks`,
  });
  check(
    (
      await teacher.post(`programmes/enrolments/${enrolment}/predictions`, {
        grade: "7",
        rationale: "again",
      })
    ).status === 409,
    "Two open predictions",
  );
  row = (await teacher.api(`programmes/courses/${science}`)).body[0];
  const prediction = row.predictions[0].id;
  check(
    (await coordinator.post(`programmes/predictions/${prediction}/decide`, { approve: false }))
      .status === 400,
    "Returned without a reason",
  );
  await coordinator.post(`programmes/predictions/${prediction}/decide`, { approve: true });
  check(
    (
      await coordinator.post(`programmes/predictions/${prediction}/decide`, {
        approve: false,
        note: "x",
      })
    ).status === 409,
    "A decision was changed",
  );
  const mathsRow = (await coordinator.api(`programmes/courses/${maths}`)).body[0];
  await coordinator.post(`programmes/enrolments/${mathsRow.enrolmentId}/predictions`, {
    grade: "6",
    rationale: `${RUN} own`,
  });
  const own = (await coordinator.api(`programmes/courses/${maths}`)).body[0].predictions[0];
  check(
    (await coordinator.post(`programmes/predictions/${own.id}/decide`, { approve: true }))
      .status === 403,
    "Approved one's own prediction",
  );
  await admin.post(`programmes/predictions/${own.id}/decide`, { approve: true });
  const profile = (await coordinator.api(`programmes/students/${d.id}`)).body;
  check(
    profile?.diploma?.assessable === false && profile.diploma.unmet.length > 0,
    `Diploma check: ${JSON.stringify(profile?.diploma)}`,
  );
  check(
    (await teacher.api(`programmes/students/${d.id}`)).body?.diploma == null,
    "The diploma check reached a teacher",
  );
  check(
    (await coordinator.del(`programmes/students/${m.id}`)).status === 409,
    "A student with grades was removed from the programme",
  );

  // Service and projects.
  await coordinator.post("programmes/activities", {
    studentId: m.id,
    title: `${RUN} Lake clean-up`,
    strands: ["SERVICE"],
    startsOn: t.today,
    outcomes: [2],
    supervisorId: me,
  });
  await coordinator.post("programmes/projects", {
    studentId: m.id,
    kind: "PERSONAL_PROJECT",
    title: `${RUN} Solar cooker`,
    supervisorId: me,
  });
  let mine = (await teacher.api(`programmes/students/${m.id}`)).body;
  const activity = mine.activities[0].id;
  const project = mine.projects[0].id;
  await teacher.post(`programmes/projects/${project}/notes`, { note: `${RUN} first meeting` });
  await teacher.post(`programmes/activities/${activity}/approve`);
  check(
    (await teacher.post(`programmes/activities/${activity}/complete`)).status === 409,
    "Signed off without a reflection",
  );
  await family.home("family-programme");
  await t.seen(family.page.getByRole("heading", { name: "Programme", exact: true }), "No section");
  const reflected = await family.call("x/programme/reflect", {
    studentId: m.id,
    activityId: activity,
    reflection: `${RUN} I learnt to plan.`,
  });
  check(reflected.status === 200, `Reflection: ${reflected.status}`);
  check(
    (
      await family.call("x/programme/reflect", {
        studentId: d.id,
        activityId: activity,
        reflection: "x",
      })
    ).status === 404,
    "Reflected for another family's child",
  );
  const done = await teacher.post(`programmes/activities/${activity}/complete`);
  check(done.status === 200, `Sign-off: ${done.status} ${JSON.stringify(done.body)}`);
  check(!JSON.stringify(await view()).includes("first meeting"), "A supervisor's note was shown");

  check(
    (await teacher.api(`programmes/students/${m.id}/transcript`)).status === 403,
    "A teacher opened a transcript",
  );
  await t.open(coordinator, `/print/transcript?id=${m.id}`, "transcript", /Transcript/);
  await t.seen(coordinator.page.getByText(`${RUN} careful work`), "Result not on the transcript");

  await t.open(coordinator, "/programmes", "coordinator", "International programmes");
  await coordinator.page.getByRole("button", { name: `Open ${m.name}` }).click();
  await t.seen(coordinator.page.getByText(`${RUN} Lake clean-up`), "Activity not shown");
  await t.fits(coordinator.page, "student");
  await t.open(teacher, "/programmes", "teacher", "International programmes");
  await teacher.page.getByRole("button", { name: "Courses" }).click();
  await teacher.page.getByLabel("Course", { exact: true }).selectOption(science);
  await t.seen(teacher.page.getByText(`${RUN} Term 1: 5`), "Teacher's course view");
  await t.fits(teacher.page, "teacher-course");
});
