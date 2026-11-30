// End-to-end check of the library (M18): catalogue and copies, import, lending limits, renewals,
// reservations and holds, damaged and lost books, fines, the no-dues hold on a transfer
// certificate, a staff reader, the parent view, screens on a phone and permissions.
// Works on its own "qa…" records and removes them.
// Usage: SEED_PASSWORD=... node library-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [site, studio, out = "library-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node library-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const NUM = Date.now().toString().slice(-6);
const RUN = `qa${NUM}`;
const PHONE = `+91 99${NUM}11`;
const PIN = "5271";
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();

async function signIn(email, options = { ...devices["Galaxy S8"] }) {
  const ctx = await browser.newContext(options);
  const p = await ctx.newPage();
  await p.goto(`${studio}/login`);
  await p.getByLabel("Email").fill(email);
  await p.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
  await p.getByRole("button", { name: "Sign in" }).click();
  await p.waitForURL(/dashboard/, { timeout: 60000 });
  const api = async (path, o = {}) => {
    const r = await ctx.request.fetch(`${studio}/api/backend/${path}`, {
      headers: { "X-Studio": "1" },
      ...o,
    });
    const t = r.status() === 204 ? "" : await r.text();
    let body = null;
    try {
      body = t ? JSON.parse(t) : null;
    } catch {
      body = t;
    }
    return { status: r.status(), body };
  };
  const post = (path, data) => api(path, { method: "POST", data: data ?? {} });
  const put = (path, data) => api(path, { method: "PUT", data });
  const del = (path) => api(path, { method: "DELETE" });
  return { ctx, page: p, api, post, put, del };
}

