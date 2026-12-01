// End-to-end check of IT assets (M42): device register, loans to staff and students with
// acceptance, returns, personal devices under the rules, the help desk, the parent portal, screens
// and permissions. Loan history is kept by design: the check retires its "QA…" devices and renames
// a test student who borrowed one.
// Usage: SEED_PASSWORD=... node it-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("it");
const { check, RUN } = t;
const admin = await t.admin();
const it = await t.signIn("itadmin@greenfield.test");
const teacher = await t.signIn("teacher@greenfield.test");

async function cleanup() {
  const desk = (await it.api("it")).body;
  for (const l of desk?.openLoans ?? [])
    if (l.tag.startsWith("QA"))
      await it.post(`it/loans/${l.id}/return`, { conditionIn: "Automated check" });
  for (const d of desk?.devices ?? [])
    if (d.tag.startsWith("QA") && d.condition !== "RETIRED")
      await it.put(`it/devices/${d.id}`, { ...d, condition: "RETIRED" });
  for (const p of (await teacher.api("it/mine")).body?.personal ?? [])
    if (p.model.startsWith("qa")) await teacher.del(`it/mine/personal/${p.id}`);
  for (const t2 of desk?.tickets ?? [])
    if (t2.title.startsWith("qa") && t2.status !== "RESOLVED")
      await it.post(`it/requests/${t2.id}`, { status: "RESOLVED", reply: "Automated check" });
  for (const s of (await admin.api("sis/students?status=ALL&q=qa")).body ?? []) {
    if (!/^qa\d{6} /.test(s.name)) continue;
    if ((await admin.del(`sis/students/${s.id}`)).status !== 409) continue;
    const full = (await admin.api(`sis/students/${s.id}`)).body?.student;
    await admin.put(`sis/students/${s.id}`, { ...full, name: `Device test ${s.name.slice(2, 8)}` });
    await admin.post(`sis/students/${s.id}/withdraw`, {
      date: t.today,
      reason: "Automated check",
      alumni: false,
    });
  }
  for (const c of (await admin.api("comms/contacts?q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(c.name)) await admin.del(`comms/contacts/${c.id}`);
  }
}

await t.run(cleanup, async () => {
  check((await teacher.api("it")).status === 403, "A teacher saw the register");
  const a = await t.student(admin, "Meena", { parent: true });
  const add = async (tag) =>
    (
      await it.post("it/devices", { tag, kind: "TABLET", model: `${RUN} tablet` })
    ).body?.devices?.find((d) => d.tag === tag.toUpperCase());
  const one = await add(`${RUN}-1`);
  const two = await add(`${RUN}-2`);
  check(one && two, "Devices not registered");
  check(
    (await it.post("it/devices", { tag: `${RUN}-1`, kind: "TABLET", model: "x" })).status === 409,
    "A duplicate tag",
  );
  check(
    (await it.post(`it/devices/${one.id}/lend`, { conditionOut: "ok" })).status === 400,
    "Lent to nobody",
  );
  const lent = await it.post(`it/devices/${one.id}/lend`, {
    studentId: a.id,
    conditionOut: "Good, with charger",
    dueOn: t.addDays(t.today, 30),
  });
  const loan = lent.body?.openLoans?.find((l) => l.deviceId === one.id);
  check(!!loan, `Lend: ${lent.status}`);
  check(
    (await it.post(`it/devices/${one.id}/lend`, { studentId: a.id, conditionOut: "x" })).status ===
      409,
    "Lent twice",
  );
  check(
    (await it.put(`it/devices/${one.id}`, { ...one, condition: "RETIRED" })).status === 409,
    "Retired while on loan",
  );

  const parent = await t.parent(admin, a.guardianId);
  await parent.home("parent-devices");
  await parent.page.getByRole("button", { name: "We received it and accept the rules" }).click();
  await t.seen(parent.page.getByText(`Accepted by ${RUN} Mother`), "Acceptance not shown");
  check(
    (await parent.call("x/devices/accept", { studentId: a.id, loanId: loan.id })).status === 409,
    "Accepted twice",
  );
  check(
    (
      await parent.call("x/devices/register", {
        studentId: a.id,
        kind: "PHONE",
        model: `${RUN} phone`,
      })
    ).status === 400,
    "Registered without accepting the rules",
  );
  await parent.page.getByText("Register your child's own device").click();
  const form = parent.page.getByRole("form", { name: `Own device of ${a.name}` });
  await form.getByLabel("Make and model").fill(`${RUN} own tablet`);
  await form.getByLabel("We accept the device rules").check();
  await form.getByRole("button", { name: "Register device" }).click();
  await t.seen(parent.page.getByText(`${RUN} own tablet`), "Registration not shown");
  await t.fits(parent.page, "parent-own-device");

  // A staff loan and acceptance.
  const staff = (await it.api("it")).body.staff.find((s) => s.name === "Anita Desai");
  await it.post(`it/devices/${two.id}/lend`, { userId: staff?.userId, conditionOut: "Good" });
  const mine = (await teacher.api("it/mine")).body;
  const own = mine?.loans?.find((l) => l.deviceId === two.id);
  const accepted = await teacher.post(`it/mine/loans/${own?.id}/accept`);
  check(!!accepted.body?.loans?.find((l) => l.id === own?.id)?.acceptedBy, "Staff acceptance");
  check(
    (
      await teacher.post("it/mine/personal", {
        kind: "LAPTOP",
        model: `${RUN} laptop`,
        mac: "zz",
        accept: true,
      })
    ).status === 400,
    "A bad MAC address",
  );
  await teacher.post("it/mine/personal", {
    kind: "LAPTOP",
    model: `${RUN} laptop`,
    mac: "aa-bb-cc-11-22-33",
    accept: true,
  });
  const device = (await it.api("it")).body.personal.find((p) => p.model === `${RUN} laptop`);
  check(device?.mac === "AA:BB:CC:11:22:33", `MAC: ${device?.mac}`);
  await it.post(`it/personal/${device.id}`, { status: "APPROVED" });

  const raised = await teacher.post("it/mine/requests", {
    title: `${RUN} projector dark`,
    urgent: true,
  });
  const ticket = raised.body?.tickets?.find((x) => x.title === `${RUN} projector dark`);
  check(
    (await it.post(`it/requests/${ticket?.id}`, { status: "RESOLVED" })).status === 400,
    "Resolved without a reply",
  );
  await it.post(`it/requests/${ticket?.id}`, { status: "RESOLVED", reply: "Cable replaced" });

  check((await admin.del(`sis/students/${a.id}`)).status === 409, "Deleted a borrower");
  const back = await it.post(`it/loans/${loan.id}/return`, {
    conditionIn: "Screen cracked",
    condition: "REPAIR",
  });
  check(back.body?.devices?.find((d) => d.id === one.id)?.condition === "REPAIR", "Return");
  check(
    (await it.post(`it/loans/${loan.id}/return`, { conditionIn: "x" })).status === 409,
    "Returned twice",
  );

  await t.open(teacher, "/it", "teacher-it", "IT desk");
  await t.seen(teacher.page.getByText("Cable replaced"), "Reply not shown");
  await t.open(it, "/it", "it-requests", "IT desk");
  await it.page.getByRole("button", { name: "Devices & loans" }).click();
  await t.seen(it.page.getByText(`${RUN.toUpperCase()}-2 · ${RUN} tablet`), "Device not shown");
  await t.fits(it.page, "it-devices");
});
