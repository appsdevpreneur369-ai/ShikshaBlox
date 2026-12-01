"use client";

import { useState } from "react";
import { Empty, inputCls, Loading, useAction } from "@/components/kit";
import { Problem, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Enrolment } from "./enrolment";
import { programmeName, type Home, type Row, type Send } from "./types";

export function CourseView({ home }: { home: Home }) {
  const [id, setId] = useState(home.courses[0]?.id ?? "");
  const { data, error, reload } = useLoad<Row[]>(id ? `programmes/courses/${id}` : null);
  const { run } = useAction();
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<unknown>(path, { method, body }), ok);
    if (r !== undefined) reload();
    return r !== undefined;
  };
  if (home.courses.length === 0) return <Empty>You have no programme courses.</Empty>;
  return (
    <div className="space-y-3">
      <label className="block text-sm font-medium">
        Course
        <select
          aria-label="Course"
          className={`${inputCls} mt-1`}
          value={id}
          onChange={(e) => setId(e.target.value)}
        >
          {home.courses.map((c) => (
            <option key={c.id} value={c.id}>
              {programmeName(c.programme)} · {c.name} ({c.students})
            </option>
          ))}
        </select>
      </label>
      <Problem text={error} />
      {!data ? (
        !error && <Loading />
      ) : data.length === 0 ? (
        <Empty>No students on this course yet.</Empty>
      ) : (
        data.map((r) => (
          <Enrolment
            key={r.enrolmentId}
            row={r}
            title={`${r.student}${r.level ? ` · ${r.level}` : ""}`}
            coordinator={home.coordinator}
            send={send}
          />
        ))
      )}
    </div>
  );
}
