"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls } from "@/components/kit";
import { timeText } from "@/components/forms";
import type { Detail } from "./types";

/** Headcounts on the day: everyone with consent, ticked as they are seen. */
export function DayOf({
  d,
  send,
}: {
  d: Detail;
  send: (path: string, method: string, body: unknown, ok: string) => Promise<boolean>;
}) {
  const going = d.students.filter((s) => s.consent === "GIVEN");
  const [here, setHere] = useState<string[]>([]);
  const [label, setLabel] = useState("");
  const [counting, setCounting] = useState(false);
  return (
    <section aria-labelledby="count" className="space-y-2">
      <h3 id="count" className="font-semibold">
        Headcounts
      </h3>
      {!counting ? (
        <Btn variant="primary" disabled={!going.length} onClick={() => setCounting(true)}>
          Start a headcount
        </Btn>
      ) : (
        <Card className="space-y-3">
          <Field label="Where or when">
            <input
              className={inputCls}
              maxLength={80}
              placeholder="Boarding the bus"
              value={label}
              onChange={(e) => setLabel(e.target.value)}
            />
          </Field>
          <p className="text-lg font-bold" role="status">
            {here.length} of {going.length} present
          </p>
          <ul className="divide-y divide-black/5">
            {going.map((s) => (
              <li key={s.studentId}>
                <label className="flex items-center gap-3 py-3">
                  <input
                    type="checkbox"
                    className="size-6"
                    checked={here.includes(s.studentId)}
                    onChange={(e) =>
                      setHere(
                        e.target.checked
                          ? [...here, s.studentId]
                          : here.filter((x) => x !== s.studentId),
                      )
                    }
                  />
                  <span>{s.name}</span>
                </label>
              </li>
            ))}
          </ul>
          <div className="flex gap-2">
            <Btn
              variant="primary"
              disabled={!label.trim()}
              onClick={async () => {
                const ok = await send(
                  `trips/${d.trip.id}/headcounts`,
                  "POST",
                  { label, present: here },
                  "Headcount saved",
                );
                if (ok) {
                  setCounting(false);
                  setHere([]);
                  setLabel("");
                }
              }}
            >
              Save headcount
            </Btn>
            <Btn onClick={() => setCounting(false)}>Cancel</Btn>
          </div>
        </Card>
      )}
      {d.checks.map((c) => (
        <Card key={c.id} className="p-3 text-sm">
          <p className="font-medium">
            {c.label}: {c.present} of {c.expected}
          </p>
          {c.missing && <p className="font-semibold text-red-700">Missing: {c.missing}</p>}
          <p className="text-ink-muted text-xs">
            {timeText(c.takenAt)} · {c.by}
          </p>
        </Card>
      ))}
    </section>
  );
}
