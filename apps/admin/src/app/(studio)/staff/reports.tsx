"use client";

import { useEffect, useState } from "react";
import { Download } from "lucide-react";
import { Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, todayIst, type Alert, type Overview, type Register } from "./types";

export function Reports({ ov, onOpen }: { ov: Overview; onOpen: (staffId: string) => void }) {
  const [month, setMonth] = useState(todayIst().slice(0, 7));
  const [reg, setReg] = useState<Register | null>(null);
  const [alerts, setAlerts] = useState<Alert[] | null>(null);
  const { run } = useAction();
  const attendance = ov.features.includes("staff_attendance");
  useEffect(() => {
    const t = setTimeout(
      () => void run("alerts", () => sb<Alert[]>("hr/alerts")).then((r) => setAlerts(r ?? [])),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  useEffect(() => {
    if (!attendance) return;
    const t = setTimeout(
      () =>
        void run("register", () => sb<Register>(`hr/register?month=${month}`)).then((r) =>
          setReg(r ?? null),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [month, attendance, run]);

  return (
    <div className="space-y-6">
      <section aria-labelledby="al" className="space-y-2">
        <h2 id="al" className="text-lg font-semibold">
          Needs attention
        </h2>
        {!alerts ? (
          <Loading />
        ) : alerts.length === 0 ? (
          <Empty>No verification or contract needs attention.</Empty>
        ) : (
          <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
            {alerts.map((a, i) => (
              <li key={i}>
                <button
                  type="button"
                  onClick={() => onOpen(a.staffId)}
                  className="flex w-full flex-wrap justify-between gap-2 px-4 py-2.5 text-left text-sm hover:bg-black/[0.02]"
                >
                  <span>
                    <span className="font-medium">{a.name}</span> · {a.what}
                  </span>
                  <span className="text-ink-muted">{a.on ? day(a.on) : ""}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
      {attendance && (
        <section aria-labelledby="reg" className="space-y-3">
          <h2 id="reg" className="text-lg font-semibold">
            Monthly register
          </h2>
          <div className="flex flex-wrap items-end gap-3">
            <Field label="Month">
              <input
                className={inputCls}
                type="month"
                max={todayIst().slice(0, 7)}
                value={month}
                onChange={(e) => e.target.value && setMonth(e.target.value)}
              />
            </Field>
            {ov.features.includes("payroll_inputs") && (
              <a
                href={`/api/backend/hr/register.csv?month=${month}`}
                download
                className="text-ink inline-flex h-10 items-center gap-1.5 rounded-full bg-white px-4 text-sm font-medium ring-1 ring-black/10 hover:bg-black/[0.03]"
              >
                <Download className="size-4" aria-hidden /> Payroll inputs (CSV)
              </a>
            )}
          </div>
          {!reg ? (
            <Loading />
          ) : (
            <>
              <p className="text-ink-muted text-xs">
                {reg.workingDays} working day(s) counted. Loss of pay is absence plus unpaid leave;
                unmarked days are not deducted. Swipe the table to see every column.
              </p>
              <Card className="overflow-x-auto p-0">
                <table className="w-full min-w-[40rem] text-sm">
                  <caption className="sr-only">Staff register for {reg.month}</caption>
                  <thead>
                    <tr className="text-ink-muted border-b border-black/10 text-left text-xs">
                      {[
                        "Name",
                        "Present",
                        "Paid leave",
                        "Unpaid",
                        "Absent",
                        "Unmarked",
                        "Late",
                        "Loss of pay",
                      ].map((h) => (
                        <th key={h} scope="col" className="px-3 py-2 font-medium">
                          {h}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {reg.rows.map((r) => (
                      <tr key={r.staffId} className="border-b border-black/5">
                        <th scope="row" className="px-3 py-2 text-left font-medium">
                          {r.name}
                        </th>
                        {[
                          r.present,
                          r.paidLeave,
                          r.unpaidLeave,
                          r.absent,
                          r.unmarked,
                          r.lateDays,
                          r.lossOfPay,
                        ].map((v, i) => (
                          <td key={i} className="px-3 py-2 tabular-nums">
                            {v}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </Card>
            </>
          )}
        </section>
      )}
    </div>
  );
}
