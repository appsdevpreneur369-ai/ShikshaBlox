"use client";

import { useState } from "react";
import { Btn, Card, Empty } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import { GRADINGS, PROGRAMMES, programmeName, type Course, type Home, type Send } from "./types";

export function Setup({ home, send }: { home: Home; send: Send }) {
  const [editing, setEditing] = useState<Course | "new" | null>(null);
  return (
    <div className="space-y-4">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save course"
          initial={
            editing === "new"
              ? { active: true, credits: 1 }
              : {
                  ...editing,
                  criteria: editing.criteria.join("\n"),
                  boundaries: editing.boundaries.join(", "),
                }
          }
          fields={[
            {
              name: "programme",
              label: "Programme",
              type: "select",
              required: true,
              options: PROGRAMMES,
            },
            { name: "name", label: "Course name", required: true, maxLength: 120 },
            {
              name: "grading",
              label: "Grading",
              type: "select",
              required: true,
              options: GRADINGS,
            },
            {
              name: "teacherId",
              label: "Teacher",
              type: "select",
              options: home.teachers.map((t) => [t.id, t.name]),
            },
            {
              name: "criteria",
              label: "Four criteria, one on each line (criteria grading)",
              type: "textarea",
              maxLength: 400,
            },
            {
              name: "boundaries",
              label: "Lowest totals for grades 1 to 7 (empty for 1, 6, 10, 15, 19, 24, 28)",
              wide: true,
            },
            { name: "credits", label: "Credits", type: "number" },
            { name: "weighted", label: "Weighted in the grade point average", type: "checkbox" },
            { name: "active", label: "Offered now", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              editing === "new" ? "programmes/courses" : `programmes/courses/${editing.id}`,
              editing === "new" ? "POST" : "PUT",
              v,
              "Course saved",
            );
            if (ok) setEditing(null);
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setEditing("new")}>
          Add a course
        </Btn>
      )}
      {home.courses.length === 0 && <Empty>No courses yet.</Empty>}
      {home.courses.map((c) => (
        <Card key={c.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">{c.name}</span>
            <span className="text-ink-muted block text-xs">
              {programmeName(c.programme)} · {GRADINGS.find(([k]) => k === c.grading)?.[1]} ·{" "}
              {c.teacher ?? "no teacher"} · {c.students} students
              {c.active ? "" : " · not offered"}
            </span>
          </span>
          <Btn size="sm" aria-label={`Change ${c.name}`} onClick={() => setEditing(c)}>
            Change
          </Btn>
        </Card>
      ))}
      <RecordForm
        key={String(home.settings.sharePredictions)}
        title="School settings"
        submit="Save settings"
        initial={home.settings}
        fields={[
          {
            name: "schoolProfile",
            label: "School profile, printed on transcripts",
            type: "textarea",
            maxLength: 4000,
          },
          {
            name: "sharePredictions",
            label: "Families see approved predicted grades",
            type: "checkbox",
          },
        ]}
        onSubmit={async (v) => {
          await send("programmes/settings", "PUT", v, "Saved");
        }}
      />
    </div>
  );
}
