"use client";

import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { asRupees, day, toPaise, type Overview, type Rates } from "./types";

type Band = { upto: string; value: string; february: string };

const money = (v: number) => asRupees(v);

export function Setup({
  ov,
  canApprove,
  onChange,
}: {
  ov: Overview;
  canApprove: boolean;
  onChange: (o: Overview) => void;
}) {
  const s = ov.settings;
  const rates = ov.features.includes("statutory_deductions");
  const { busy, run } = useAction();
  return (
    <div className="space-y-6">
      {rates && (
        <section aria-labelledby="rates" className="space-y-3">
          <h2 id="rates" className="text-lg font-semibold">
            Statutory settings
          </h2>
          <Card className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm">
              {s.confirmedAt
                ? `Confirmed${s.confirmedBy ? ` by ${s.confirmedBy}` : ""} on ${day(s.confirmedAt.slice(0, 10))}.`
                : "Not confirmed. The starting values are examples: check every rate and band with your accountant."}
            </p>
            {!s.confirmedAt && canApprove && (
              <Btn
                variant="success"
                busy={busy === "confirm"}
                onClick={async () => {
                  const r = await run(
                    "confirm",
                    () => sb<Overview>("payroll/settings/confirm", { method: "POST" }),
                    "Settings confirmed",
                  );
                  if (r) onChange(r);
                }}
              >
                I have checked these settings
              </Btn>
            )}
          </Card>
          <RatesForm key={s.confirmedAt ?? "open"} values={s.values} onSaved={onChange} />
        </section>
      )}
      {ov.features.includes("salary_structures") && <Components ov={ov} onChange={onChange} />}
    </div>
  );
}

