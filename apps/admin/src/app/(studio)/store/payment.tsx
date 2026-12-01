"use client";

import { Field, inputCls } from "@/components/kit";
import { useLoad } from "@/components/forms";
import { PAYMENT } from "./types";

export type Pay = { payment: string; reference: string; headId: string };
export const cash: Pay = { payment: "CASH", reference: "", headId: "" };

/** How the buyer pays; "added to fees" is offered only for a student. */
export function Payment({
  value,
  onChange,
  fees,
}: {
  value: Pay;
  onChange: (p: Pay) => void;
  fees: boolean;
}) {
  const { data } = useLoad<{ heads: { id: string; name: string; active: boolean }[] }>(
    value.payment === "FEES" ? "fees/overview" : null,
  );
  return (
    <div className="grid gap-2 sm:grid-cols-2">
      <Field label="Payment">
        <select
          className={inputCls}
          value={value.payment}
          onChange={(e) => onChange({ ...value, payment: e.target.value })}
        >
          {Object.entries(PAYMENT)
            .filter(([k]) => fees || k !== "FEES")
            .map(([k, label]) => (
              <option key={k} value={k}>
                {label}
              </option>
            ))}
        </select>
      </Field>
      {value.payment === "FEES" ? (
        <Field label="Fee head">
          <select
            className={inputCls}
            required
            value={value.headId}
            onChange={(e) => onChange({ ...value, headId: e.target.value })}
          >
            <option value="">Choose…</option>
            {(data?.heads ?? [])
              .filter((h) => h.active)
              .map((h) => (
                <option key={h.id} value={h.id}>
                  {h.name}
                </option>
              ))}
          </select>
        </Field>
      ) : (
        value.payment !== "CASH" && (
          <Field label="Transaction reference">
            <input
              className={inputCls}
              maxLength={80}
              value={value.reference}
              onChange={(e) => onChange({ ...value, reference: e.target.value })}
            />
          </Field>
        )
      )}
    </div>
  );
}
