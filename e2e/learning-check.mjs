// End-to-end check of learning (M23): course spaces and who may change them, lessons with safe
// links, quizzes (publish rules, hidden answers, attempt limits, locked questions), progress, the
// family view, screens and permissions. Quiz attempts keep a course by design; the check
// unpublishes its "qa…" courses.
// Usage: SEED_PASSWORD=... node learning-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("learning");
const { check, RUN } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const reception = await t.signIn("reception@greenfield.test");

async function cleanup() {
  for (const c of (await admin.api("learning")).body?.courses ?? []) {
    if (!c.title.startsWith("qa")) continue;
    if ((await admin.del(`learning/courses/${c.id}`)).status >= 300)
      await admin.put(`learning/courses/${c.id}`, { ...c, published: false });
  }
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await reception.api("learning")).status === 403, "Reception opened learning");
  const a = await t.student(admin, "Ojas", { parent: true });
  const made = await teacher.post("learning/courses", {
    sectionId: a.sectionId,
    subject: "Maths",
    title: `${RUN} Fractions`,
  });
  const id = made.body?.course?.id;
  check(made.status === 201 && made.body.course.published === false, `Course: ${made.status}`);
  const theirs = (
    await admin.post("learning/courses", {
      sectionId: a.sectionId,
      subject: "Art",
      title: `${RUN} Office course`,
    })
  ).body.course.id;
  check(
    (await teacher.api(`learning/courses/${theirs}`)).status === 403,
    "A teacher opened another's course",
  );

  const lesson = (body) => teacher.post(`learning/courses/${id}/lessons`, body);
  check(
    (await lesson({ kind: "VIDEO", title: "x", link: "javascript:alert(1)" })).status === 400,
    "A script link",
  );
  check(
    (await lesson({ kind: "VIDEO", title: "x", link: "http://example.com" })).status === 400,
    "An insecure link",
  );
  check(
    (await lesson({ kind: "LIVE", title: "x", link: "https://example.com" })).status === 400,
    "A live class without a time",
  );
  await lesson({ kind: "READING", title: `${RUN} Halves`, body: "Cut a roti into two." });
  await lesson({
    kind: "LIVE",
    title: `${RUN} Class`,
    link: "https://example.com/room",
    liveAt: `${t.addDays(t.today, 2)}T17:00`,
  });
  await lesson({ kind: "READING", title: `${RUN} Draft`, published: false });

  const quizzes = (await teacher.post(`learning/courses/${id}/quizzes`, { title: `${RUN} Quiz` }))
    .body.quizzes;
  const quiz = quizzes[0];
  const qpath = `learning/courses/${id}/quizzes/${quiz.id}`;
  check(
    (await teacher.put(qpath, { title: quiz.title, published: true })).status === 409,
    "Published without questions",
  );
  check(
    (await teacher.post(`${qpath}/questions`, { prompt: "p", choices: ["a", "b"], correct: 3 }))
      .status === 400,
    "A right answer that does not exist",
  );
  await teacher.post(`${qpath}/questions`, {
    prompt: `${RUN} Half of 8?`,
    choices: ["2", "4"],
    correct: 2,
    points: 2,
  });
  await teacher.put(qpath, { title: quiz.title, attempts: 2, published: true });

  const parent = await t.parent(admin, a.guardianId);
  const before = (await parent.call("x/learning")).body?.data;
  check(!JSON.stringify(before ?? null).includes(`${RUN} Fractions`), "A draft course is visible");
  const course = (await teacher.api(`learning/courses/${id}`)).body.course;
  await teacher.put(`learning/courses/${id}`, { ...course, published: true });
  const view = (await parent.call("x/learning")).body?.data?.[0]?.courses?.find((c) => c.id === id);
  const text = JSON.stringify(view);
  check(view?.lessons.length === 2 && !text.includes("Draft"), `Lessons: ${view?.lessons.length}`);
  check(view?.quizzes[0].questions[0].correct == null, "The answer is sent before handing in");

  await parent.home("parent-learning");
  await parent.page.getByText(`${RUN} Fractions`).click();
  await parent.page.getByRole("button", { name: `Mark as done: ${RUN} Halves` }).click();
  await t.seen(parent.page.getByText("✓ Done"), "Lesson not marked done");
  const sheet = parent.page.getByRole("form", { name: `Quiz ${RUN} Quiz` });
  await sheet.getByLabel("2", { exact: true }).check();
  await sheet.getByRole("button", { name: /Hand in/ }).click();
  await t.seen(parent.page.getByText("Attempt 1: 0 of 2"), "First attempt not marked");
  await t.fits(parent.page, "parent-quiz");
  const mid = (await parent.call("x/learning")).body.data[0].courses.find((c) => c.id === id);
  check(mid.quizzes[0].questions[0].correct == null, "The answer shows between attempts");
  const second = await parent.call("x/learning/submit", {
    studentId: a.id,
    quizId: quiz.id,
    answers: [2],
  });
  const after = second.body?.data?.[0]?.courses?.find((c) => c.id === id)?.quizzes[0];
  check(
    after?.attempts?.[1]?.score === 2 && after.questions[0].correct === 2 && !after.open,
    `Second attempt: ${second.status} ${JSON.stringify(after)?.slice(0, 200)}`,
  );
  check(
    (await parent.call("x/learning/submit", { studentId: a.id, quizId: quiz.id, answers: [2] }))
      .status === 409,
    "A third attempt",
  );
  check(
    (await teacher.post(`${qpath}/questions`, { prompt: "p", choices: ["a", "b"], correct: 1 }))
      .status === 409,
    "Questions changed after answers",
  );
  check((await teacher.del(`learning/courses/${id}`)).status === 409, "Deleted with attempts");
  const progress = (await teacher.api(`learning/courses/${id}`)).body.progress.find(
    (p) => p.studentId === a.id,
  );
  check(progress?.lessonsDone === 1 && progress.quizScore === 2, JSON.stringify(progress));

  await t.open(teacher, "/learning", "teacher-courses", "Learning");
  await teacher.page.getByText(`${RUN} Fractions`).first().click();
  await t.seen(teacher.page.getByRole("heading", { name: "Progress" }), "Course not shown");
  await t.fits(teacher.page, "teacher-course");
});
