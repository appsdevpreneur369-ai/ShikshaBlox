// End-to-end check of university and career counselling (M37): records, private notes, the
// shortlist and application steps, one accepted place, documents that need the family's consent,
// staff answering requests, the survey and consent from the family portal, outcomes, screens and
// permissions. Works on its own "qa…" students and removes them.
// Usage: SEED_PASSWORD=... node guidance-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("guidance");
const { check, RUN } = t;
const admin = await t.admin();
const counsellor = await t.signIn("counsellor@greenfield.test", {
  viewport: { width: 1280, height: 900 },
});
const teacher = await t.signIn("teacher@greenfield.test");

await t.run(
  () => t.removeStudents(admin),
  async () => {
    check((await teacher.api("guidance")).status === 403, "A teacher saw counselling records");
    const a = await t.student(admin, "Uma", { parent: true });
    const opened = await counsellor.post("guidance/students", { studentId: a.id });
    check(opened.status === 200, `Start: ${opened.status}`);
    const base = `guidance/students/${a.id}`;
    const file = async () => (await counsellor.api(base)).body;
    await counsellor.put(base, { intended: `${RUN} design`, privateNote: `${RUN} secret note` });
    await counsellor.post(`${base}/meetings`, {
      kind: "ONE_TO_ONE",
      summary: `${RUN} talked about courses`,
      privateNote: `${RUN} secret meeting`,
      nextStep: `${RUN} read two prospectuses`,
      nextStepDue: t.addDays(t.today, 7),
    });
    for (const [name, band] of [
      [`${RUN} North University`, "REACH"],
      [`${RUN} South College`, "SAFETY"],
    ])
      await counsellor.post(`${base}/choices`, {
        university: name,
        course: "Design",
        country: "India",
        band,
        deadline: t.addDays(t.today, 20),
      });
    let s = await file();
    const [north, south] = ["North", "South"].map((n) =>
      s.choices.find((c) => c.university.includes(n)),
    );
    const move = (id, status, extra = {}) =>
      counsellor.post(`guidance/choices/${id}/status`, { status, ...extra });
    check((await move(north.id, "OFFER")).status === 409, "An offer before applying");
    for (const c of [north, south]) {
      await move(c.id, "APPLYING");
      await move(c.id, "SUBMITTED");
    }
    check((await counsellor.del(`guidance/choices/${north.id}`)).status === 409, "Removed");
    await move(north.id, "CONDITIONAL", { conditions: `${RUN} 85% overall` });
    await move(south.id, "OFFER");
    check((await move(north.id, "ACCEPTED")).status === 200, "Could not accept");
    check((await move(south.id, "ACCEPTED")).status === 409, "Two accepted places");

    // A recommendation asked of a teacher: nothing is sent without consent.
    const teacherId = (await counsellor.api("guidance")).body.staff.find(
      (p) => p.name === "Anita Desai",
    )?.id;
    await counsellor.post(`${base}/documents`, {
      kind: "TEACHER_RECOMMENDATION",
      choiceId: north.id,
      assignedTo: teacherId,
      dueOn: t.addDays(t.today, 10),
    });
    const asked = (await teacher.api("guidance/my-requests")).body?.find(
      (r) => r.student === a.name,
    );
    check(!!asked, "The teacher does not see the request");
    check(!JSON.stringify(asked).includes("secret"), "A private note reached the teacher");
    check(
      (await teacher.post(`guidance/my-requests/${asked.id}`, { status: "SENT" })).status === 409,
      "Sent without consent",
    );
    check(
      (await admin.post(`guidance/my-requests/${asked.id}`, { status: "SENT" })).status === 404,
      "Someone else answered the request",
    );

    const family = await t.parent(admin, a.guardianId);
    const view = async () => (await family.call("x/guidance")).body?.data;
    const seen = await view();
    check(
      seen?.children?.[0]?.places?.length === 2 && !JSON.stringify(seen).includes("secret"),
      `Family view: ${JSON.stringify(seen)?.slice(0, 300)}`,
    );
    check(
      (await family.call("x/guidance/survey", { studentId: a.id, answers: [1, 2] })).status === 400,
      "A half survey was accepted",
    );
    await family.home("family-guidance");
    await family.page.getByRole("heading", { name: "Universities and careers" }).waitFor();
    await family.page.locator('section[aria-labelledby="guidance"] summary').first().click();
    await family.page.getByRole("button", { name: "I agree" }).click();
    await t.seen(family.page.getByText(/You agreed on/), "Consent not shown");
    await family.page.getByRole("button", { name: "Start the survey" }).click();
    const survey = family.page.getByRole("form", { name: `Interest survey for ${a.name}` });
    const groups = survey.getByRole("group");
    for (let i = 0; i < (await groups.count()); i++)
      await groups
        .nth(i)
        .getByLabel(i % 6 === 2 ? "5" : "2", { exact: true })
        .check();
    await survey.getByRole("button", { name: "Send answers" }).click();
    await t.seen(family.page.getByText(/Strongest interests: Creating/), "Survey not scored");
    await t.fits(family.page, "family-survey");

    await t.open(teacher, "/my-work", "teacher-request", "My work");
    await teacher.page
      .getByRole("button", { name: `Sent Teacher recommendation for ${a.name}` })
      .click();
    await t.seen(teacher.page.getByText("Sent", { exact: true }), "Not marked sent");
    await t.fits(teacher.page, "teacher-sent");
    s = await file();
    check(s.documents[0].status === "SENT" && s.profile.interests[0].code === "CREATIVE", "File");

    const outcomes = (await counsellor.api("guidance/outcomes")).body;
    check(
      outcomes?.accepted?.some((d) => d.university === north.university),
      "Destination missing",
    );
    check(
      (await counsellor.api("guidance/outcomes.csv")).body.csv.includes(south.university),
      "CSV",
    );
    await t.open(counsellor, "/guidance", "counsellor", "Universities & careers");
    await counsellor.page.getByRole("button", { name: `Open ${a.name}` }).click();
    await t.seen(counsellor.page.getByText(`${RUN} 85% overall`), "Conditions not shown");
    await t.fits(counsellor.page, "counsellor-file");
  },
);
