"use client";

import { useEffect, useState } from "react";
import { Card } from "@/components/kit";
import { sb } from "@/lib/studio";
import { financialYear, money, monthName } from "../payroll/types";

type Mine = { id: string; month: string; status: string; net: number; paidOn?: string | null };

const link = "text-primary text-xs font-semibold underline";

/** The person's own approved payslips. Hidden when the school does not run payroll here. */
export function MyPayslips() {
  const [rows, setRows] = useState<Mine[]>([]);
  useEffect(() => {
    const t = setTimeout(
      () =>
        void sb<Mine[]>("my-pay")
          .then(setRows)
          // No payroll in the plan, or no salary yet: there is simply nothing to show.
          .catch(() => setRows([])),
      0,
    );
    return () => clearTimeout(t);
  }, []);
  if (rows.length === 0) return null;
  const years = [...new Set(rows.map((r) => financialYear(r.month)))];
  return (
    <Card className="space-y-2">
      <h2 className="font-semibold">My payslips</h2>
      <ul className="divide-y divide-black/5 text-sm">
        {rows.slice(0, 12).map((r) => (
          <li key={r.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <span>
              {monthName(r.month)}
              <span className="text-ink-muted block text-xs">
                {r.status === "PAID" ? "Paid" : "Approved, not yet paid"}
              </span>
            </span>
            <span className="flex items-center gap-3">
              <span className="font-medium tabular-nums">{money(r.net)}</span>
              <a
                href={`/print/payslip?id=${r.id}&mine=1`}
                target="_blank"
                rel="noreferrer"
                aria-label={`Payslip for ${monthName(r.month)}`}
                className={link}
              >
                Payslip
              </a>
            </span>
          </li>
        ))}
      </ul>
      <p className="flex flex-wrap gap-3">
        {years.map((y) => (
          <a
            key={y}
            href={`/print/salary-statement?year=${y}`}
            target="_blank"
            rel="noreferrer"
            className={link}
          >
            Salary and tax statement {y}
          </a>
        ))}
      </p>
    </Card>
  );
}
