"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { MARK_LABEL, clock, todayIst, type DaySheet } from "./types";

type Entry = { status: string; late: boolean };

export function AttendanceTab() {
  const [date, setDate] = useState(todayIst());
  const [sheet, setSheet] = useState<DaySheet | null>(null);
  const [edits, setEdits] = useState<Record<string, Entry>>({});
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("day", () => sb<DaySheet>(`hr/attendance?date=${date}`)).then((r) => {
          setSheet(r ?? null);
          setEdits({});
        }),
      0,
    );
    return () => clearTimeout(t);
  }, [date, run]);
  const entry = (id: string, status?: string | null, late = false): Entry =>
    edits[id] ?? { status: status ?? "", late };
  // Includes marks being cleared ("Not marked" on someone who had one).
  const changed = Object.entries(edits).filter(
    ([id, e]) => e.status || sheet?.staff.find((s) => s.staffId === id)?.status,
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <Field label="Date">
          <input
            className={inputCls}
            type="date"
            max={todayIst()}
            value={date}
            onChange={(e) => e.target.value && setDate(e.target.value)}
          />
        </Field>
        {sheet && sheet.staff.some((s) => !s.status) && (
          <Btn
            onClick={() =>
              setEdits({
                ...edits,
                ...Object.fromEntries(
                  sheet.staff
                    .filter((s) => !s.status && !edits[s.staffId]?.status)
                    .map((s) => [s.staffId, { status: "P", late: false }]),
                ),
              })
            }
          >
            Mark the rest present
          </Btn>
        )}
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={changed.length === 0}
          onClick={async () => {
            const r = await run(
              "save",
              () =>
                sb<DaySheet>("hr/attendance", {
                  method: "PUT",
                  body: {
                    date,
                    marks: changed.map(([staffId, e]) => ({ staffId, ...e })),
                  },
                }),
              "Attendance saved",
            );
            if (r) {
              setSheet(r);
              setEdits({});
            }
          }}
        >
          Save {changed.length || ""}
        </Btn>
      </div>
      {sheet && !sheet.workingDay && (
        <Card className="text-sm">
          {sheet.holiday ? `Holiday: ${sheet.holiday}.` : "Weekly off."} Marks are not counted in
          the register.
        </Card>
      )}
      {!sheet ? (
        <Loading />
      ) : sheet.staff.length === 0 ? (
        <Empty>No staff on this date.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {sheet.staff.map((s) => {
            const e = entry(s.staffId, s.status, s.late);
            return (
              <li key={s.staffId} className="flex flex-wrap items-center gap-3 px-4 py-2.5">
                <span className="min-w-[11rem] flex-1 text-sm">
                  <span className="font-medium">{s.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {s.employeeCode}
                    {s.checkIn ? ` · in ${clock(s.checkIn)}` : ""}
                    {s.checkOut ? ` · out ${clock(s.checkOut)}` : ""}
                    {s.distanceM != null ? ` · ${s.distanceM} m away` : ""}
                  </span>
                </span>
                {s.source === "LEAVE" ? (
                  <Badge tone="blue">
                    {s.status === "H" ? "Half-day leave" : "On approved leave"}
                  </Badge>
                ) : (
                  <>
                    <select
                      aria-label={`Attendance of ${s.name}`}
                      className={`${inputCls} w-auto!`}
                      value={e.status}
                      onChange={(ev) =>
                        setEdits({ ...edits, [s.staffId]: { ...e, status: ev.target.value } })
                      }
                    >
                      <option value="">Not marked</option>
                      {Object.entries(MARK_LABEL).map(([k, v]) => (
                        <option key={k} value={k}>
                          {v}
                        </option>
                      ))}
                    </select>
                    <label className="flex items-center gap-1.5 text-xs">
                      <input
                        type="checkbox"
                        aria-label={`${s.name} came late`}
                        disabled={!e.status}
                        checked={e.late}
                        onChange={(ev) =>
                          setEdits({ ...edits, [s.staffId]: { ...e, late: ev.target.checked } })
                        }
                      />
                      Late
                    </label>
                  </>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
