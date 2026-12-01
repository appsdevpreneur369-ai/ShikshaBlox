// Runs the staging checks one after another, slowly enough for the sign-in limits (ten sign-ins per
// account and ten parent set-ups per address in a quarter of an hour). Run it yourself in a normal
// terminal; it takes more than an hour for all the pending modules. Each check goes through
// staging-check.mjs, which reads the demo sign-in value without printing it.
// Usage: node e2e/staging-check-all.mjs                 the modules waiting for testing
//        node e2e/staging-check-all.mjs --all           every module
//        node e2e/staging-check-all.mjs store meals     only these
//        node e2e/staging-check-all.mjs --from library  the pending list, starting there
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import { fileURLToPath } from "node:url";

const here = (file) => fileURLToPath(new URL(file, import.meta.url));

// In the order of docs/PENDING-TESTING.md.
const PENDING = [
  "staff",
  "payroll",
  "recruitment",
  "growth",
  "transport",
  "gate",
  "health",
  "library",
  "idcards",
  "activities",
  "behaviour",
  "safeguarding",
  "support",
  "trips",
  "aftercare",
  "inventory",
  "store",
  "meals",
  "hostel",
  "facilities",
  "it",
  "analytics",
  "learning",
  "integrations",
  "group",
  "assistant",
  "alumni",
  "programmes",
  "guidance",
];

const args = process.argv.slice(2);
let list = PENDING;
if (args[0] === "--all") {
  list = fs
    .readdirSync(here("."))
    .filter((f) => f.endsWith("-check.mjs") && f !== "staging-check.mjs")
    .map((f) => f.replace(/-check\.mjs$/, ""))
    .sort();
} else if (args[0] === "--from") {
  const at = PENDING.indexOf(args[1]);
  if (at < 0) {
    console.error(`"${args[1]}" is not in the pending list: ${PENDING.join(", ")}`);
    process.exit(2);
  }
  list = PENDING.slice(at);
} else if (args.length) {
  list = args;
}

const WINDOW = 15.5 * 60_000;
const MOST_CHECKS = 7; // each signs the administrator in
const MOST_PARENTS = 9;

/** How many parents a check sets up, erring on the high side. */
function parents(module) {
  const file = here(`./${module}-check.mjs`);
  if (!fs.existsSync(file)) return 0;
  if (module === "portal") return 5;
  return /t\.parent\(|portal\/setup|guardians\/\$\{[^}]+\}\/invite/.test(
    fs.readFileSync(file, "utf8"),
  )
    ? 2
    : 0;
}

const recent = [];
const results = [];
for (const module of list) {
  const cost = parents(module);
  for (;;) {
    const now = Date.now();
    while (recent.length && recent[0].at < now - WINDOW) recent.shift();
    const used = recent.reduce((sum, r) => sum + r.cost, 0);
    if (recent.length < MOST_CHECKS && used + cost <= MOST_PARENTS) break;
    const wait = recent[0].at + WINDOW - now + 1000;
    console.log(`\n-- waiting ${Math.ceil(wait / 60000)} minutes for the sign-in limits --`);
    await new Promise((resolve) => setTimeout(resolve, wait));
  }
  console.log(`\n== ${module} (${results.length + 1} of ${list.length})`);
  const run = spawnSync(process.execPath, [here("./staging-check.mjs"), module], {
    stdio: "inherit",
    timeout: 10 * 60_000,
  });
  // Counted from the end of the check, so that its last sign-in has left the window too.
  recent.push({ at: Date.now(), cost });
  results.push([module, run.status === 0]);
}

const failed = results.filter(([, ok]) => !ok).map(([m]) => m);
console.log("\nResults");
for (const [module, ok] of results) console.log(`  ${ok ? "passed" : "FAILED"}  ${module}`);
console.log(
  failed.length
    ? `\n${failed.length} failed. Run again with: node e2e/staging-check-all.mjs ${failed.join(" ")}`
    : "\nEvery check passed.",
);
if (failed.includes("attendance"))
  console.log("The attendance check only works from 07:00 to 21:00 India time.");
process.exit(failed.length ? 1 : 0);
