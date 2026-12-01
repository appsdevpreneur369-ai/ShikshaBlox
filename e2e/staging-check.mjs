// Runs one module check against staging. Run it yourself: it reads the demo sign-in value from
// Secret Manager with your gcloud login and passes it to the check without printing it.
// Usage: node e2e/staging-check.mjs <module>        e.g. node e2e/staging-check.mjs external-exams
import { execSync, spawnSync } from "node:child_process";
import fs from "node:fs";
import { fileURLToPath } from "node:url";

const PROJECT = "project-87cd233e-951b-43e4-886";
const SITE = "https://greenfield-914241661718.asia-south1.run.app";
const STUDIO = "https://shikshablox-studio-914241661718.asia-south1.run.app";

const module = process.argv[2] ?? "";
const script = fileURLToPath(new URL(`./${module}-check.mjs`, import.meta.url));
if (!/^[a-z-]+$/.test(module) || !fs.existsSync(script)) {
  console.error(
    "Usage: node e2e/staging-check.mjs <module>   (there must be an e2e/<module>-check.mjs)",
  );
  process.exit(2);
}
const value = execSync(
  `gcloud secrets versions access latest --secret=seed-password --project ${PROJECT}`,
  {
    encoding: "utf8",
    stdio: ["ignore", "pipe", "inherit"],
  },
).trim();
// A few older checks take only the Studio address.
const urls = /^const \[studio/m.test(fs.readFileSync(script, "utf8")) ? [STUDIO] : [SITE, STUDIO];
const run = spawnSync(process.execPath, [script, ...urls, `test-results/staging-${module}`], {
  cwd: fileURLToPath(new URL(".", import.meta.url)),
  env: { ...process.env, SEED_PASSWORD: value },
  stdio: "inherit",
});
process.exit(run.status ?? 1);
