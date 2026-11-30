"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { StaffPayView } from "./staff-pay";
import { money, monthName, type Overview, type SalaryRow } from "./types";

export function Salaries({ ov }: { ov: Overview }) {
  const [rows, setRows] = useState<SalaryRow[] | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const [q, setQ] = useState("");
  const { run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("list", () => sb<SalaryRow[]>("payroll/salaries"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (open)
    return (
      <StaffPayView
        key={open}
        id={open}
        ov={ov}
        onBack={() => {
          setOpen(null);
          void load();
        }}
      />
    );
  if (!rows) return <Loading />;
  const shown = rows.filter((r) =>
    `${r.name} ${r.employeeCode} ${r.designation ?? ""}`.toLowerCase().includes(q.toLowerCase()),
  );
  return (
    <div className="space-y-4">
      <input
        aria-label="Search staff"
        placeholder="Search by name or code"
        className={`${inputCls} max-w-xs`}
        value={q}
        onChange={(e) => setQ(e.target.value)}
      />
      {shown.length === 0 ? (
        <Empty>No staff match. Add staff under Staff first.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {shown.map((r) => (
            <li key={r.staffId}>
              <button
                type="button"
                onClick={() => setOpen(r.staffId)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left text-sm hover:bg-black/[0.02]"
              >
                <span>
                  <span className="font-semibold">{r.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {r.employeeCode}
                    {r.designation ? ` · ${r.designation}` : ""}
                    {r.effectiveFrom ? ` · from ${monthName(r.effectiveFrom.slice(0, 7))}` : ""}
                  </span>
                </span>
                <span className="flex items-center gap-2">
                  {r.effectiveFrom && !r.bankComplete && (
                    <Badge tone="amber">No bank details</Badge>
                  )}
                  {r.effectiveFrom ? (
                    <span className="font-medium tabular-nums">{money(r.gross)} a month</span>
                  ) : (
                    <Badge tone="red">No salary set</Badge>
                  )}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
