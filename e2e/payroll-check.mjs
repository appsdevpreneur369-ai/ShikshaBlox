// End-to-end check of payroll (M22): salary and bank details, a pay run with provident fund and
// professional tax, one-off changes, the confirm-rates and separate-approval rules, locking after
// approval, exports and the journal, payslips (including that staff see only their own), the annual
// statement, the Studio screens on a phone and permissions. Cleans up after itself.
// Usage: SEED_PASSWORD=... node payroll-check.mjs <studio url> [outDir]
import { chromium, devices } from "@playwright/test";
import fs from "node:fs";

const [studio, out = "payroll-shots"] = process.argv.slice(2).map((s) => s?.replace(/\/$/, ""));
if (!studio) throw new Error("usage: node payroll-check.mjs <studio url> [outDir]");
fs.mkdirSync(out, { recursive: true });
const RUN = `qa${Date.now().toString().slice(-6)}`;
const problems = [];
const check = (ok, message) => {
  if (!ok) problems.push(message);
};
const browser = await chromium.launch();
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
const monthBack = (n) => {
  const d = new Date(Date.UTC(Number(today.slice(0, 4)), Number(today.slice(5, 7)) - 1 - n, 1));
  return d.toISOString().slice(0, 7);
};
const daysIn = (m) =>
  new Date(Date.UTC(Number(m.slice(0, 4)), Number(m.slice(5, 7)), 0)).getUTCDate();
const finYear = (m) => {
  const start = Number(m.slice(5, 7)) >= 4 ? Number(m.slice(0, 4)) : Number(m.slice(0, 4)) - 1;
  return `${start}-${String((start + 1) % 100).padStart(2, "0")}`;
};
const rs = (rupees) => rupees * 100;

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
    return { status: r.status(), body, headers: r.headers() };
  };
  const post = (path, data) => api(path, { method: "POST", data: data ?? {} });
  const put = (path, data) => api(path, { method: "PUT", data });
  const del = (path) => api(path, { method: "DELETE" });
  return { ctx, page: p, api, post, put, del };
}

const accounts = await signIn("accounts@greenfield.test");
const hr = await signIn("hr@greenfield.test");
const admin = await signIn("admin@greenfield.test", { viewport: { width: 1280, height: 900 } });
const teacher = await signIn("teacher@greenfield.test");

const runs = async () => (await admin.api("payroll/runs")).body ?? [];

async function removeRun(id) {
  let r = (await admin.api(`payroll/runs/${id}`)).body;
  if (r?.status === "PAID")
    r = (await admin.post(`payroll/runs/${id}/undo-paid`, { reason: `${RUN} test` })).body;
  if (r?.status === "APPROVED")
    await admin.post(`payroll/runs/${id}/reopen`, { reason: `${RUN} test` });
  const gone = await admin.del(`payroll/runs/${id}`);
  check(gone.status === 204, `Clean-up of a pay run: ${gone.status} ${JSON.stringify(gone.body)}`);
}

async function cleanup() {
  for (const row of await runs()) {
    const r = (await admin.api(`payroll/runs/${row.id}`)).body;
    // Only runs this check made: they carry a change labelled with a qa marker.
    if (r?.adjustments?.some((a) => a.label.startsWith("qa"))) await removeRun(row.id);
  }
  for (const s of (await hr.api("hr/staff?includeExited=true&q=qa")).body ?? []) {
    if (!s.name.startsWith("qa") || !s.name.endsWith("Payee")) continue;
    const gone = await hr.del(`hr/staff/${s.id}`);
    check(gone.status === 204, `Clean-up of ${s.name}: ${gone.status}`);
  }
  await admin.post("payroll/settings/confirm");
}

