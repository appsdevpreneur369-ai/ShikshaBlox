"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, RecordForm, useLoad, type Option } from "@/components/forms";
import { sb } from "@/lib/studio";
import { CourseView } from "./course";
import type { Course, Detail } from "./types";

export function LearningPage() {
  const [open, setOpen] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const { data, error, reload } = useLoad<{ courses: Course[] }>("learning");
  const { data: sections } = useLoad<Option[]>("lookup/sections");
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <CourseView
        key={open}
        id={open}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-4">
      <PageHeader
        title="Learning"
        subtitle="Course spaces for a class: lessons, live classes and quizzes."
      />
      {adding ? (
        <RecordForm
          title="New course space"
          submit="Create course"
          fields={[
            {
              name: "sectionId",
              label: "Class",
              type: "select",
              required: true,
              options: (sections ?? []).map((s) => [s.id, s.label]),
            },
            { name: "subject", label: "Subject", required: true, maxLength: 60 },
            { name: "title", label: "Title", required: true, maxLength: 120, wide: true },
            { name: "description", label: "Description", type: "textarea", maxLength: 1000 },
          ]}
          onSubmit={async (v) => {
            const r = await run(
              "add",
              () => sb<Detail>("learning/courses", { body: v }),
              "Course created",
            );
            if (r) {
              setAdding(false);
              setOpen(r.course.id);
            }
          }}
          onCancel={() => setAdding(false)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setAdding(true)}>
          New course space
        </Btn>
      )}
      {data.courses.length === 0 && <Empty>No course spaces yet.</Empty>}
      <ul className="grid gap-2 sm:grid-cols-2">
        {data.courses.map((c) => (
          <li key={c.id}>
            <button type="button" className="w-full text-left" onClick={() => setOpen(c.id)}>
              <Card className="p-4 text-sm">
                <p className="font-semibold">{c.title}</p>
                <p className="text-ink-muted text-xs">
                  {c.classLabel} · {c.subject}
                  {c.teacher ? ` · ${c.teacher}` : ""}
                </p>
                <p className="mt-1">
                  {c.lessons} lessons · {c.quizzes} quizzes · {c.learners} learners
                </p>
                <p className="mt-1">
                  <Badge tone={c.published ? "green" : "gray"}>
                    {c.published ? "Visible to families" : "Draft"}
                  </Badge>
                </p>
              </Card>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
