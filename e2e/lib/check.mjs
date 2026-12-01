// Shared parts of the module checks: sign-in, API calls, screen checks, a throwaway class of
// "qa..." students with a parent, and clean-up. Used as:
//   const t = await start("name");  ...  await t.finish(cleanup);
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

export async function start(name) {
  const [site, studio, out = `${name}-shots`] = process.argv
    .slice(2)
    .map((s) => s?.replace(/\/$/, ""));
  if (!site || !studio)
    throw new Error(`usage: node ${name}-check.mjs <school site url> <studio url> [outDir]`);
  fs.mkdirSync(out, { recursive: true });
  const NUM = Date.now().toString().slice(-6);
  const RUN = `qa${NUM}`;
  const PHONE = `+91 99${NUM}11`;
  const PIN = "5271";
  const problems = [];
  const check = (ok, message) => {
    if (!ok) problems.push(message);
    return ok;
  };
  const browser = await chromium.launch();
  const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
  const addDays = (iso, n) => {
    const d = new Date(`${iso}T00:00:00Z`);
    d.setUTCDate(d.getUTCDate() + n);
    return d.toISOString().slice(0, 10);
  };

  async function signIn(email, options = { ...devices["Galaxy S8"] }) {
    const ctx = await browser.newContext(options);
    const page = await ctx.newPage();
    await page.goto(`${studio}/login`);
    await page.getByLabel("Email").fill(email);
    await page.getByLabel("Password").fill(process.env.SEED_PASSWORD ?? "");
    await page.getByRole("button", { name: "Sign in" }).click();
    await page.waitForURL(/dashboard/, { timeout: 60000 });
    const api = async (path, o = {}) => {
      const r = await ctx.request.fetch(`${studio}/api/backend/${path}`, {
        headers: { "X-Studio": "1" },
        ...o,
      });
      const text = r.status() === 204 ? "" : await r.text();
      let body = null;
      try {
        body = text ? JSON.parse(text) : null;
      } catch {
        body = text;
      }
      return { status: r.status(), body };
    };
    const post = (path, data) => api(path, { method: "POST", data: data ?? {} });
    const put = (path, data) => api(path, { method: "PUT", data: data ?? {} });
    const del = (path) => api(path, { method: "DELETE" });
    return { ctx, page, api, post, put, del };
  }
  const admin = () => signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });

  /** Checks a screen on its device: no error text, no sideways scrolling; keeps a picture. */
  const fits = async (page, shot) => {
    await page.waitForTimeout(800);
    if (await page.getByText(/Something went wrong|You do not have permission/).count())
      problems.push(`${shot} shows an error`);
    const w = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    check(w <= 1, `${shot} scrolls sideways by ${w}px`);
    await page.screenshot({ path: `${out}/${shot}.png`, fullPage: true });
  };
  const open = async (who, path, shot, heading) => {
    await who.page.goto(`${studio}${path}`);
    if (heading)
      await seen(who.page.getByRole("heading", { name: heading }), `${shot}: no heading`);
    await fits(who.page, shot);
  };
  const seen = (locator, message) =>
    locator
      .first()
      .waitFor({ timeout: 30000 })
      .catch(() => problems.push(message));

  /** Adds a "qa..." student to Class 2 A, with a mother when asked. */
  async function student(office, first, { parent = false, label = "Class 2 A" } = {}) {
    const sections = (await office.api("lookup/sections")).body ?? [];
    const section = sections.find((s) => s.label === label) ?? sections[0];
    const r = await office.post("sis/students", {
      name: `${RUN} ${first}`,
      gender: "FEMALE",
      sectionId: section?.id,
      guardians: parent ? [{ name: `${RUN} Mother`, phone: PHONE, relation: "MOTHER" }] : [],
    });
    check(r.status < 300, `Could not add a student: ${r.status} ${JSON.stringify(r.body)}`);
    return {
      id: r.body?.student?.id,
      name: `${RUN} ${first}`,
      guardianId: r.body?.guardians?.[0]?.guardianId,
      sectionId: section?.id,
    };
  }

  async function removeStudents(office) {
    for (const s of (await office.api("sis/students?status=ALL&q=qa")).body ?? []) {
      if (/^qa\d{6} /.test(s.name))
        check((await office.del(`sis/students/${s.id}`)).status < 300, `Clean-up of ${s.name}`);
    }
    for (const c of (await office.api("comms/contacts?q=qa")).body ?? []) {
      if (/^qa\d{6} /.test(c.name)) await office.del(`comms/contacts/${c.id}`);
    }
  }

  /** Invites the guardian and signs them in on the school website (on a phone). */
  async function parent(office, guardianId) {
    const invite = await office.post(`portal/guardians/${guardianId}/invite`);
    const ctx = await browser.newContext({ ...devices["Galaxy S8"] });
    const setup = await ctx.request.post(`${site}/api/portal/setup`, {
      headers: { "X-Portal": "1" },
      data: { code: invite.body?.link?.split("code=")[1], phone: PHONE, pin: PIN },
    });
    check(
      setup.ok(),
      `Parent setup: ${setup.status()} (set-up is limited to a few times in a quarter of an hour)`,
    );
    const page = await ctx.newPage();
    const call = async (path, data) => {
      const r = await ctx.request.fetch(`${site}/api/portal/${path}`, {
        method: data ? "POST" : "GET",
        headers: { "X-Portal": "1" },
        data,
      });
      return { status: r.status(), body: await r.json().catch(() => null) };
    };
    const home = async (shot) => {
      await page.goto(`${site}/parent`);
      await seen(page.getByText(RUN), `${shot}: the child is not shown`);
      await page.waitForTimeout(1500);
      await fits(page, shot);
    };
    return { ctx, page, call, home };
  }

  async function finish(cleanup) {
    try {
      await cleanup?.();
    } catch (e) {
      problems.push(`Clean-up failed: ${e.message}`);
    }
    await browser.close();
    if (problems.length) {
      console.log(`FAILED:\n - ${problems.join("\n - ")}`);
      process.exit(1);
    }
    console.log("All checks passed.");
  }

  /** Runs the steps, then cleans up whatever happened. */
  async function run(cleanup, steps) {
    try {
      await cleanup?.();
      await steps();
    } catch (e) {
      problems.push(e.message.split("\n").slice(0, 4).join(" "));
    }
    await finish(cleanup);
  }

  return {
    site,
    studio,
    out,
    NUM,
    RUN,
    PHONE,
    today,
    addDays,
    problems,
    check,
    browser,
    signIn,
    admin,
    fits,
    open,
    seen,
    student,
    removeStudents,
    parent,
    run,
  };
}
