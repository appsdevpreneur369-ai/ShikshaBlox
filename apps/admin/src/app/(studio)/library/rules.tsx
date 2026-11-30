"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { toPaise, type Overview, type Settings } from "./types";

export function Rules({
  settings,
  onSaved,
}: {
  settings: Settings;
  onSaved: (o: Overview) => void;
}) {
  const [f, setF] = useState({
    studentLimit: String(settings.studentLimit),
    studentDays: String(settings.studentDays),
    staffLimit: String(settings.staffLimit),
    staffDays: String(settings.staffDays),
    renewals: String(settings.renewals),
    holdDays: String(settings.holdDays),
    finePerDay: String(settings.finePerDayPaise / 100),
    fineCap: String(settings.fineCapPaise / 100),
  });
  const { busy, run } = useAction();
  const fields: [keyof typeof f, string][] = [
    ["studentLimit", "Books a student may have"],
    ["studentDays", "Days a student keeps a book"],
    ["staffLimit", "Books staff may have"],
    ["staffDays", "Days staff keep a book"],
    ["renewals", "Renewals allowed"],
    ["holdDays", "Days a reserved book is held"],
    ["finePerDay", "Fine for each late day (₹, 0 = none)"],
    ["fineCap", "Highest late fine (₹, 0 = no limit)"],
  ];
  return (
    <Card className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2">
        {fields.map(([k, label]) => (
          <Field key={k} label={label}>
            <input
              className={inputCls}
              type="number"
              min={0}
              step={k.startsWith("fine") ? "0.5" : "1"}
              value={f[k]}
              onChange={(e) => setF({ ...f, [k]: e.target.value })}
            />
          </Field>
        ))}
      </div>
      <Btn
        variant="primary"
        busy={busy === "rules"}
        onClick={async () => {
          const o = await run(
            "rules",
            () =>
              sb<Overview>("library/settings", {
                method: "PUT",
                body: {
                  studentLimit: Number(f.studentLimit),
                  studentDays: Number(f.studentDays),
                  staffLimit: Number(f.staffLimit),
                  staffDays: Number(f.staffDays),
                  renewals: Number(f.renewals),
                  holdDays: Number(f.holdDays),
                  finePerDayPaise: toPaise(f.finePerDay),
                  fineCapPaise: toPaise(f.fineCap),
                },
              }),
            "Saved",
          );
          if (o) onSaved(o);
        }}
      >
        Save rules
      </Btn>
    </Card>
  );
}
