"use client";

import { useState } from "react";
import { Btn, Field, inputCls } from "@/components/kit";
import { toPaise } from "./types";

type Kind = "EARNING" | "DEDUCTION" | "UNPAID_DAYS" | "TDS" | "EXCLUDE";

export function AdjustForm({
  name,
  busy,
  onSave,
  onCancel,
}: {
  name: string;
  busy: boolean;
  onSave: (body: {
    kind: Kind;
    label?: string;
    amount?: number | null;
    days?: number | null;
    taxable?: boolean;
  }) => void;
  onCancel: () => void;
}) {
  const [kind, setKind] = useState<Kind>("EARNING");
  const [label, setLabel] = useState("");
  const [value, setValue] = useState("");
  const [taxable, setTaxable] = useState(true);
  const money = kind === "EARNING" || kind === "DEDUCTION";
  const ready =
    kind === "EXCLUDE" ||
    (kind === "UNPAID_DAYS"
      ? value !== "" && Number(value) >= 0
      : toPaise(value) !== null && (!money || (!!label.trim() && toPaise(value)! > 0)));

  return (
    <div className="space-y-3 rounded-xl bg-black/[0.02] p-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Change">
          <select
            className={inputCls}
            value={kind}
            onChange={(e) => {
              setKind(e.target.value as Kind);
              setValue("");
            }}
          >
            <option value="EARNING">Add an earning (bonus, arrears)</option>
            <option value="DEDUCTION">Add a deduction (advance)</option>
            <option value="UNPAID_DAYS">Set loss of pay days</option>
            <option value="TDS">Set TDS for this month</option>
            <option value="EXCLUDE">Leave out of this run</option>
          </select>
        </Field>
        {(money || kind === "EXCLUDE") && (
          <Field label={kind === "EXCLUDE" ? "Reason" : "Description"}>
            <input
              className={inputCls}
              maxLength={80}
              value={label}
              onChange={(e) => setLabel(e.target.value)}
            />
          </Field>
        )}
        {kind !== "EXCLUDE" && (
          <Field label={kind === "UNPAID_DAYS" ? "Days" : "Amount in rupees"}>
            <input
              className={inputCls}
              inputMode="decimal"
              value={value}
              onChange={(e) => setValue(e.target.value)}
            />
          </Field>
        )}
      </div>
      {kind === "EARNING" && (
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={taxable} onChange={(e) => setTaxable(e.target.checked)} />
          Counts as taxable salary
        </label>
      )}
      <div className="flex flex-wrap gap-2">
        <Btn
          size="sm"
          variant="primary"
          disabled={!ready}
          busy={busy}
          aria-label={`Save change for ${name}`}
          onClick={() =>
            onSave({
              kind,
              label: label.trim() || undefined,
              amount: money || kind === "TDS" ? toPaise(value) : undefined,
              days: kind === "UNPAID_DAYS" ? Number(value) : undefined,
              taxable,
            })
          }
        >
          Save change
        </Btn>
        <Btn size="sm" variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </div>
  );
}
