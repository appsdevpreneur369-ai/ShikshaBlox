"use client";

import { useState } from "react";
import { Btn, Card, Empty } from "@/components/kit";
import { PupilPicker, RecordForm, type Pupil } from "@/components/forms";
import { Student } from "./student";
import { PROGRAMMES, programmeName, type Home, type Send } from "./types";

export function Students({ home, send }: { home: Home; send: Send }) {
  const [open, setOpen] = useState<string | null>(null);
  const [pupil, setPupil] = useState<Pupil | null>(null);
  if (open)
    return (
      <div className="space-y-3">
        <Btn size="sm" onClick={() => setOpen(null)}>
          Back to the list
        </Btn>
        <Student id={open} home={home} onLeft={() => setOpen(null)} />
      </div>
    );
  return (
    <div className="space-y-3">
      {home.coordinator && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Put a student in a programme</h2>
          <PupilPicker onPick={setPupil} />
          {pupil && (
            <RecordForm
              key={pupil.id}
              title={pupil.name}
              submit="Add to programme"
              fields={[
                {
                  name: "programme",
                  label: "Programme",
                  type: "select",
                  required: true,
                  options: PROGRAMMES,
                },
                { name: "session", label: "Session or cohort", maxLength: 40 },
              ]}
              onSubmit={async (v) => {
                if (
                  await send("programmes/students", "POST", { ...v, studentId: pupil.id }, "Added")
                ) {
                  setOpen(pupil.id);
                  setPupil(null);
                }
              }}
              onCancel={() => setPupil(null)}
            />
          )}
        </Card>
      )}
      {home.students.length === 0 && <Empty>No students in a programme yet.</Empty>}
      {home.students.map((s) => (
        <Card key={s.studentId} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">{s.name}</span>
            <span className="text-ink-muted block text-xs">
              {[programmeName(s.programme), s.classLabel, s.session].filter(Boolean).join(" · ")}
            </span>
          </span>
          <Btn size="sm" aria-label={`Open ${s.name}`} onClick={() => setOpen(s.studentId)}>
            Open
          </Btn>
        </Card>
      ))}
    </div>
  );
}
