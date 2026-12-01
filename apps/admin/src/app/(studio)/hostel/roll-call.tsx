"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { MARK, type House, type RollCall } from "./types";

export function RollCallView({ houses }: { houses: House[] }) {
  const [house, setHouse] = useState(houses[0]?.id ?? "");
  const [slot, setSlot] = useState("NIGHT");
  const path = house ? `hostel/roll-call?hostelId=${house}&slot=${slot}` : null;
  const { data, setData } = useLoad<RollCall>(path);
  const [changed, setChanged] = useState<{ path: string; marks: Record<string, string> } | null>(
    null,
  );
  const { busy, run } = useAction();
  if (houses.length === 0) return <Empty>Add a hostel and rooms first.</Empty>;
  const marks: Record<string, string> = {
    ...Object.fromEntries(
      (data?.marks ?? []).filter((m) => m.status).map((m) => [m.studentId, m.status!]),
    ),
    ...(changed && changed.path === path ? changed.marks : {}),
  };
  const set = (more: Record<string, string>) =>
    setChanged({
      path: path!,
      marks: { ...(changed?.path === path ? changed.marks : {}), ...more },
    });
  const left = (data?.marks ?? []).filter((m) => !marks[m.studentId]).length;
  return (
    <div className="space-y-3">
      <Card className="grid gap-3 sm:grid-cols-2">
        <Field label="Hostel">
          <select className={inputCls} value={house} onChange={(e) => setHouse(e.target.value)}>
            {houses.map((h) => (
              <option key={h.id} value={h.id}>
                {h.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Roll call">
          <select className={inputCls} value={slot} onChange={(e) => setSlot(e.target.value)}>
            <option value="MORNING">Morning</option>
            <option value="EVENING">Evening</option>
            <option value="NIGHT">Night</option>
          </select>
        </Field>
      </Card>
      {data && data.marks.length === 0 && <Empty>No boarders in this hostel.</Empty>}
      {data && data.marks.length > 0 && (
        <Card className="space-y-3">
          <p role="status" className="font-bold">
            {data.takenAt ? `Saved ${timeText(data.takenAt)} · ` : ""}
            {left ? `${left} not yet marked` : "Everyone marked"}
          </p>
          <ul className="divide-y divide-black/5">
            {data.marks.map((m) => (
              <li key={m.studentId} className="flex flex-wrap items-center gap-2 py-2 text-sm">
                <span className="min-w-32 flex-1">
                  <span className="font-medium">{m.name}</span>
                  <span className="text-ink-muted block text-xs">Room {m.room}</span>
                </span>
                <span className="flex flex-wrap gap-1" role="group" aria-label={m.name}>
                  {Object.entries(MARK).map(([k, label]) => (
                    <button
                      key={k}
                      type="button"
                      aria-pressed={marks[m.studentId] === k}
                      onClick={() => set({ [m.studentId]: k })}
                      className={`rounded-full px-3 py-1.5 text-xs font-semibold ring-1 ring-black/10 ${marks[m.studentId] === k ? (k === "ABSENT" ? "bg-red-600 text-white" : "bg-primary text-on-primary") : "bg-white"}`}
                    >
                      {label}
                    </button>
                  ))}
                </span>
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap gap-2">
            <Btn
              onClick={() =>
                set(
                  Object.fromEntries(
                    data.marks
                      .filter((m) => !marks[m.studentId])
                      .map((m) => [m.studentId, "PRESENT"]),
                  ),
                )
              }
            >
              Mark the rest present
            </Btn>
            <Btn
              variant="primary"
              busy={busy === "roll"}
              disabled={left > 0}
              onClick={async () => {
                const r = await run(
                  "roll",
                  () =>
                    sb<RollCall>("hostel/roll-call", {
                      body: {
                        hostelId: house,
                        slot,
                        marks: Object.entries(marks).map(([studentId, status]) => ({
                          studentId,
                          status,
                        })),
                      },
                    }),
                  "Roll call saved",
                );
                if (r) {
                  setData(r);
                  setChanged(null);
                }
              }}
            >
              Save roll call
            </Btn>
          </div>
        </Card>
      )}
    </div>
  );
}
