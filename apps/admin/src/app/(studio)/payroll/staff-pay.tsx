"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Trash2 } from "lucide-react";
import { Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  asRupees,
  money,
  monthName,
  toPaise,
  todayIst,
  type Overview,
  type StaffPay,
  type TaxEstimate,
} from "./types";

export function StaffPayView({ id, ov, onBack }: { id: string; ov: Overview; onBack: () => void }) {
  const [d, setD] = useState<StaffPay | null>(null);
  const { run } = useAction();
  const load = useCallback(async () => {
    const x = await run("load", () => sb<StaffPay>(`payroll/staff/${id}`));
    if (x) setD(x);
  }, [id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!d) return <Loading />;
  return (
    <div className="space-y-4">
      <Btn size="sm" variant="ghost" onClick={onBack}>
        <ArrowLeft className="size-4" aria-hidden /> All salaries
      </Btn>
      <h2 className="text-xl font-bold">
        {d.name}{" "}
        <span className="text-ink-muted text-sm font-normal">
          {d.employeeCode}
          {d.designation ? ` · ${d.designation}` : ""}
        </span>
      </h2>
      <SalaryForm key={d.structures[0]?.id ?? "new"} d={d} ov={ov} onSaved={setD} />
      <ProfileForm d={d} onSaved={setD} />
      {d.structures.length > 0 && <History d={d} onSaved={setD} />}
    </div>
  );
}

function SalaryForm({
  d,
  ov,
  onSaved,
}: {
  d: StaffPay;
  ov: Overview;
  onSaved: (d: StaffPay) => void;
}) {
  const last = d.structures[0];
  const [from, setFrom] = useState(todayIst().slice(0, 7));
  const [amounts, setAmounts] = useState<Record<string, string>>(() =>
    Object.fromEntries((last?.lines ?? []).map((l) => [l.componentId, asRupees(l.amount)])),
  );
  const [tds, setTds] = useState(last ? asRupees(last.monthlyTds) : "");
  const [flags, setFlags] = useState({
    pf: last?.pf ?? ov.settings.values.pfEnabled,
    esi: last?.esi ?? false,
    pt: last?.pt ?? ov.settings.values.ptEnabled,
  });
  const [estimate, setEstimate] = useState<TaxEstimate | null>(null);
  const { busy, run } = useAction();
  const shown = ov.components.filter((c) => c.active || amounts[c.id]);
  const total = (kind: string, taxableOnly = false) =>
    shown
      .filter((c) => c.kind === kind && (!taxableOnly || c.taxable))
      .reduce((sum, c) => sum + (toPaise(amounts[c.id] ?? "") ?? 0), 0);
  const gross = total("EARNING");
  const invalid = Object.values(amounts).some((v) => v.trim() !== "" && toPaise(v) === null);

  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Monthly salary</h3>
      <div className="grid gap-3 sm:grid-cols-3">
        {shown.map((c) => (
          <Field key={c.id} label={c.kind === "DEDUCTION" ? `${c.name} (deducted)` : c.name}>
            <input
              className={inputCls}
              inputMode="decimal"
              value={amounts[c.id] ?? ""}
              onChange={(e) => {
                setAmounts({ ...amounts, [c.id]: e.target.value });
                setEstimate(null);
              }}
            />
          </Field>
        ))}
      </div>
      <p className="text-sm font-medium">
        Gross {money(gross)} a month
        {total("DEDUCTION") ? `, fixed deductions ${money(total("DEDUCTION"))}` : ""}
      </p>
      <div className="flex flex-wrap gap-4 text-sm">
        {(
          [
            ["pf", "Provident fund"],
            ["esi", "ESI"],
            ["pt", "Professional tax"],
          ] as const
        ).map(([k, label]) => (
          <label key={k} className="flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={flags[k]}
              onChange={(e) => setFlags({ ...flags, [k]: e.target.checked })}
            />
            {label}
          </label>
        ))}
      </div>
      <div className="flex flex-wrap items-end gap-2">
        <Field label="TDS each month">
          <input
            className={inputCls}
            inputMode="decimal"
            value={tds}
            onChange={(e) => setTds(e.target.value)}
          />
        </Field>
        {ov.features.includes("statutory_deductions") && (
          <Btn
            size="sm"
            busy={busy === "estimate"}
            disabled={!gross}
            onClick={async () => {
              const x = await run("estimate", () =>
                sb<TaxEstimate>(`payroll/tax-estimate?monthlyTaxable=${total("EARNING", true)}`),
              );
              if (x) setEstimate(x);
            }}
          >
            Estimate TDS
          </Btn>
        )}
      </div>
      {estimate && (
        <div className="space-y-2 rounded-xl bg-indigo-50 p-3 text-sm text-indigo-950">
          <p>
            A year at this salary is {money(estimate.annualIncome)}; taxable{" "}
            {money(estimate.taxableIncome)} after the standard deduction. Tax with cess{" "}
            {money(estimate.annualTax)}, about <strong>{money(estimate.monthlyTds)}</strong> a
            month.
          </p>
          <p className="text-xs">
            New regime estimate only. It ignores other income, other deductions and surcharge.
          </p>
          <Btn size="sm" onClick={() => setTds(asRupees(estimate.monthlyTds))}>
            Use {money(estimate.monthlyTds)}
          </Btn>
        </div>
      )}
      <div className="flex flex-wrap items-end gap-2">
        <Field label="Applies from">
          <input
            className={inputCls}
            type="month"
            value={from}
            onChange={(e) => setFrom(e.target.value)}
          />
        </Field>
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={!gross || !from || invalid}
          onClick={async () => {
            const x = await run(
              "save",
              () =>
                sb<StaffPay>(`payroll/staff/${d.staffId}/salary`, {
                  body: {
                    effectiveFrom: from,
                    lines: shown.map((c) => ({
                      componentId: c.id,
                      amount: toPaise(amounts[c.id] ?? ""),
                    })),
                    monthlyTds: toPaise(tds) ?? 0,
                    ...flags,
                    note: null,
                  },
                }),
              "Salary saved",
            );
            if (x) onSaved(x);
          }}
        >
          Save salary
        </Btn>
      </div>
    </Card>
  );
}

