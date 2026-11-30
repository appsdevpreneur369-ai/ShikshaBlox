"use client";

import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Badge, Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, money, toPaise, todayIst, type Overview, type Plan, type Settings } from "./types";

export function Setup({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const [head, setHead] = useState("");
  const [classes, setClasses] = useState<string[]>([]);
  const [planName, setPlanName] = useState("Annual fees");
  const { busy, run } = useAction();
  const save = async (key: string, fn: () => Promise<Overview>, ok: string) => {
    const r = await run(key, fn, ok);
    if (r) onChange(r);
    return !!r;
  };

  return (
    <div className="space-y-6">
      <section aria-labelledby="heads-h" className="space-y-3">
        <h2 id="heads-h" className="text-lg font-semibold">
          Fee heads
        </h2>
        <Card className="space-y-3">
          <ul className="flex flex-wrap gap-2">
            {ov.heads.map((h) => (
              <li key={h.id}>
                <Badge tone={h.active ? "blue" : "gray"}>{h.name}</Badge>
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap items-end gap-2">
            <Field label="New fee head">
              <input
                className={inputCls}
                maxLength={60}
                placeholder="Tuition fee"
                value={head}
                onChange={(e) => setHead(e.target.value)}
              />
            </Field>
            <Btn
              busy={busy === "head"}
              disabled={!head.trim()}
              onClick={async () => {
                if (
                  await save(
                    "head",
                    () => sb<Overview>("fees/heads", { body: { name: head } }),
                    "Fee head added",
                  )
                )
                  setHead("");
              }}
            >
              Add head
            </Btn>
          </div>
        </Card>
      </section>

      <section aria-labelledby="plans-h" className="space-y-3">
        <h2 id="plans-h" className="text-lg font-semibold">
          Class fee plans
        </h2>
        {ov.plans.length === 0 && <Empty>No fee plans for {ov.year} yet.</Empty>}
        {ov.plans.map((p) => (
          <PlanCard key={p.id} ov={ov} plan={p} onChange={onChange} />
        ))}
        <Card className="space-y-3">
          <h3 className="font-semibold">New plan</h3>
          {ov.grades.length === 0 ? (
            <p className="text-ink-muted text-sm">Add classes under Students first.</p>
          ) : (
            <fieldset className="flex flex-wrap gap-3">
              <legend className="mb-1.5 text-sm font-medium">Classes</legend>
              {ov.grades.map((g) => (
                <label key={g} className="flex items-center gap-1.5 text-sm">
                  <input
                    type="checkbox"
                    checked={classes.includes(g)}
                    onChange={(e) =>
                      setClasses(
                        e.target.checked ? [...classes, g] : classes.filter((x) => x !== g),
                      )
                    }
                  />
                  {g}
                </label>
              ))}
            </fieldset>
          )}
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Plan name">
              <input
                className={inputCls}
                maxLength={60}
                value={planName}
                onChange={(e) => setPlanName(e.target.value)}
              />
            </Field>
            <Btn
              busy={busy === "plan"}
              disabled={classes.length === 0 || !planName.trim()}
              onClick={async () => {
                if (
                  await save(
                    "plan",
                    () => sb<Overview>("fees/plans", { body: { grades: classes, name: planName } }),
                    "Plan created",
                  )
                )
                  setClasses([]);
              }}
            >
              Create plan
            </Btn>
          </div>
        </Card>
      </section>

      <SettingsCard ov={ov} onChange={onChange} />
    </div>
  );
}

function PlanCard({
  ov,
  plan,
  onChange,
}: {
  ov: Overview;
  plan: Plan;
  onChange: (o: Overview) => void;
}) {
  const [item, setItem] = useState({
    headId: "",
    label: "",
    due: todayIst(),
    amount: "",
    optional: false,
  });
  const [open, setOpen] = useState(false);
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="font-semibold">
            {plan.grade} · {plan.name}
          </h3>
          <p className="text-ink-muted text-xs">
            {money(plan.totalPaise)} per student · charged to {plan.assigned} of {plan.students}
          </p>
        </div>
        <span className="flex flex-wrap gap-2">
          <Btn size="sm" onClick={() => setOpen((v) => !v)} aria-expanded={open}>
            {open ? "Hide" : "Instalments"}
          </Btn>
          <Btn
            size="sm"
            variant="primary"
            busy={busy === "assign"}
            disabled={plan.items.every((i) => i.optional)}
            aria-label={`Charge students of ${plan.grade}`}
            onClick={async () => {
              const r = await run("assign", () =>
                sb<{ charges: number; students: number }>(`fees/plans/${plan.id}/assign`, {
                  method: "POST",
                }),
              );
              if (!r) return;
              const o = await run(
                "reload",
                () => sb<Overview>("fees/overview"),
                r.charges
                  ? `Added ${r.charges} fee(s) for ${r.students} student(s)`
                  : "Everyone is already charged",
              );
              if (o) onChange(o);
            }}
          >
            Charge students
          </Btn>
          {plan.assigned === 0 && (
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Delete plan for ${plan.grade}`}
              onClick={async () => {
                const o = await run(
                  "delete",
                  () => sb<Overview>(`fees/plans/${plan.id}`, { method: "DELETE" }),
                  "Plan deleted",
                );
                if (o) onChange(o);
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          )}
        </span>
      </div>
      {open && (
        <>
          <ul className="divide-y divide-black/5 text-sm">
            {plan.items.map((i) => (
              <li key={i.id} className="flex flex-wrap items-center gap-3 py-2">
                <span className="min-w-[10rem] flex-1">
                  {i.label}
                  <span className="text-ink-muted block text-xs">
                    {i.head} · due {day(i.dueDate)}
                    {i.optional ? " · optional" : ""}
                  </span>
                </span>
                <span className="tabular-nums">{money(i.amountPaise)}</span>
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Remove ${i.label}`}
                  onClick={async () => {
                    const o = await run(
                      "remove",
                      () => sb<Overview>(`fees/items/${i.id}`, { method: "DELETE" }),
                      "Instalment removed",
                    );
                    if (o) onChange(o);
                  }}
                >
                  <Trash2 className="size-4" aria-hidden />
                </Btn>
              </li>
            ))}
          </ul>
          <div className="grid gap-2 sm:grid-cols-4">
            <Field label="Fee head">
              <select
                className={inputCls}
                value={item.headId}
                onChange={(e) => setItem({ ...item, headId: e.target.value })}
              >
                <option value="">Choose…</option>
                {ov.heads
                  .filter((h) => h.active)
                  .map((h) => (
                    <option key={h.id} value={h.id}>
                      {h.name}
                    </option>
                  ))}
              </select>
            </Field>
            <Field label="Instalment">
              <input
                className={inputCls}
                maxLength={80}
                placeholder="Term 1 tuition"
                value={item.label}
                onChange={(e) => setItem({ ...item, label: e.target.value })}
              />
            </Field>
            <Field label="Due date">
              <input
                className={inputCls}
                type="date"
                value={item.due}
                onChange={(e) => setItem({ ...item, due: e.target.value })}
              />
            </Field>
            <Field label="Amount (₹)">
              <input
                className={inputCls}
                inputMode="decimal"
                value={item.amount}
                onChange={(e) => setItem({ ...item, amount: e.target.value })}
              />
            </Field>
          </div>
          <div className="flex flex-wrap items-center gap-4">
            <label className="flex items-center gap-1.5 text-sm">
              <input
                type="checkbox"
                checked={item.optional}
                onChange={(e) => setItem({ ...item, optional: e.target.checked })}
              />
              Optional (added per student, e.g. transport)
            </label>
            <Btn
              size="sm"
              busy={busy === "item"}
              disabled={!item.headId || !item.label.trim() || !item.due || !toPaise(item.amount)}
              onClick={async () => {
                const o = await run(
                  "item",
                  () =>
                    sb<Overview>(`fees/plans/${plan.id}/items`, {
                      body: {
                        headId: item.headId,
                        label: item.label,
                        dueDate: item.due,
                        amountPaise: toPaise(item.amount),
                        optional: item.optional,
                      },
                    }),
                  "Instalment added",
                );
                if (o) {
                  onChange(o);
                  setItem({ ...item, label: "", amount: "" });
                }
              }}
            >
              Add instalment
            </Btn>
          </div>
        </>
      )}
    </Card>
  );
}

