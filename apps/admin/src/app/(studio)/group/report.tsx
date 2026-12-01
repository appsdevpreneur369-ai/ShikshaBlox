"use client";

import { Card, Loading } from "@/components/kit";
import { Problem, rupees, useLoad } from "@/components/forms";
import type { Row } from "./types";

export function Report() {
  const { data, error } = useLoad<Row[]>("group/report");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const show = (v: number | null | undefined, f: (n: number) => string = String) =>
    v == null ? "Not shared" : f(v);
  return (
    <div className="space-y-2">
      <p className="text-ink-muted text-sm">
        Totals only: students enrolled, active staff, attendance over 30 days, receipts this month
        and fees overdue. Each school chooses what it shares.
      </p>
      {data.map((r) => (
        <Card key={r.school} className="p-4 text-sm">
          <h2 className="font-semibold">
            {r.school}
            {r.lead ? " (you)" : ""}
          </h2>
          <dl className="mt-2 grid grid-cols-2 gap-2 sm:grid-cols-5">
            {(
              [
                ["Students", show(r.students)],
                ["Staff", show(r.staff)],
                [
                  "Attendance",
                  r.attendancePercent == null ? "No figure" : `${r.attendancePercent}%`,
                ],
                ["Collected", show(r.collectedPaise, rupees)],
                ["Overdue", show(r.overduePaise, rupees)],
              ] as [string, string][]
            ).map(([label, value]) => (
              <div key={label}>
                <dt className="text-ink-muted text-xs">{label}</dt>
                <dd className="font-semibold">{value}</dd>
              </div>
            ))}
          </dl>
        </Card>
      ))}
    </div>
  );
}
