// End-to-end check of integrations (M29): API keys (scopes, wrong and revoked keys), the data API,
// webhook address rules and delivery records, the class-list export, screens and permissions.
// No request leaves the platform: the test webhook uses a ".invalid" host that cannot exist.
// Keys created here are revoked and the webhook removed.
// Usage: SEED_PASSWORD=... node integrations-check.mjs <school site url> <studio url> [outDir]
import { start } from "./lib/check.mjs";

const t = await start("integrations");
const { check, RUN } = t;
const admin = await t.admin();
const accounts = await t.signIn("accounts@greenfield.test");
// The data API is served by the API itself; the check finds its address from the environment.
const API =
  process.env.API_URL ??
  (t.studio.includes("localhost")
    ? "http://localhost:8080"
    : t.studio.replace("shikshablox-studio", "shikshablox-api"));
const outside = await t.browser.newContext();

const HOOK = `https://${RUN}.hooks.invalid/receive`;

async function cleanup() {
  const home = (await admin.api("integrations")).body;
  for (const k of home?.keys ?? [])
    if (k.name.startsWith("qa") && !k.revoked) await admin.post(`integrations/keys/${k.id}/revoke`);
  for (const h of home?.hooks ?? [])
    if (h.url.includes(".hooks.invalid")) await admin.del(`integrations/webhooks/${h.id}`);
  await t.removeStudents(admin);
}

await t.run(cleanup, async () => {
  check((await accounts.api("integrations")).status === 403, "Accounts opened integrations");
  check(
    (await admin.post("integrations/keys", { name: `${RUN}`, scopes: ["everything"] })).status ===
      400,
    "An unknown scope",
  );
  const made = await admin.post("integrations/keys", {
    name: `${RUN} students`,
    scopes: ["students:read"],
  });
  const secret = made.body?.secret;
  check(made.status === 201 && /^sbk_[a-z0-9]{32}$/.test(secret ?? ""), `Key: ${made.status}`);
  check(!JSON.stringify(made.body.home).includes(secret), "The key is listed again");
  const call = async (path, key = secret) => {
    const r = await outside.request.get(`${API}/api/public/v1/integrations/${path}`, {
      headers: key ? { "X-Api-Key": key } : {},
    });
    return { status: r.status(), body: await r.json().catch(() => null) };
  };
  check((await call("me", null)).status === 401, "No key was accepted");
  check((await call("me", `sbk_${"a".repeat(32)}`)).status === 401, "A made-up key was accepted");
  const me = await call("me");
  check(
    me.body?.school === "Greenfield Demo School",
    `Me: ${me.status} ${JSON.stringify(me.body)}`,
  );
  const students = await call("students");
  check(
    students.status === 200 &&
      students.body.items.length > 10 &&
      students.body.items[0].admissionNo,
    `Students: ${students.status}`,
  );
  check(!JSON.stringify(students.body).includes("+91"), "Student data carries phone numbers");
  check((await call("guardians")).status === 403, "Read outside its scope");

  check(
    (
      await admin.post("integrations/webhooks", {
        url: "https://127.0.0.1/x",
        events: ["student.added"],
      })
    ).status === 400,
    "A webhook to this machine",
  );
  check(
    (
      await admin.post("integrations/webhooks", {
        url: "https://metadata.google.internal/x",
        events: ["student.added"],
      })
    ).status === 400,
    "A webhook to the cloud's own service",
  );
  const hooked = await admin.post("integrations/webhooks", {
    url: HOOK,
    events: ["student.added"],
  });
  check(hooked.status === 201 && /^whs_/.test(hooked.body.secret), `Webhook: ${hooked.status}`);
  const a = await t.student(admin, "Pia");
  await new Promise((r) => setTimeout(r, 3500));
  const sent = await admin.post("integrations/webhooks/send");
  const delivery = sent.body?.deliveries?.find((d) => d.url === HOOK);
  check(
    delivery?.event === "student.added" &&
      delivery.status === "PENDING" &&
      delivery.attempts >= 1 &&
      /could not be found/.test(delivery.error ?? ""),
    `Delivery: ${sent.status} ${JSON.stringify(delivery)}`,
  );

  const files = (await admin.api("integrations/oneroster")).body;
  check(Object.keys(files ?? {}).length === 7, `Files: ${Object.keys(files ?? {})}`);
  check(files?.["users.csv"]?.includes(a.name.split(" ")[0]), "The new student is not exported");

  await t.open(admin, "/integrations", "admin-keys", "Integrations");
  await admin.page.getByLabel("What is the key for?").fill(`${RUN} screen`);
  await admin.page.getByLabel("Daily attendance").check();
  await admin.page.getByRole("button", { name: "Create key" }).click();
  await t.seen(admin.page.getByText("It will not be shown again"), "The key is not shown once");
  const shown = (await admin.page.getByTestId("secret").textContent()) ?? "";
  check((await call("me", shown.trim())).status === 200, "The shown key does not work");
  await admin.page.getByRole("button", { name: "I have copied it" }).click();
  await admin.page.getByRole("button", { name: "Webhooks" }).click();
  await t.seen(admin.page.getByText(HOOK), "Webhook not on screen");
  await t.fits(admin.page, "admin-webhooks");

  await admin.post(`integrations/keys/${made.body.home.keys[0].id}/revoke`);
  check((await call("me")).status === 401, "A revoked key still works");
  await outside.close();
});