function ProfileForm({ d, onSaved }: { d: StaffPay; onSaved: (d: StaffPay) => void }) {
  const p = d.profile;
  const [f, setF] = useState({
    pan: p.pan ?? "",
    uan: p.uan ?? "",
    esiNumber: p.esiNumber ?? "",
    bankName: p.bankName ?? "",
    ifsc: p.ifsc ?? "",
    accountNumber: "",
  });
  const { busy, run } = useAction();
  const fields: [keyof typeof f, string, number][] = [
    ["pan", "PAN", 10],
    ["uan", "UAN (provident fund)", 12],
    ["esiNumber", "ESI number", 17],
    ["bankName", "Bank name", 80],
    ["ifsc", "IFSC", 11],
    ["accountNumber", "Account number", 24],
  ];
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Bank and statutory numbers</h3>
      <div className="grid gap-3 sm:grid-cols-3">
        {fields.map(([k, label, max]) => (
          <Field
            key={k}
            label={label}
            hint={
              k === "accountNumber" && p.accountEnding
                ? `Saved, ending ${p.accountEnding}. Leave empty to keep it.`
                : undefined
            }
          >
            <input
              className={inputCls}
              maxLength={max}
              autoComplete="off"
              value={f[k]}
              onChange={(e) => setF({ ...f, [k]: e.target.value })}
            />
          </Field>
        ))}
      </div>
      <Btn
        busy={busy === "profile"}
        onClick={async () => {
          const x = await run(
            "profile",
            () =>
              sb<StaffPay>(`payroll/staff/${d.staffId}/profile`, {
                method: "PUT",
                body: { ...f, accountNumber: f.accountNumber.trim() || null },
              }),
            "Details saved",
          );
          if (x) {
            setF((v) => ({ ...v, accountNumber: "" }));
            onSaved(x);
          }
        }}
      >
        Save bank details
      </Btn>
    </Card>
  );
}

function History({ d, onSaved }: { d: StaffPay; onSaved: (d: StaffPay) => void }) {
  const { run } = useAction();
  return (
    <Card className="space-y-2">
      <h3 className="font-semibold">Salary history</h3>
      <ul className="divide-y divide-black/5 text-sm">
        {d.structures.map((s) => (
          <li key={s.id} className="flex flex-wrap items-center gap-2 py-2">
            <span className="flex-1">
              <span className="font-medium">From {monthName(s.effectiveFrom)}</span>
              <span className="text-ink-muted block text-xs">
                {s.lines.map((l) => `${l.name} ${money(l.amount)}`).join(" · ")}
              </span>
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Remove salary from ${monthName(s.effectiveFrom)}`}
              onClick={async () => {
                const x = await run(
                  "delete",
                  () => sb<StaffPay>(`payroll/salary/${s.id}`, { method: "DELETE" }),
                  "Removed. Payslips already made are unchanged.",
                );
                if (x) onSaved(x);
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          </li>
        ))}
      </ul>
    </Card>
  );
}