const lib = await signIn("librarian@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const teacher = await signIn("teacher@greenfield.test");
let rules = null;

async function cleanup() {
  for (const s of (await admin.api("sis/students?status=ALL&q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(s.name))
      check((await admin.del(`sis/students/${s.id}`)).status < 300, `Clean-up of ${s.name}`);
  }
  for (const c of (await admin.api("comms/contacts?q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(c.name)) await admin.del(`comms/contacts/${c.id}`);
  }
  for (const t of (await lib.api("library/titles?q=qa")).body ?? []) {
    if (!/^qa\d{6} /.test(t.title)) continue;
    const d = (await lib.api(`library/titles/${t.id}`)).body;
    for (const r of d.reservations) await lib.post(`library/reservations/${r.id}/cancel`);
    for (const c of d.copies.filter((x) => x.state === "OUT"))
      await lib.post("library/returns", { accessionNo: c.accessionNo });
    if ((await lib.del(`library/titles/${t.id}`)).status >= 300) {
      for (const c of d.copies) await lib.put(`library/copies/${c.id}`, { condition: "WITHDRAWN" });
    }
  }
}

const fits = async (page, name) => {
  await page.waitForTimeout(800);
  if (await page.getByText(/Something went wrong|You do not have permission/).count())
    problems.push(`${name} shows an error`);
  const w = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  check(w <= 1, `${name} scrolls sideways by ${w}px`);
  await page.screenshot({ path: `${out}/${name}.png`, fullPage: true });
};
const seen = (locator, message) =>
  locator
    .first()
    .waitFor({ timeout: 30000 })
    .catch(() => problems.push(message));

try {
  await cleanup();
  check((await teacher.api("library/overview")).status === 403, "A teacher could run the library");
  const overview = (await lib.api("library/overview")).body;
  rules = overview?.settings;
  check(overview?.titles >= 5, "Sample catalogue is missing");
  check(
    (await lib.put("library/settings", { ...rules, studentLimit: 0 })).status === 400,
    "A limit of zero",
  );
  check(
    (
      await lib.put("library/settings", {
        studentLimit: 2,
        staffLimit: 5,
        studentDays: 14,
        staffDays: 30,
        renewals: 1,
        finePerDayPaise: 100,
        fineCapPaise: 5000,
        holdDays: 3,
      })
    ).status === 200,
    "Rules not saved",
  );

  // Catalogue.
  check((await lib.post("library/titles", { title: "" })).status === 400, "A title without a name");
  check(
    (
      await lib.post("library/titles", {
        title: "x",
        kind: "ONLINE",
        resourceUrl: "http://example.com",
      })
    ).status === 400,
    "An insecure link",
  );
  const add = async (name, copies) =>
    (
      await lib.post("library/titles", {
        title: `${RUN} ${name}`,
        authors: "Check Author",
        copies,
        pricePaise: 20000,
      })
    ).body;
  const one = await add("Single", 1);
  const two = await add("Pair", 2);
  const three = await add("Extra", 1);
  check(
    one?.copies?.length === 1 &&
      /^LIB-\d{5}$/.test(one.copies[0].accessionNo) &&
      two.copies[0].accessionNo !== two.copies[1].accessionNo,
    `Copies: ${JSON.stringify(two?.copies)}`,
  );
  const imported = await lib.post("library/import", {
    rows: [
      { title: `${RUN} Imported`, copies: 2 },
      { title: "", copies: 1 },
    ],
  });
  check(
    imported.body?.titles === 1 && imported.body.copies === 2 && imported.body.errors.length === 1,
    `Import: ${JSON.stringify(imported.body)}`,
  );
  const S = one.copies[0].accessionNo;
  const [P1, P2] = two.copies.map((c) => c.accessionNo);
  const E = three.copies[0].accessionNo;

  const sections =
    (await admin.api(`sis/sections?year=${(await admin.api("sis/settings")).body.currentYear}`))
      .body ?? [];
  const section = sections.find((s) => s.label === "Class 2 A");
  const student = async (name, guardians = []) =>
    (
      await admin.post("sis/students", {
        name: `${RUN} ${name}`,
        gender: "MALE",
        sectionId: section?.id,
        guardians,
      })
    ).body;
  const a = await student("Arjun", [{ name: `${RUN} Mother`, phone: PHONE, relation: "MOTHER" }]);
  const b = await student("Bala");
  const [aid, bid] = [a.student.id, b.student.id];
  const lend = (accessionNo, id, type = "STUDENT") =>
    lib.post("library/loans", { accessionNo, borrowerType: type, borrowerId: id });
  check(((await lib.api(`library/borrowers?q=${RUN}`)).body ?? []).length === 2, "Borrower search");

  // Lending rules.
  check((await lend("NOPE-1", aid)).status === 400, "An unknown copy was lent");
  const first = await lend(S.toLowerCase(), aid);
  check(
    first.status === 201 && first.body.loans.length === 1,
    `Lend: ${first.status} ${JSON.stringify(first.body)}`,
  );
  check((await lend(S, bid)).status === 409, "A copy was lent twice");
  check((await lend(P1, aid)).status === 201, "Second book");
  check(/already has/.test((await lend(P2, aid)).body?.detail ?? ""), "Two copies of one book");
  const third = await lend(E, aid);
  check(
    third.status === 409 && /limit of 2/.test(third.body?.detail ?? ""),
    `Limit: ${third.status} ${JSON.stringify(third.body)}`,
  );

  // Reservation and hold.
  const reserved = await lib.post("library/reservations", {
    titleId: one.title.id,
    borrowerType: "STUDENT",
    borrowerId: bid,
  });
  check(
    reserved.status === 201 && reserved.body.reservations[0]?.status === "WAITING",
    `Reserve: ${JSON.stringify(reserved.body)}`,
  );
  const loanS = first.body.loans[0].id;
  check(
    /waiting/.test((await lib.post(`library/loans/${loanS}/renew`)).body?.detail ?? ""),
    "Renewed although someone is waiting",
  );
  const back = await lib.post("library/returns", { accessionNo: S });
  check(
    back.body?.heldFor === `${RUN} Bala` && back.body.loan.fineStatus === "NONE",
    `Return: ${JSON.stringify(back.body)}`,
  );
  check((await lib.post("library/returns", { accessionNo: S })).status === 409, "Returned twice");
  const heldAway = await lend(S, aid);
  check(
    heldAway.status === 409 && /held for someone else/.test(heldAway.body?.detail ?? ""),
    `Held copy: ${JSON.stringify(heldAway.body)}`,
  );
  const collected = await lend(S, bid);
  check(
    collected.body?.reservations?.length === 0 && collected.body.loans.length === 1,
    "Collecting a reservation",
  );

  // Renewals.
  const loanP = (await lib.api(`library/borrowers/STUDENT/${aid}`)).body.loans.find(
    (l) => l.accessionNo === P1,
  );
  check((await lib.post(`library/loans/${loanP.id}/renew`)).body?.renewals === 1, "Renewal failed");
  check(
    (await lib.post(`library/loans/${loanP.id}/renew`)).status === 409,
    "Renewed beyond the allowance",
  );

  // The no-dues hold, a damaged return and a lost book.
  const templates = (await admin.api("certificates/templates")).body ?? [];
  const tc = templates.find((t) => t.kind === "TC");
  check(
    (
      await admin.post(`sis/students/${bid}/withdraw`, {
        date: new Date().toISOString().slice(0, 10),
        reason: "Automated check",
        alumni: false,
      })
    ).status < 300,
    "Could not mark the student as left",
  );
  const preview = await admin.api(`certificates/draft?templateId=${tc?.id}&studentId=${bid}`);
  check(
    JSON.stringify(preview.body).includes("Library: book(s) not returned"),
    `TC draft: ${preview.status} ${JSON.stringify(preview.body)?.slice(0, 300)}`,
  );
  const lost = await lib.post(`library/loans/${collected.body.loans[0].id}/lost`, {
    amountPaise: 20000,
  });
  check(
    lost.body?.fineStatus === "DUE" && lost.body.finePaise === 20000,
    `Lost: ${JSON.stringify(lost.body)}`,
  );
  check(
    (await lib.api(`library/titles/${one.title.id}`)).body.copies[0].state === "LOST",
    "The lost copy is still lendable",
  );
  const dues = await admin.api(`certificates/draft?templateId=${tc?.id}&studentId=${bid}`);
  check(
    JSON.stringify(dues.body).includes("fine of ₹200"),
    `TC fine: ${JSON.stringify(dues.body)?.slice(0, 300)}`,
  );
  check(
    (await lib.post(`library/loans/${lost.body.id}/fine`, { action: "WAIVED" })).status === 400,
    "Waived without a reason",
  );
  check(
    (await lib.post(`library/loans/${lost.body.id}/bill`, { headId: aid })).status === 403,
    "The librarian added to fees",
  );
  check(
    (await lib.post(`library/loans/${lost.body.id}/fine`, { action: "PAID", note: "Cash at desk" }))
      .body?.fineStatus === "PAID",
    "Payment not recorded",
  );
  check(
    (await lib.post(`library/loans/${lost.body.id}/fine`, { action: "PAID" })).status === 409,
    "Paid twice",
  );
  check(
    !JSON.stringify(
      (await admin.api(`certificates/draft?templateId=${tc?.id}&studentId=${bid}`)).body,
    ).includes("Library:"),
    "The hold stays after settling",
  );
  const spoiled = await lib.post("library/returns", { accessionNo: P1, damaged: true });
  check(spoiled.status === 200 && (await lend(P1, aid)).status === 409, "A damaged copy was lent");
  check(
    (await lib.del(`library/titles/${two.title.id}`)).status === 409,
    "A title with history was deleted",
  );

  // Staff reader.
  const my = await teacher.api("my-library");
  check(my.status === 200, `My library: ${my.status}`);
  const found = (await teacher.api(`my-library/search?q=${RUN}`)).body ?? [];
  check(
    found.length >= 3 && !JSON.stringify(found).includes("Arjun"),
    "Staff search shows borrowers or too little",
  );
  const mineAfter = await teacher.post("my-library/reservations", { titleId: three.title.id });
  const hold = mineAfter.body?.reservations?.find((r) => r.titleId === three.title.id);
  check(
    hold?.status === "READY",
    `Staff reservation: ${mineAfter.status} ${JSON.stringify(mineAfter.body)?.slice(0, 200)}`,
  );

  // Parent portal.
  const invite = await admin.post(`portal/guardians/${a.guardians[0].guardianId}/invite`);
  const parent = await browser.newContext({ ...devices["Galaxy S8"] });
  const setup = await parent.request.post(`${site}/api/portal/setup`, {
    headers: { "X-Portal": "1" },
    data: { code: invite.body?.link?.split("code=")[1], phone: PHONE, pin: PIN },
  });
  check(
    setup.ok(),
    `Parent setup: ${setup.status()} (set-up is limited to a few times in a quarter of an hour)`,
  );
  const pp = await parent.newPage();
  await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
  const sec = pp.locator('section[aria-labelledby="libr"]');
  await seen(sec.getByText(`No books taken.`), "The parent view is wrong");
  await sec.getByLabel("Find a book").fill(`${RUN} Imported`);
  await sec.getByRole("button", { name: "Search" }).click();
  await sec.getByRole("button", { name: `Reserve ${RUN} Imported` }).click({ timeout: 30000 });
  await seen(sec.getByText(/ready to collect until/), "The reservation did not show");
  await fits(pp, "portal");
  const other = await parent.request.post(`${site}/api/portal/library/reserve`, {
    headers: { "X-Portal": "1" },
    data: { studentId: bid, titleId: three.title.id },
  });
  check(other.status() === 404, "A parent reserved for another child");
  const teacherCancel = await parent.request.post(
    `${site}/api/portal/library/reservations/${hold?.id}/cancel`,
    { headers: { "X-Portal": "1" }, data: {} },
  );
  check(teacherCancel.status() === 404, "A parent cancelled someone else's reservation");
  await sec.getByRole("button", { name: `Cancel reservation of ${RUN} Imported` }).click();
  await sec
    .getByText(/ready to collect until/)
    .waitFor({ state: "detached", timeout: 30000 })
    .catch(() => problems.push("Cancelling did not work"));
  if (hold)
    check(
      (await teacher.post(`my-library/reservations/${hold.id}/cancel`)).status === 200,
      "The teacher cannot cancel",
    );

  // The desk, on a phone.
  const p = lib.page;
  await p.goto(`${studio}/library`, { waitUntil: "networkidle" });
  await p.getByLabel("Borrower's name, admission number or employee code").fill(`${RUN} Arjun`);
  await p.getByRole("button", { name: new RegExp(`${RUN} Arjun`) }).click({ timeout: 30000 });
  await p.getByLabel("Accession number to lend").fill(E);
  await p.getByRole("button", { name: "Lend", exact: true }).click();
  await seen(p.getByRole("button", { name: `Renew ${E}` }), "The loan from the screen is missing");
  await fits(p, "desk-lend");
  await p.getByLabel("Accession number being returned").fill(E);
  await p.getByRole("button", { name: "Return", exact: true }).click();
  await seen(
    p.getByText(`${RUN} Extra returned by ${RUN} Arjun`),
    "The return from the screen failed",
  );
  await p.getByRole("button", { name: "Catalogue" }).click();
  await p.getByLabel(/Search by title/).fill(`${RUN} Pair`);
  await p.getByRole("button", { name: new RegExp(`${RUN} Pair`) }).click({ timeout: 30000 });
  await seen(p.getByText("Print labels"), "The title page is missing");
  await fits(p, "title");
  await p.goto(`${studio}/print/library-labels?title=${two.title.id}`, {
    waitUntil: "networkidle",
  });
  await seen(p.getByText(P2), "Labels did not print");
  await fits(p, "labels");
  await p.goto(`${studio}/library`, { waitUntil: "networkidle" });
  await p.getByRole("button", { name: "Overdue & fines" }).click();
  await seen(
    p.getByRole("heading", { name: /Overdue books \([1-9]/ }),
    "The sample overdue book is missing",
  );
  await fits(p, "dues");
  const reminded = await lib.post("library/reminders");
  check(reminded.status === 200, `Reminders: ${reminded.status}`);
  await teacher.page.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await seen(
    teacher.page.getByRole("heading", { name: "My library" }),
    "The staff library card is missing",
  );
  await fits(teacher.page, "my-library");
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  if (rules) await lib.put("library/settings", rules);
  await cleanup().catch((e) => problems.push(`Clean-up failed: ${e.message}`));
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
