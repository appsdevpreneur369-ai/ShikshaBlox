"use client";

import { useState } from "react";
import { Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { dayText, options, PupilPicker, RecordForm, useLoad, type Pupil } from "@/components/forms";
import { sb } from "@/lib/studio";
import { LEVEL, type Achievement } from "./types";

export function Achievements({ certificates }: { certificates: boolean }) {
  const { data: list, setData } = useLoad<Achievement[]>("activities/achievements");
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const { run } = useAction();
  if (!list) return <Loading />;
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="font-semibold">Record an achievement</h2>
        <PupilPicker onPick={setPupil} />
        {pupil && (
          <>
            <p className="text-sm font-medium">
              {pupil.name} {pupil.classLabel ? `· ${pupil.classLabel}` : ""}
            </p>
            <RecordForm
              key={pupil.id}
              submit="Save achievement"
              initial={{ level: "SCHOOL" }}
              fields={[
                { name: "title", label: "Event or achievement", required: true, maxLength: 120 },
                {
                  name: "level",
                  label: "Level",
                  type: "select",
                  required: true,
                  options: options(LEVEL),
                },
                { name: "award", label: "Position or award", maxLength: 80 },
                { name: "achievedOn", label: "Date (empty for today)", type: "date" },
              ]}
              onSubmit={async (v) => {
                const r = await run(
                  "add",
                  () =>
                    sb<Achievement[]>("activities/achievements", {
                      body: { ...v, studentId: pupil.id },
                    }),
                  "Achievement recorded",
                );
                if (r) {
                  setData(r);
                  setPupil(null);
                }
              }}
              onCancel={() => setPupil(null)}
            />
          </>
        )}
      </Card>
      {list.length === 0 && <Empty>No achievements recorded yet.</Empty>}
      <ul className="space-y-2">
        {list.map((a) => (
          <li key={a.id}>
            <Card className="flex flex-wrap items-center gap-3 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {a.studentName} · {a.title}
                </span>
                <span className="text-ink-muted block text-xs">
                  {LEVEL[a.level]}
                  {a.award ? ` · ${a.award}` : ""} · {dayText(a.achievedOn)} · {a.number}
                </span>
              </span>
              {certificates && (
                <a
                  href={`/print/achievement-certificate?id=${a.id}`}
                  target="_blank"
                  rel="noreferrer"
                  className="text-primary font-semibold underline"
                  aria-label={`Certificate for ${a.studentName}`}
                >
                  Certificate
                </a>
              )}
              <Btn
                size="sm"
                aria-label={`Remove ${a.title} of ${a.studentName}`}
                onClick={async () => {
                  const r = await run(
                    a.id,
                    () =>
                      sb<Achievement[]>(`activities/achievements/${a.id}`, { method: "DELETE" }),
                    "Removed",
                  );
                  if (r) setData(r);
                }}
              >
                Remove
              </Btn>
            </Card>
          </li>
        ))}
      </ul>
    </div>
  );
}
