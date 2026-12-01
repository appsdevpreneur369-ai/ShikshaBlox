// End-to-end check of alumni (M25): the website page, registration with consent, checking by the
// office, events with replies and a limit, mentoring, gifts, the contact list, screens and
// permissions. Gift records are kept by design (cancelled); the "qa…" people and events are
// removed or hidden.
// Usage: SEED_PASSWORD=... node alumni-check.mjs <school site url> <studio url> [outDir]
import { devices } from "@playwright/test";
import { start } from "./lib/check.mjs";

const t = await start("alumni");
const { check, RUN, NUM } = t;
const admin = await t.admin();
const teacher = await t.signIn("teacher@greenfield.test");
const visitor = await t.browser.newContext({ ...devices["Galaxy S8"] });

async function cleanup() {
  for (const p of (await admin.api("pages")).body ?? [])
    if (p.slug === "alumni" && p.title.startsWith("qa")) {
      await admin.post(`pages/${p.id}/unpublish`);
      await admin.del(`pages/${p.id}`);
    }
  const home = (await admin.api("alumni")).body;
  for (const a of home?.alumni ?? [])
    if (a.name.startsWith("qa")) await admin.del(`alumni/people/${a.id}`);
  for (const g of home?.gifts ?? [])
    if (g.donor.startsWith("qa") && g.status !== "CANCELLED")
      await admin.post(`alumni/gifts/${g.id}/cancel`);
  for (const e of home?.events ?? [])
    if (e.title.startsWith("qa") && e.published)
      await admin.put(`alumni/events/${e.id}`, {
        title: e.title,
        startsAt: "2000-01-01T10:00",
        published: false,
      });
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await teacher.api("alumni")).status === 403, "A teacher saw alumni");
  const made = await admin.post("alumni/events", {
    title: `${RUN} Reunion`,
    startsAt: `${t.addDays(t.today, 20)}T17:00`,
    capacity: 3,
    published: true,
  });
  const event = made.body?.events?.find((e) => e.title === `${RUN} Reunion`);
  check(made.status === 201 && !!event, `Event: ${made.status}`);

  const send = (path, data) => visitor.request.post(`${t.site}/api/alumni/${path}`, { data });
  check(
    (
      await send("register", { name: `${RUN} x`, batchYear: 2010, phone: "+91 90000 11111" })
    ).status() === 400,
    "Registered without consent",
  );
  check((await send("nonsense", {})).status() === 404, "The bridge forwards anything");

  // A school's own "alumni" page introduces the forms.
  let ownTitle = null;
  if (!(await admin.api("pages")).body.some((p) => p.slug === "alumni")) {
    ownTitle = `${RUN} Old students`;
    const own = await admin.post("pages", { slug: "alumni", title: ownTitle });
    check(own.status === 201, `Own page: ${own.status}`);
    const live = await admin.post(`pages/${own.body.id}/publish`, {});
    check(live.status === 200, `Publish: ${live.status} ${JSON.stringify(live.body)}`);
  }

  const page = await visitor.newPage();
  await page.goto(`${t.site}/alumni`);
  await t.seen(page.getByRole("heading", { name: "Register as an alumnus" }), "No alumni page");
  if (ownTitle)
    await t.seen(page.getByRole("heading", { name: ownTitle }), "The school's page was lost");
  // The page may be cached for a minute before a new event appears.
  for (let i = 0; i < 6 && !(await page.getByText(`${RUN} Reunion`).count()); i++) {
    await page.waitForTimeout(15000);
    await page.reload();
  }
  const form = page.getByRole("form", { name: "Alumni registration" });
  await form.getByLabel("Full name (as on school records)").fill(`${RUN} Former`);
  await form.getByLabel("Year you left").fill("2012");
  await form.getByLabel("Telephone").fill(`+91 98${NUM}22`);
  await form.getByLabel(/may send me alumni news/).check();
  await form.getByLabel(/I agree that the school keeps/).check();
  await form.getByRole("button", { name: "Register" }).click();
  await t.seen(page.getByText("The school will check your details."), "Registration not confirmed");
  await page.getByText("I am coming").first().click();
  const reply = page.getByRole("form", { name: `Reply for ${RUN} Reunion` });
  await reply.getByLabel("Your name").fill(`${RUN} Former`);
  await reply.getByLabel("Telephone").fill(`+91 98${NUM}22`);
  await reply.getByLabel(/Guests/).fill("1");
  await reply.getByRole("button", { name: "Send" }).click();
  await t.seen(page.getByText("We have noted that you are coming."), "Reply not confirmed");
  await t.fits(page, "public-alumni");

  check(
    (
      await send(`events/${event.id}/replies`, {
        name: `${RUN} Other`,
        phone: "+91 90000 22222",
        guests: 1,
      })
    ).status() === 409,
    "Over the places",
  );
  const replies = (await admin.api(`alumni/events/${event.id}/replies`)).body;
  check(replies?.length === 1 && replies[0].guests === 1, `Replies: ${JSON.stringify(replies)}`);

  let home = (await admin.api("alumni")).body;
  const person = home.alumni.find((a) => a.name === `${RUN} Former`);
  check(person?.status === "PENDING", `Pending: ${person?.status}`);
  const contacts = async () => (await admin.api("alumni/contacts.csv")).body.csv;
  check(!(await contacts()).includes(`${RUN} Former`), "An unchecked person is on the list");
  const student = await t.student(admin, "Sana");
  check(
    (await admin.post("alumni/mentoring", { alumId: person.id, studentId: student.id, topic: "x" }))
      .status === 409,
    "Paired with an unchecked person",
  );
  await admin.post(`alumni/people/${person.id}/decide`, { verify: true });
  check((await contacts()).includes(`${RUN} Former`), "Not on the contact list");
  const paired = await admin.post("alumni/mentoring", {
    alumId: person.id,
    studentId: student.id,
    topic: `${RUN} careers`,
  });
  check(paired.status === 201, `Pairing: ${paired.status}`);

  const gift = await admin.post("alumni/gifts", {
    donor: `${RUN} Former`,
    amountPaise: 500000,
    purpose: "Library books",
    status: "PLEDGED",
  });
  const g = gift.body.gifts.find((x) => x.donor === `${RUN} Former`);
  const before = gift.body.receivedPaise;
  const received = await admin.post(`alumni/gifts/${g.id}/received`);
  check(received.body?.receivedPaise === before + 500000, "Total received");
  check((await admin.post(`alumni/gifts/${g.id}/received`)).status === 409, "Received twice");

  await t.open(admin, "/alumni", "admin-people", "Alumni");
  await t.seen(admin.page.getByText(`${RUN} Former · 2012`), "Person not shown");
  await admin.page.getByRole("button", { name: "Gifts" }).click();
  await t.fits(admin.page, "admin-gifts");
  await visitor.close();
});