function RatesForm({ values, onSaved }: { values: Rates; onSaved: (o: Overview) => void }) {
  const [f, setF] = useState({
    lopBasis: values.lopBasis,
    pfEnabled: values.pfEnabled,
    pfEmployeePct: String(values.pfEmployeePct),
    pfEmployerPct: String(values.pfEmployerPct),
    pfPensionPct: String(values.pfPensionPct),
    pfWageCeiling: money(values.pfWageCeiling),
    pfLimitToCeiling: values.pfLimitToCeiling,
    esiEnabled: values.esiEnabled,
    esiEmployeePct: String(values.esiEmployeePct),
    esiEmployerPct: String(values.esiEmployerPct),
    esiWageLimit: money(values.esiWageLimit),
    ptEnabled: values.ptEnabled,
    standardDeduction: money(values.standardDeduction),
    rebateLimit: money(values.rebateLimit),
    rebateMax: money(values.rebateMax),
    cessPct: String(values.cessPct),
    employerPan: values.employerPan ?? "",
    employerTan: values.employerTan ?? "",
    pfCode: values.pfCode ?? "",
    esiCode: values.esiCode ?? "",
  });
  const [pt, setPt] = useState<Band[]>(
    values.ptSlabs.map((b) => ({
      upto: b.upto == null ? "" : money(b.upto),
      value: money(b.amount),
      february: b.februaryAmount == null ? "" : money(b.februaryAmount),
    })),
  );
  const [tax, setTax] = useState<Band[]>(
    values.taxSlabs.map((b) => ({
      upto: b.upto == null ? "" : money(b.upto),
      value: String(b.pct),
      february: "",
    })),
  );
  const { busy, run } = useAction();
  const text = (k: keyof typeof f, label: string, max = 12) => (
    <Field label={label}>
      <input
        className={inputCls}
        maxLength={max}
        value={String(f[k])}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  const tick = (
    k: "pfEnabled" | "esiEnabled" | "ptEnabled" | "pfLimitToCeiling",
    label: string,
  ) => (
    <label className="flex items-center gap-2 text-sm">
      <input
        type="checkbox"
        checked={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.checked })}
      />
      {label}
    </label>
  );
  const upto = (v: string) => (v.trim() === "" ? null : toPaise(v));

  const save = () =>
    run(
      "rates",
      () =>
        sb<Overview>("payroll/settings", {
          method: "PUT",
          body: {
            ...f,
            pfEmployeePct: Number(f.pfEmployeePct),
            pfEmployerPct: Number(f.pfEmployerPct),
            pfPensionPct: Number(f.pfPensionPct),
            pfWageCeiling: toPaise(f.pfWageCeiling),
            esiEmployeePct: Number(f.esiEmployeePct),
            esiEmployerPct: Number(f.esiEmployerPct),
            esiWageLimit: toPaise(f.esiWageLimit),
            standardDeduction: toPaise(f.standardDeduction),
            rebateLimit: toPaise(f.rebateLimit),
            rebateMax: toPaise(f.rebateMax),
            cessPct: Number(f.cessPct),
            ptSlabs: pt.map((b) => ({
              upto: upto(b.upto),
              amount: toPaise(b.value),
              februaryAmount: upto(b.february),
            })),
            taxSlabs: tax.map((b) => ({ upto: upto(b.upto), pct: Number(b.value) })),
          },
        }),
      "Saved. Confirm the settings again before approving.",
    ).then((r) => r && onSaved(r));

  return (
    <Card className="space-y-5">
      <Field label="Loss of pay is worked out on">
        <select
          className={inputCls}
          value={f.lopBasis}
          onChange={(e) => setF({ ...f, lopBasis: e.target.value as Rates["lopBasis"] })}
        >
          <option value="CALENDAR">Days in the month</option>
          <option value="WORKING">Working days in the month</option>
          <option value="FIXED_30">A fixed 30 days</option>
        </select>
      </Field>
      <fieldset className="space-y-3">
        <legend className="font-semibold">Provident fund</legend>
        {tick("pfEnabled", "Deduct provident fund")}
        <div className="grid gap-3 sm:grid-cols-4">
          {text("pfEmployeePct", "Employee %", 6)}
          {text("pfEmployerPct", "Employer %", 6)}
          {text("pfPensionPct", "Of which pension %", 6)}
          {text("pfWageCeiling", "Wage ceiling (rupees)")}
        </div>
        {tick("pfLimitToCeiling", "Limit contributions to the wage ceiling")}
      </fieldset>
      <fieldset className="space-y-3">
        <legend className="font-semibold">ESI</legend>
        {tick("esiEnabled", "Deduct ESI")}
        <div className="grid gap-3 sm:grid-cols-3">
          {text("esiEmployeePct", "ESI employee %", 6)}
          {text("esiEmployerPct", "ESI employer %", 6)}
          {text("esiWageLimit", "Covered up to (rupees a month)")}
        </div>
      </fieldset>
      <fieldset className="space-y-3">
        <legend className="font-semibold">Professional tax</legend>
        {tick("ptEnabled", "Deduct professional tax")}
        <Bands
          name="Professional tax band"
          valueLabel="Tax a month"
          february
          bands={pt}
          onChange={setPt}
        />
      </fieldset>
      <fieldset className="space-y-3">
        <legend className="font-semibold">Income tax (for TDS estimates)</legend>
        <div className="grid gap-3 sm:grid-cols-4">
          {text("standardDeduction", "Standard deduction")}
          {text("rebateLimit", "Rebate up to income")}
          {text("rebateMax", "Largest rebate")}
          {text("cessPct", "Cess %", 6)}
        </div>
        <Bands name="Income tax band" valueLabel="Rate %" bands={tax} onChange={setTax} />
      </fieldset>
      <fieldset className="space-y-3">
        <legend className="font-semibold">School registration numbers</legend>
        <div className="grid gap-3 sm:grid-cols-4">
          {text("employerPan", "School PAN", 10)}
          {text("employerTan", "School TAN", 10)}
          {text("pfCode", "PF code", 30)}
          {text("esiCode", "ESI code", 30)}
        </div>
      </fieldset>
      <Btn variant="primary" busy={busy === "rates"} onClick={() => void save()}>
        Save statutory settings
      </Btn>
    </Card>
  );
}

