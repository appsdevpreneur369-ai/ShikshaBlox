"use client";

import { useState } from "react";
import { Btn, Field, inputCls } from "@/components/kit";
import { todayIst } from "./types";

export type LeaveBody = {
  typeId: string;
  from: string;
  to: string;
  halfDay: boolean;
  reason: string;
};

export function LeaveForm({
  types,
  onSubmit,
}: {
  types: { id: string; name: string }[];
  /** Resolves true when the application was accepted, so the form can be cleared. */
  onSubmit: (body: LeaveBody) => Promise<boolean>;
}) {
  const empty = { typeId: "", from: todayIst(), to: todayIst(), halfDay: false, reason: "" };
  const [f, setF] = useState(empty);
  const [busy, setBusy] = useState(false);
  return (
    <div className="space-y-2">
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label="Type of leave">
          <select
            className={inputCls}
            value={f.typeId}
            onChange={(e) => setF({ ...f, typeId: e.target.value })}
          >
            <option value="">Choose…</option>
            {types.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="From">
          <input
            className={inputCls}
            type="date"
            value={f.from}
            onChange={(e) =>
              setF({
                ...f,
                from: e.target.value,
                to: f.halfDay || f.to < e.target.value ? e.target.value : f.to,
              })
            }
          />
        </Field>
        <Field label="To">
          <input
            className={inputCls}
            type="date"
            min={f.from}
            disabled={f.halfDay}
            value={f.to}
            onChange={(e) => setF({ ...f, to: e.target.value })}
          />
        </Field>
        <Field label="Reason">
          <input
            className={inputCls}
            maxLength={300}
            value={f.reason}
            onChange={(e) => setF({ ...f, reason: e.target.value })}
          />
        </Field>
      </div>
      <div className="flex flex-wrap items-center gap-4">
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={f.halfDay}
            onChange={(e) => setF({ ...f, halfDay: e.target.checked, to: f.from })}
          />
          Half day
        </label>
        <Btn
          variant="primary"
          size="sm"
          busy={busy}
          disabled={!f.typeId || !f.from || !f.reason.trim()}
          onClick={async () => {
            setBusy(true);
            if (await onSubmit(f)) setF(empty);
            setBusy(false);
          }}
        >
          Apply for leave
        </Btn>
      </div>
    </div>
  );
}