try {
  await cleanup();
  const ov = (await accounts.api("payroll/overview")).body;
  check(ov?.components?.length >= 6, `Pay components: ${ov?.components?.length}`);
  const rates = ov.settings.values;
  check(
    rates.pfEnabled && rates.ptEnabled,
    "Demo provident fund and professional tax should be on",
  );
  check(
    (await runs()).some((r) => r.month === monthBack(1) && r.status !== "DRAFT") ||
      (await runs()).length > 0,
    "No sample pay run",
  );

  // A person with a salary and bank details.
  const made = await hr.post("hr/staff", {
    name: `${RUN} Payee`,
    designation: "Helper",
    department: "Support",
    employmentType: "PERMANENT",
    joinDate: "2025-01-01",
    phone: "+91 90000 78888",
  });
  if (made.status !== 201)
    throw new Error(`Add staff: ${made.status} ${JSON.stringify(made.body)}`);
  const staffId = made.body.id;
  const component = (code) => ov.components.find((c) => c.code === code).id;
  const salary = (basic) => ({
    effectiveFrom: "2026-01",
    lines: [
      { componentId: component("BASIC"), amount: rs(basic) },
      { componentId: component("HRA"), amount: rs(12000) },
    ],
    monthlyTds: 0,
    pf: true,
    esi: false,
    pt: true,
  });
  check(
    (await accounts.post(`payroll/staff/${staffId}/salary`, { ...salary(1), lines: [] })).status ===
      400,
    "A salary without earnings was accepted",
  );
  check(
    (await accounts.post(`payroll/staff/${staffId}/salary`, salary(-5))).status === 400,
    "A negative salary was accepted",
  );
  const saved = await accounts.post(`payroll/staff/${staffId}/salary`, salary(30000));
  check(
    saved.body?.structures?.[0]?.lines?.length === 2,
    `Salary not saved: ${saved.status} ${JSON.stringify(saved.body)}`,
  );
  const profile = {
    pan: "ABCDE1234F",
    uan: "100200300400",
    bankName: "Sample Bank",
    ifsc: "DEMO0000001",
    accountNumber: "987654321012",
  };
  check(
    (await accounts.put(`payroll/staff/${staffId}/profile`, { ...profile, ifsc: "123" })).status ===
      400,
    "Bad IFSC accepted",
  );
  const stored = await accounts.put(`payroll/staff/${staffId}/profile`, profile);
  check(
    stored.body?.profile?.accountEnding === "1012",
    `Account ending: ${JSON.stringify(stored.body?.profile)}`,
  );
  check(
    !JSON.stringify(stored.body).includes(profile.accountNumber),
    "The full account number is sent to the screen",
  );
  const kept = await accounts.put(`payroll/staff/${staffId}/profile`, {
    ...profile,
    accountNumber: null,
  });
  check(
    kept.body?.profile?.accountEnding === "1012",
    "Saving without an account number removed it",
  );
  const tax = (await accounts.api(`payroll/tax-estimate?monthlyTaxable=${rs(131250)}`)).body;
  check(
    tax?.annualIncome === rs(1575000) && tax.monthlyTds > 0,
    `Tax estimate: ${JSON.stringify(tax)}`,
  );

  // Permissions.
  check((await teacher.api("payroll/overview")).status === 403, "A teacher could open payroll");
  check(
    (await teacher.api(`payroll/staff/${staffId}`)).status === 403,
    "A teacher could see a salary",
  );
  const viewer = await signIn("viewer@greenfield.test");
  check((await viewer.api("my-pay")).status === 403, "A viewer could use payslip self-service");

  // The pay run.
  const used = new Set((await runs()).map((r) => r.month));
  const month = [0, 2, 3, 4, 5, 6].map(monthBack).find((m) => !used.has(m));
  if (!month) throw new Error("No free month for a test pay run");
  check(
    (await accounts.post("payroll/runs", { month: monthBack(-1) })).status === 400,
    "A future month was accepted",
  );
  const created = await accounts.post("payroll/runs", { month });
  if (created.status !== 201)
    throw new Error(`Pay run: ${created.status} ${JSON.stringify(created.body)}`);
  const runId = created.body.id;
  const adjust = (body) => accounts.post(`payroll/runs/${runId}/adjustments`, { staffId, ...body });
  const mine = (r) => r.body?.slips?.find((s) => s.staffId === staffId);
  // The marker for clean-up goes on first.
  let r = await adjust({ kind: "EARNING", label: `${RUN} bonus`, amount: rs(5000) });
  check(
    (await accounts.post("payroll/runs", { month })).status === 409,
    "A second run for the month was accepted",
  );
  let s = mine(r);
  // 42,000 salary + 5,000 bonus, less 1,800 provident fund and 200 professional tax.
  check(
    s?.earnings === rs(47000) && s?.net === rs(45000),
    `Payslip with bonus: ${JSON.stringify(s)}`,
  );
  r = await adjust({ kind: "UNPAID_DAYS", days: 3 });
  const n = daysIn(month);
  const earned = Math.round((30000 * (n - 3)) / n) + Math.round((12000 * (n - 3)) / n) + 5000;
  check(
    mine(r)?.earnings === rs(earned) && mine(r)?.unpaidDays === 3,
    `Loss of pay: ${JSON.stringify(mine(r))}, expected ${earned}`,
  );
  check(
    (await adjust({ kind: "UNPAID_DAYS", days: 2.3 })).status === 400,
    "A third of a day was accepted",
  );
  const days = r.body.adjustments.find((a) => a.staffId === staffId && a.kind === "UNPAID_DAYS");
  r = await accounts.del(`payroll/adjustments/${days.id}`);
  check(mine(r)?.net === rs(45000), "Removing a change did not recalculate");
  r = await adjust({ kind: "EXCLUDE", label: `${RUN} hold` });
  check(
    !mine(r) && r.body.notices.some((x) => x.includes(`${RUN} Payee`)),
    "Leave out did not work",
  );
  r = await accounts.del(
    `payroll/adjustments/${r.body.adjustments.find((a) => a.kind === "EXCLUDE" && a.staffId === staffId).id}`,
  );
  check(mine(r), "Include again did not work");
  r = await adjust({ kind: "DEDUCTION", label: `${RUN} advance`, amount: rs(100000) });
  check(mine(r)?.net < 0 && mine(r)?.warnings.length > 0, "A negative net is not flagged");
  check(
    (await admin.post(`payroll/runs/${runId}/approve`)).status === 409,
    "A negative net was approved",
  );
  r = await accounts.del(
    `payroll/adjustments/${r.body.adjustments.find((a) => a.label === `${RUN} advance`).id}`,
  );

  // Draft rules and approval.
  check(
    (await accounts.api(`payroll/runs/${runId}/bank.csv`)).status === 409,
    "A bank list from a draft was allowed",
  );
  check(
    (await accounts.post(`payroll/runs/${runId}/approve`)).status === 403,
    "Accounts could approve",
  );
  check((await hr.post(`payroll/runs/${runId}/approve`)).status === 403, "HR could approve");
  check(
    (await accounts.post("payroll/settings/confirm")).status === 403,
    "Accounts could confirm the rates",
  );
  const changed = await accounts.put("payroll/settings", rates);
  check(
    changed.status === 200 && !changed.body.settings.confirmedAt,
    `Saving rates should need confirming again: ${changed.status}`,
  );
  check(
    (await admin.post(`payroll/runs/${runId}/approve`)).status === 409,
    "Approved with unconfirmed rates",
  );
  check(
    (await accounts.put("payroll/settings", { ...rates, ptSlabs: [{ upto: 100, amount: 0 }] }))
      .status === 400,
    "Bands without an open last band were accepted",
  );
  await admin.post("payroll/settings/confirm");
  await accounts.post(`payroll/staff/${staffId}/salary`, salary(31000));
  const stale = await admin.post(`payroll/runs/${runId}/approve`);
  check(stale.status === 409, `Approved although the salary changed: ${stale.status}`);
  await accounts.post(`payroll/staff/${staffId}/salary`, salary(30000));
  await accounts.post(`payroll/runs/${runId}/calculate`);
  const approved = await admin.post(`payroll/runs/${runId}/approve`);
  check(
    approved.body?.status === "APPROVED",
    `Approval: ${approved.status} ${JSON.stringify(approved.body)?.slice(0, 200)}`,
  );

  // Locked after approval.
  check(
    (await adjust({ kind: "EARNING", label: `${RUN} late`, amount: 100 })).status === 409,
    "An approved month was changed",
  );
  check(
    (await accounts.post(`payroll/runs/${runId}/calculate`)).status === 409,
    "An approved month was recalculated",
  );
  check((await admin.del(`payroll/runs/${runId}`)).status === 409, "An approved month was deleted");
  check(
    (await hr.del(`hr/staff/${staffId}`)).status === 409,
    "A person with a payslip was deleted",
  );

  // A bank change after approval is pointed out.
  await accounts.put(`payroll/staff/${staffId}/profile`, {
    ...profile,
    accountNumber: "111122223333",
  });
  const warned = (await admin.api(`payroll/runs/${runId}`)).body;
  check(
    warned?.notices?.some(
      (x) => x.startsWith("Bank details changed after approval") && x.includes(`${RUN} Payee`),
    ),
    `No warning for changed bank details: ${warned?.notices}`,
  );
  await accounts.put(`payroll/staff/${staffId}/profile`, profile);

  // Exports.
  const slip = mine(approved);
  const bank = await accounts.api(`payroll/runs/${runId}/bank.csv`);
  check(
    bank.headers["content-type"]?.includes("text/csv") &&
      String(bank.body).includes(profile.accountNumber) &&
      String(bank.body).includes("45000.00"),
    "Bank list incomplete",
  );
  const pf = await accounts.api(`payroll/runs/${runId}/pf.csv`);
  check(
    String(pf.body).includes(profile.uan) && String(pf.body).includes("1800.00,1250.00,550.00"),
    "PF details incomplete",
  );
  for (const kind of ["register", "esi", "journal"]) {
    const f = await accounts.api(`payroll/runs/${runId}/${kind}.csv`);
    check(f.status === 200, `${kind}.csv: ${f.status}`);
  }
  const journal = (await accounts.api(`payroll/runs/${runId}/journal`)).body ?? [];
  const debit = journal.reduce((a, x) => a + x.debit, 0);
  check(
    debit > 0 && debit === journal.reduce((a, x) => a + x.credit, 0),
    "The journal does not balance",
  );

  // Payslips are private.
  const full = (await accounts.api(`payroll/payslips/${slip.id}`)).body;
  check(full?.netInWords === "Rupees forty-five thousand only", `Words: ${full?.netInWords}`);
  const own = (await teacher.api("my-pay")).body ?? [];
  check(own.length >= 1, "The teacher has no payslip");
  if (own[0])
    check(
      (await teacher.api(`my-pay/payslips/${own[0].id}`)).status === 200,
      "The teacher cannot open their payslip",
    );
  check(
    (await teacher.api(`my-pay/payslips/${slip.id}`)).status === 404,
    "A teacher could open someone else's payslip",
  );
  check(
    (await teacher.api(`payroll/payslips/${slip.id}`)).status === 403,
    "A teacher could use the office payslip address",
  );

  // Payment record and the financial year.
  check(
    (await admin.post(`payroll/runs/${runId}/paid`, { paidOn: "2099-01-01" })).status === 400,
    "A future payment date was accepted",
  );
  const paid = await admin.post(`payroll/runs/${runId}/paid`, {
    paidOn: today,
    reference: `${RUN} ref`,
  });
  check(paid.body?.status === "PAID", `Mark paid: ${paid.status}`);
  check(
    (await admin.post(`payroll/runs/${runId}/reopen`, { reason: "x" })).status === 409,
    "A paid month was reopened",
  );
  const fy = finYear(month);
  const year = (await accounts.api(`payroll/years/${fy}`)).body ?? [];
  check(
    year.some((y) => y.staffId === staffId && y.earnings === rs(47000)),
    "Financial year totals missing",
  );
  const statement = (await accounts.api(`payroll/years/${fy}/staff/${staffId}`)).body;
  check(
    statement?.months?.length === 1 && statement.total.pf === rs(1800),
    `Statement: ${JSON.stringify(statement?.total)}`,
  );
  check(
    (await accounts.api(`payroll/years/2026-99`)).status === 400,
    "A wrong financial year was accepted",
  );

  // Screens on a phone.
  const p = accounts.page;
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
  await p.goto(`${studio}/payroll`, { waitUntil: "networkidle" });
  await seen(p.getByRole("button", { name: "Start pay run" }), "Pay runs screen did not load");
  await fits(p, "runs");
  const label = new Intl.DateTimeFormat("en-IN", { month: "long", year: "numeric" }).format(
    new Date(`${month}-01T00:00:00`),
  );
  await p.getByRole("button", { name: new RegExp(label) }).click();
  await seen(p.getByRole("link", { name: `Payslip of ${RUN} Payee` }), "The pay run did not open");
  await fits(p, "run");
  await p.getByRole("button", { name: "Salaries" }).click();
  await p.getByRole("button", { name: new RegExp(`${RUN} Payee`) }).click({ timeout: 30000 });
  await p.getByRole("button", { name: "Estimate TDS" }).click({ timeout: 30000 });
  await seen(p.getByText(/New regime estimate only/), "TDS estimate not shown");
  await fits(p, "salary");
  await p.getByRole("button", { name: "Financial year" }).click();
  await p.getByLabel("Financial year").selectOption(fy);
  await seen(
    p.getByRole("link", { name: `Annual statement of ${RUN} Payee` }),
    "Year list not shown",
  );
  await fits(p, "year");
  await p.getByRole("button", { name: "Payroll setup" }).click();
  await seen(p.getByRole("button", { name: "Save statutory settings" }), "Setup not shown");
  await fits(p, "setup");
  await p.goto(`${studio}/print/payslip?id=${slip.id}`, { waitUntil: "networkidle" });
  await seen(p.getByText("Net pay: ₹45,000"), "Printed payslip wrong");
  await fits(p, "payslip");
  await p.goto(`${studio}/print/salary-statement?year=${fy}&staff=${staffId}`, {
    waitUntil: "networkidle",
  });
  await seen(p.getByText(/Tax deducted so far/), "Printed statement not shown");
  await fits(p, "statement");
  const tp = teacher.page;
  await tp.goto(`${studio}/my-work`, { waitUntil: "networkidle" });
  await seen(tp.getByRole("heading", { name: "My payslips" }), "My payslips missing");
  await fits(tp, "my-work");

  // The approver's screen: remove the payment record, reopen and delete.
  const a = admin.page;
  await a.goto(`${studio}/payroll`, { waitUntil: "networkidle" });
  await a.getByRole("button", { name: new RegExp(label) }).click({ timeout: 30000 });
  await a.getByLabel("Why was it not paid?").fill(`${RUN} wrong entry`);
  await a.getByRole("button", { name: "Remove payment record" }).click();
  await a.getByLabel("Why reopen?").fill(`${RUN} correction`);
  await a.getByRole("button", { name: "Reopen month" }).click();
  await seen(a.getByRole("button", { name: "Approve month" }), "Reopen on screen did not work");
  await a.screenshot({ path: `${out}/approver.png`, fullPage: true });
  await a.getByRole("button", { name: "Delete draft" }).click();
  await a.getByRole("button", { name: "Yes, delete this draft" }).click();
  await seen(
    a.getByRole("button", { name: "Start pay run" }),
    "Delete on screen did not return to the list",
  );
  check(!(await runs()).some((x) => x.id === runId), "The draft was not deleted");
} catch (e) {
  problems.push(`Stopped early: ${e.message}`);
} finally {
  await cleanup().catch((e) => problems.push(`Clean-up failed: ${e.message}`));
}

await browser.close();
if (problems.length) {
  console.log("PROBLEMS:\n- " + problems.join("\n- "));
  process.exit(1);
}
console.log("All checks passed.");