function Bands({
  name,
  valueLabel,
  february,
  bands,
  onChange,
}: {
  name: string;
  valueLabel: string;
  february?: boolean;
  bands: Band[];
  onChange: (b: Band[]) => void;
}) {
  const set = (i: number, patch: Partial<Band>) =>
    onChange(bands.map((b, j) => (j === i ? { ...b, ...patch } : b)));
  const cell = (b: Band, i: number, k: keyof Band, label: string, caption: string) => (
    <label className="space-y-1">
      <span className="text-ink-muted block text-xs">{caption}</span>
      <input
        aria-label={`${name} ${i + 1}: ${label}`}
        className={`${inputCls} w-28!`}
        inputMode="decimal"
        value={b[k]}
        onChange={(e) => set(i, { [k]: e.target.value })}
      />
    </label>
  );
  return (
    <div className="space-y-2">
      <p className="text-ink-muted text-xs">
        Each band covers amounts up to its limit. Leave the limit of the last band empty.
      </p>
      {bands.map((b, i) => (
        <div key={i} className="flex flex-wrap items-end gap-2">
          {cell(b, i, "upto", "up to", "Up to")}
          {cell(b, i, "value", valueLabel, valueLabel)}
          {february && cell(b, i, "february", "February tax", "In February")}
          <Btn
            size="sm"
            variant="ghost"
            aria-label={`Remove ${name.toLowerCase()} ${i + 1}`}
            onClick={() => onChange(bands.filter((__, j) => j !== i))}
          >
            <Trash2 className="size-4" aria-hidden />
          </Btn>
        </div>
      ))}
      <Btn size="sm" onClick={() => onChange([...bands, { upto: "", value: "", february: "" }])}>
        Add {name.toLowerCase()}
      </Btn>
    </div>
  );
}

function Components({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const [f, setF] = useState({ code: "", name: "", kind: "EARNING", pfWage: false, esiWage: true });
  const { busy, run } = useAction();
  return (
    <section aria-labelledby="comp" className="space-y-3">
      <h2 id="comp" className="text-lg font-semibold">
        Pay components
      </h2>
      <Card className="space-y-3">
        <ul className="space-y-1 text-sm">
          {ov.components.map((c) => (
            <li key={c.id} className="flex flex-wrap items-center gap-2">
              <span className="flex-1">
                {c.name} ({c.code})
                <span className="text-ink-muted block text-xs">
                  {c.kind === "EARNING"
                    ? [
                        "Earning",
                        c.pfWage && "counts for PF",
                        c.esiWage && "counts for ESI",
                        c.taxable && "taxable",
                      ]
                        .filter(Boolean)
                        .join(", ")
                    : "Deduction"}
                </span>
              </span>
              {!c.active && <Badge>Not offered</Badge>}
              <Btn
                size="sm"
                variant="ghost"
                onClick={async () => {
                  const r = await run(
                    "component",
                    () =>
                      sb<Overview>(`payroll/components/${c.id}`, {
                        method: "PUT",
                        body: { ...c, active: !c.active },
                      }),
                    "Saved",
                  );
                  if (r) onChange(r);
                }}
              >
                {c.active ? `Stop offering ${c.code}` : `Offer ${c.code} again`}
              </Btn>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Short code">
            <input
              className={inputCls}
              maxLength={12}
              value={f.code}
              onChange={(e) => setF({ ...f, code: e.target.value })}
            />
          </Field>
          <Field label="Component name">
            <input
              className={inputCls}
              maxLength={60}
              value={f.name}
              onChange={(e) => setF({ ...f, name: e.target.value })}
            />
          </Field>
          <Field label="Adds or deducts">
            <select
              className={inputCls}
              value={f.kind}
              onChange={(e) => setF({ ...f, kind: e.target.value })}
            >
              <option value="EARNING">Earning</option>
              <option value="DEDUCTION">Deduction</option>
            </select>
          </Field>
          {f.kind === "EARNING" && (
            <>
              <label className="flex h-10 items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={f.pfWage}
                  onChange={(e) => setF({ ...f, pfWage: e.target.checked })}
                />
                Counts for PF
              </label>
              <label className="flex h-10 items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={f.esiWage}
                  onChange={(e) => setF({ ...f, esiWage: e.target.checked })}
                />
                Counts for ESI
              </label>
            </>
          )}
          <Btn
            size="sm"
            busy={busy === "add"}
            disabled={!f.code.trim() || !f.name.trim()}
            onClick={async () => {
              const r = await run(
                "add",
                () => sb<Overview>("payroll/components", { body: f }),
                "Added",
              );
              if (r) {
                onChange(r);
                setF({ code: "", name: "", kind: "EARNING", pfWage: false, esiWage: true });
              }
            }}
          >
            Add component
          </Btn>
        </div>
      </Card>
    </section>
  );
}
