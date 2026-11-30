"use client";

import { useState } from "react";
import { Btn, Field, inputCls } from "@/components/kit";
import { CATEGORY_LABEL, todayIst, type Course } from "./types";

export function TrainingForm({
  courses,
  busy,
  disabled,
  saveLabel,
  onSave,
  onCancel,
}: {
  courses: Course[];
  busy: boolean;
  disabled?: boolean;
  saveLabel: string;
  onSave: (training: unknown) => Promise<void>;
  onCancel: () => void;
}) {
  const [f, setF] = useState({
    courseId: "",
    title: "",
    category: "TEACHING",
    provider: "",
    completedOn: todayIst(),
    hours: "",
    note: "",
  });
  const other = !f.courseId;
  const ready =
    !!f.completedOn && (!other || (!!f.title.trim() && f.hours !== "" && Number(f.hours) >= 0));
  return (
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Course">
          <select
            className={inputCls}
            value={f.courseId}
            onChange={(e) => setF({ ...f, courseId: e.target.value })}
          >
            <option value="">Something not in the list</option>
            {courses.map((c) => (
              <option key={c.id} value={c.id}>
                {c.title}
              </option>
            ))}
          </select>
        </Field>
        {other && (
          <>
            <Field label="Title of the training">
              <input
                className={inputCls}
                maxLength={120}
                value={f.title}
                onChange={(e) => setF({ ...f, title: e.target.value })}
              />
            </Field>
            <Field label="Kind">
              <select
                className={inputCls}
                value={f.category}
                onChange={(e) => setF({ ...f, category: e.target.value })}
              >
                {Object.entries(CATEGORY_LABEL).map(([k, v]) => (
                  <option key={k} value={k}>
                    {v}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Provider">
              <input
                className={inputCls}
                maxLength={120}
                value={f.provider}
                onChange={(e) => setF({ ...f, provider: e.target.value })}
              />
            </Field>
          </>
        )}
        <Field label="Completed on">
          <input
            className={inputCls}
            type="date"
            max={todayIst()}
            value={f.completedOn}
            onChange={(e) => setF({ ...f, completedOn: e.target.value })}
          />
        </Field>
        <Field label={other ? "Hours" : "Hours (if different)"}>
          <input
            className={inputCls}
            type="number"
            step="0.5"
            min={0}
            max={500}
            value={f.hours}
            onChange={(e) => setF({ ...f, hours: e.target.value })}
          />
        </Field>
        <Field label="Note">
          <input
            className={inputCls}
            maxLength={300}
            value={f.note}
            onChange={(e) => setF({ ...f, note: e.target.value })}
          />
        </Field>
      </div>
      <div className="flex gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy}
          disabled={!ready || disabled}
          onClick={() =>
            void onSave({
              courseId: f.courseId || null,
              title: other ? f.title : null,
              category: other ? f.category : null,
              provider: other ? f.provider || null : null,
              completedOn: f.completedOn,
              hours: f.hours === "" ? null : Number(f.hours),
              note: f.note || null,
            })
          }
        >
          {saveLabel}
        </Btn>
        <Btn size="sm" variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </div>
  );
}
