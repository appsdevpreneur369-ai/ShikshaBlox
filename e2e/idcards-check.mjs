// End-to-end check of digital ID cards (M44): designs, photographs (one and many), issuing a batch,
// printing, the vendor spreadsheet data, checking by code, address, serial and chip number, the
// public page behind the QR code, blocking, replacing and charges, the library desk, staff and
// parent digital IDs, screens on a phone and permissions.
// Works on its own "qa…" students and removes them; it puts the card design back.
// Usage: SEED_PASSWORD=... node idcards-check.mjs <school site url> <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";
import path from "node:path";
import { deflateSync, crc32 } from "node:zlib";

const [site, studio, out = "idcards-shots"] = process.argv
  .slice(2)
  .map((s) => s?.replace(/\/$/, ""));
if (!site || !studio)
  throw new Error("usage: node idcards-check.mjs <site url> <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const NUM = Date.now().toString().slice(-6);
const RUN = `qa${NUM}`;
const PHONE = `+91 90${NUM}77`;
const PIN = "4836";
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();

/** A small plain picture, made here so that the check carries no photographs. */
function png(width = 60, height = 80) {
  const chunk = (type, data) => {
    const body = Buffer.concat([Buffer.from(type), data]);
    const outBuf = Buffer.alloc(body.length + 8);
    outBuf.writeUInt32BE(data.length, 0);
    body.copy(outBuf, 4);
    outBuf.writeUInt32BE(crc32(body), body.length + 4);
    return outBuf;
  };
  const head = Buffer.alloc(13);
  head.writeUInt32BE(width, 0);
  head.writeUInt32BE(height, 4);
  head[8] = 8;
  head[9] = 2;
  const row = Buffer.concat([Buffer.from([0]), Buffer.alloc(width * 3, 150)]);
  const pixels = Buffer.concat(Array.from({ length: height }, () => row));
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", head),
    chunk("IDAT", deflateSync(pixels)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

async function signIn(email, options = { ...devices["Galaxy S8"] }) {
  const ctx = await browser.newContext(options);
  const p = await ctx.newPage();
  await p.goto(`${studio}/login`);
  await p.getByLabel("Email").fill(email);
  await p.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
  await p.getByRole("button", { name: "Sign in" }).click();
  await p.waitForURL(/dashboard/, { timeout: 60000 });
  const api = async (url, o = {}) => {
    const r = await ctx.request.fetch(`${studio}/api/backend/${url}`, {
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
  const post = (url, data) => api(url, { method: "POST", data: data ?? {} });
  const put = (url, data) => api(url, { method: "PUT", data });
  const del = (url) => api(url, { method: "DELETE" });
  const upload = (url, multipart) => api(url, { method: "POST", multipart });
  return { ctx, page: p, api, post, put, del, upload };
}

const office = await signIn("reception@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const guard = await signIn("security@greenfield.test");
const teacher = await signIn("teacher@greenfield.test");
const lib = await signIn("librarian@greenfield.test");
let design = null;

async function cleanup() {
  for (const s of (await admin.api("sis/students?status=ALL&q=qa")).body ?? []) {
    if (!/^qa\d{6} /.test(s.name)) continue;
    await office.del(`id-cards/photos/STUDENT/${s.id}`);
    check((await admin.del(`sis/students/${s.id}`)).status < 300, `Clean-up of ${s.name}`);
  }
  for (const c of (await admin.api("comms/contacts?q=qa")).body ?? []) {
    if (/^qa\d{6} /.test(c.name)) await admin.del(`comms/contacts/${c.id}`);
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
  check((await teacher.api("id-cards/groups")).status === 403, "A teacher could manage ID cards");
  check((await guard.api("id-cards/groups")).status === 403, "The guard could manage ID cards");
  const designs = (await office.api("id-cards/designs")).body;
  design = designs?.find((d) => d.holderType === "STUDENT");
  check(!!design, "No student card design");
  check(
    (await office.put("id-cards/designs/STUDENT", { ...design, accent: "red" })).status === 400,
    "A bad colour",
  );
  check(
    (
      await office.put("id-cards/designs/STUDENT", {
        ...design,
        layout: "PORTRAIT",
        replacementPaise: 5000,
        validUntil: "2020-01-01",
      })
    ).status === 200,
    "Design not saved",
  );

  const sections =
    (await admin.api(`sis/sections?year=${(await admin.api("sis/settings")).body.currentYear}`))
      .body ?? [];
  const section = sections.find((s) => s.label === "Class 2 A");
  const student = async (name, guardians = []) =>
    (
      await admin.post("sis/students", {
        name: `${RUN} ${name}`,
        gender: "FEMALE",
        bloodGroup: "B+",
        sectionId: section?.id,
        guardians,
      })
    ).body;
  const a = await student("Isha", [{ name: `${RUN} Mother`, phone: PHONE, relation: "MOTHER" }]);
  const b = await student("Jaya");
  const [aid, bid] = [a.student.id, b.student.id];

  // Photographs.
  const picture = { name: "photo.png", mimeType: "image/png", buffer: png() };
  check(
    (
      await office.upload(`id-cards/photos/STUDENT/${aid}`, {
        photo: {
          name: "a.png",
          mimeType: "image/png",
          buffer: Buffer.from("%PDF-1.4 not a photo"),
        },
      })
    ).status === 400,
    "A PDF was taken as a photograph",
  );
  check(
    (await office.upload(`id-cards/photos/STUDENT/${aid}`, { photo: picture })).status === 204,
    "Photograph not saved",
  );
  const named = `${b.student.admissionNo.replaceAll("/", "-")}.png`;
  const many = await office.upload("id-cards/photos/STUDENT", {
    photos: { ...picture, name: named },
  });
  check(many.body?.saved === 1, `Upload by number: ${many.status} ${JSON.stringify(many.body)}`);
  const unknown = await office.upload("id-cards/photos/STUDENT", {
    photos: { ...picture, name: "NOBODY-9999.png" },
  });
  check(
    unknown.body?.saved === 0 && unknown.body.problems.length === 1,
    "An unknown number was accepted",
  );
  await office.del(`id-cards/photos/STUDENT/${bid}`);

  // Issue.
  const batch = { holderType: "STUDENT", holderIds: [aid, bid], label: `${RUN} batch` };
  check(
    /validity date/.test((await office.post("id-cards/batches", batch)).body?.detail ?? ""),
    "Issued on an expired design",
  );
  await office.put("id-cards/designs/STUDENT", {
    ...design,
    replacementPaise: 5000,
    validUntil: null,
  });
  const issued = await office.post("id-cards/batches", batch);
  check(
    issued.status === 201 &&
      issued.body.issued === 1 &&
      /no photograph/.test(issued.body.skipped?.[0] ?? ""),
    `Issue: ${issued.status} ${JSON.stringify(issued.body)}`,
  );
  const again = await office.post("id-cards/batches", { ...batch, holderIds: [aid] });
  check(
    again.status === 409 && /already has a card/.test(again.body?.detail ?? ""),
    "A second working card",
  );
  check(
    (await office.post("id-cards/batches", { ...batch, holderIds: [bid], withoutPhoto: true })).body
      ?.issued === 1,
    "Issue without a photograph",
  );
  const sheet = (await office.api(`id-cards/batches/${issued.body.batchId}`)).body;
  const card = sheet?.cards?.[0];
  check(
    card &&
      /^ID-\d{6}$/.test(card.serial) &&
      card.verifyUrl.endsWith(`/id/${card.code}`) &&
      card.bloodGroup === "B+" &&
      card.photoUrl &&
      !card.problem,
    `Card: ${JSON.stringify(card)?.slice(0, 400)}`,
  );
  const photo = await office.ctx.request.get(new URL(card.photoUrl, studio).toString());
  check(photo.ok(), `The photograph cannot be loaded: ${photo.status()}`);

  // Checking.
  for (const typed of [card.code, card.verifyUrl, card.serial.toLowerCase()]) {
    check(
      (await guard.api(`id-cards/lookup?q=${encodeURIComponent(typed)}`)).body?.id === card.id,
      `Lookup by ${typed}`,
    );
  }
  check(
    (await teacher.api(`id-cards/lookup?q=${card.code}`)).status === 403,
    "A teacher could look up a card",
  );
  check(
    (await office.put(`id-cards/cards/${card.id}/chip`, { rfid: `04:${NUM}:aa` })).body?.rfid ===
      `04${NUM}AA`,
    "Chip number not saved",
  );
  check((await guard.api(`id-cards/lookup?q=04${NUM}aa`)).body?.id === card.id, "Lookup by chip");
  const other = (
    await office.api(`id-cards/roster?type=STUDENT&sectionId=${section.id}`)
  ).body.find((p) => p.id === bid);
  check(
    (await office.put(`id-cards/cards/${other.cardId}/chip`, { rfid: `04${NUM}AA` })).status ===
      409,
    "One chip on two cards",
  );
  const desk =
    (await lib.api(`library/borrowers?q=${encodeURIComponent(card.verifyUrl)}`)).body ?? [];
  check(desk.length === 1 && desk[0].id === aid, `Library desk by card: ${JSON.stringify(desk)}`);

  // The page behind the QR code.
  const pub = await browser.newContext({ ...devices["Galaxy S8"] });
  const pubPage = await pub.newPage();
  const local = `${site}/id/${card.code}`;
  await pubPage.goto(local, { waitUntil: "networkidle" });
  await seen(
    pubPage.getByText("This is a current school identity card."),
    "The public check failed",
  );
  check(!(await pubPage.content()).includes(`${RUN} Isha`), "The public page names the holder");
  await fits(pubPage, "public");

  // The parent.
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
  const stranger = await parent.request.post(`${site}/api/portal/id-cards/lost`, {
    headers: { "X-Portal": "1" },
    data: { studentId: bid },
  });
  check(stranger.status() === 404, "A parent blocked another child's card");
  const pp = await parent.newPage();
  await pp.goto(`${site}/parent`, { waitUntil: "networkidle" });
  const sec = pp.locator('section[aria-labelledby="idc"]');
  await seen(sec.getByText(card.serial), "The digital ID is missing");
  await seen(
    sec.getByRole("img", { name: "QR code of this card" }),
    "The digital ID has no QR code",
  );
  await sec.screenshot({ path: `${out}/portal-card.png` }).catch(() => {});
  await fits(pp, "portal");
  await sec.getByRole("button", { name: /Report .* lost/ }).click();
  await sec.getByRole("button", { name: "Yes, block this card" }).click();
  await seen(pp.getByText(/The card has been blocked/), "Reporting lost failed");
  await pubPage.reload({ waitUntil: "networkidle" });
  await seen(pubPage.getByText("This card has been blocked."), "A blocked card still passes");

  // Replacement and charges.
  check(
    (await office.post(`id-cards/cards/${card.id}/block`, { reason: "x" })).status === 409,
    "Blocked twice",
  );
  const fresh = await office.post(`id-cards/cards/${card.id}/replace`, { charge: true });
  check(
    fresh.status === 201 &&
      fresh.body.serial !== card.serial &&
      fresh.body.code !== card.code &&
      fresh.body.feeStatus === "DUE" &&
      fresh.body.feePaise === 5000,
    `Replace: ${fresh.status} ${JSON.stringify(fresh.body)?.slice(0, 300)}`,
  );
  check(
    (await office.post(`id-cards/cards/${card.id}/replace`, { charge: false })).status === 409,
    "Replaced twice",
  );
  check(
    (await office.post(`id-cards/cards/${fresh.body.id}/bill`, { headId: aid })).status === 403,
    "The front office added to fees",
  );

  // Screens.
  const p = office.page;
  await p.goto(`${studio}/id-cards`, { waitUntil: "networkidle" });
  await p.getByLabel("Whose cards?").selectOption({ label: "Class 2 A" }, { timeout: 30000 });
  await p
    .getByLabel(`Photograph of ${RUN} Jaya`)
    .setInputFiles({ ...picture, name: path.basename(named) });
  await seen(p.getByText("Photograph saved"), "Uploading from the screen failed");
  await fits(p, "issue");
  await p.getByRole("button", { name: "Replacement charges" }).click();
  await p.getByRole("button", { name: `Charge paid by ${RUN} Isha` }).click({ timeout: 30000 });
  await seen(p.getByText("Marked paid"), "The charge was not settled");
  await p.getByRole("button", { name: "Card design" }).click();
  await seen(
    p.getByRole("button", { name: "Save student card design" }),
    "The design screen is missing",
  );
  await fits(p, "design");
  await p.goto(`${studio}/print/id-cards?batch=${issued.body.batchId}`, {
    waitUntil: "networkidle",
  });
  await seen(p.getByText(/0 cards|1 card/), "The batch did not open");
  await p.goto(`${studio}/print/id-cards?card=${fresh.body.id}`, { waitUntil: "networkidle" });
  await seen(p.getByRole("article", { name: `ID card of ${RUN} Isha` }), "The card did not print");
  await seen(
    p.getByRole("img", { name: "QR code to check this card" }),
    "The printed card has no QR code",
  );
  await fits(p, "print");
  const g = guard.page;
  await g.goto(`${studio}/id-cards`, { waitUntil: "networkidle" });
  check(
    (await g.getByRole("button", { name: "Card design" }).count()) === 0,
    "The guard sees design screens",
  );
  await g.getByLabel("Scan the card, or type its number").fill(card.serial);
  await g.getByRole("button", { name: "Check", exact: true }).click();
  await seen(g.getByText("This card has been replaced by a newer one."), "The guard is not warned");
  await fits(g, "check");
  await teacher.page.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await seen(
    teacher.page.getByRole("heading", { name: "My ID card" }),
    "The staff digital ID is missing",
  );
  await fits(teacher.page, "my-id");
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  if (design) await office.put("id-cards/designs/STUDENT", design);
  await cleanup().catch((e) => problems.push(`Clean-up failed: ${e.message}`));
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