function SettingsCard({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const s = ov.settings;
  const [f, setF] = useState({
    receiptPrefix: s.receiptPrefix,
    upiId: s.upiId ?? "",
    upiPayee: s.upiPayee ?? "",
    receiptNote: s.receiptNote ?? "",
    graceDays: String(s.graceDays),
    lateFeeType: s.lateFeeType,
    lateFee: s.lateFeePaise ? String(s.lateFeePaise / 100) : "",
    cap: s.lateFeeCapPaise ? String(s.lateFeeCapPaise / 100) : "",
  });
  const { busy, run } = useAction();
  const late = ov.features.includes("late_fees");
  return (
    <section aria-labelledby="set-h" className="space-y-3">
      <h2 id="set-h" className="text-lg font-semibold">
        Receipts, UPI and late fees
      </h2>
      <Card className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Receipt number prefix">
            <input
              className={inputCls}
              maxLength={12}
              value={f.receiptPrefix}
              onChange={(e) => setF({ ...f, receiptPrefix: e.target.value })}
            />
          </Field>
          <Field label="Footer note on receipts">
            <input
              className={inputCls}
              maxLength={300}
              value={f.receiptNote}
              onChange={(e) => setF({ ...f, receiptNote: e.target.value })}
            />
          </Field>
          <Field
            label="School's UPI ID"
            hint="Parents pay straight into this account. Check it carefully."
          >
            <input
              className={inputCls}
              maxLength={120}
              placeholder="schoolname@bank"
              value={f.upiId}
              onChange={(e) => setF({ ...f, upiId: e.target.value })}
            />
          </Field>
          <Field label="Name shown to the payer">
            <input
              className={inputCls}
              maxLength={60}
              value={f.upiPayee}
              onChange={(e) => setF({ ...f, upiPayee: e.target.value })}
            />
          </Field>
        </div>
        {late && (
          <div className="grid gap-3 sm:grid-cols-4">
            <Field label="Late fee">
              <select
                className={inputCls}
                value={f.lateFeeType}
                onChange={(e) =>
                  setF({ ...f, lateFeeType: e.target.value as Settings["lateFeeType"] })
                }
              >
                <option value="NONE">No late fee</option>
                <option value="FLAT">Flat amount</option>
                <option value="PER_DAY">Per day late</option>
              </select>
            </Field>
            <Field label="Amount (₹)">
              <input
                className={inputCls}
                inputMode="decimal"
                value={f.lateFee}
                onChange={(e) => setF({ ...f, lateFee: e.target.value })}
              />
            </Field>
            <Field label="Grace days">
              <input
                className={inputCls}
                type="number"
                min={0}
                max={90}
                value={f.graceDays}
                onChange={(e) => setF({ ...f, graceDays: e.target.value })}
              />
            </Field>
            <Field label="Most per fee (₹, optional)">
              <input
                className={inputCls}
                inputMode="decimal"
                value={f.cap}
                onChange={(e) => setF({ ...f, cap: e.target.value })}
              />
            </Field>
          </div>
        )}
        <Btn
          variant="primary"
          busy={busy === "settings"}
          onClick={async () => {
            const o = await run(
              "settings",
              () =>
                sb<Overview>("fees/settings", {
                  method: "PUT",
                  body: {
                    receiptPrefix: f.receiptPrefix,
                    upiId: f.upiId || null,
                    upiPayee: f.upiPayee || null,
                    receiptNote: f.receiptNote || null,
                    graceDays: Number(f.graceDays || 0),
                    lateFeeType: late ? f.lateFeeType : "NONE",
                    lateFeePaise: toPaise(f.lateFee) ?? 0,
                    lateFeeCapPaise: toPaise(f.cap) ?? 0,
                  },
                }),
              "Saved",
            );
            if (o) onChange(o);
          }}
        >
          Save settings
        </Btn>
      </Card>
    </section>
  );
}
