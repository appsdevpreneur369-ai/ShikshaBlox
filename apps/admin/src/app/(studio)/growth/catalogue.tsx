"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { AUDIENCE_LABEL, CATEGORY_LABEL, type Course, type Summary } from "./types";

const EMPTY = {
  title: "",
  provider: "",
  category: "TEACHING",
  hours: "",
  validMonths: "",
  mandatoryFor: "NONE",
};

export function Catalogue({
  summary,
  onSummary,
}: {
  summary: Summary;
  onSummary: (s: Summary) => void;
}) {
  const [courses, setCourses] = useState<Course[] | null>(null);
  const [f, setF] = useState(EMPTY);
  const [target, setTarget] = useState(String(summary.targetHours));
  const [start, setStart] = useState(String(summary.yearStart));
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("courses", () => sb<Course[]>("growth/courses")).then((r) => setCourses(r ?? [])),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  if (!courses) return <Loading />;

  return (
    <div className="space-y-6">
      <section aria-labelledby="tar" className="space-y-3">
        <h2 id="tar" className="text-lg font-semibold">
          Yearly target
        </h2>
        <Card className="flex flex-wrap items-end gap-3">
          <Field label="Hours per person each year">
            <input
              className={inputCls}
              type="number"
              step="0.5"
              min={0}
              max={500}
              value={target}
              onChange={(e) => setTarget(e.target.value)}
            />
          </Field>
          <Field label="Training year starts">
            <select className={inputCls} value={start} onChange={(e) => setStart(e.target.value)}>
              <option value="1">January</option>
              <option value="4">April</option>
              <option value="6">June</option>
            </select>
          </Field>
          <Btn
            busy={busy === "target"}
            onClick={async () => {
              const r = await run(
                "target",
                () =>
                  sb<Summary>("growth/settings", {
                    method: "PUT",
                    body: { targetHours: Number(target || 0), yearStart: Number(start) },
                  }),
                "Saved",
              );
              if (r) onSummary(r);
            }}
          >
            Save target
          </Btn>
        </Card>
      </section>

      <section aria-labelledby="cat" className="space-y-3">
        <h2 id="cat" className="text-lg font-semibold">
          Courses
        </h2>
        <Card className="space-y-3">
          <ul className="space-y-2 text-sm">
            {courses.map((c) => (
              <li key={c.id} className="flex flex-wrap items-center gap-2">
                <span className="flex-1">
                  {c.title}
                  <span className="text-ink-muted block text-xs">
                    {[
                      CATEGORY_LABEL[c.category],
                      `${c.hours} hours`,
                      c.validMonths ? `valid ${c.validMonths} months` : "does not expire",
                      AUDIENCE_LABEL[c.mandatoryFor],
                    ].join(" · ")}
                  </span>
                </span>
                {!c.active && <Badge>Not offered</Badge>}
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`${c.active ? "Stop offering" : "Offer again"}: ${c.title}`}
                  onClick={async () => {
                    const r = await run(
                      "course",
                      () =>
                        sb<Course[]>(`growth/courses/${c.id}`, {
                          method: "PUT",
                          body: { ...c, active: !c.active },
                        }),
                      "Saved",
                    );
                    if (r) setCourses(r);
                  }}
                >
                  {c.active ? "Stop offering" : "Offer again"}
                </Btn>
              </li>
            ))}
          </ul>
        </Card>
        <Card className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="Course title">
              <input
                className={inputCls}
                maxLength={120}
                value={f.title}
                onChange={(e) => setF({ ...f, title: e.target.value })}
              />
            </Field>
            <Field label="Training provider">
              <input
                className={inputCls}
                maxLength={120}
                value={f.provider}
                onChange={(e) => setF({ ...f, provider: e.target.value })}
              />
            </Field>
            <Field label="Subject of the course">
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
            <Field label="Length in hours">
              <input
                className={inputCls}
                type="number"
                step="0.5"
                min={0}
                value={f.hours}
                onChange={(e) => setF({ ...f, hours: e.target.value })}
              />
            </Field>
            <Field label="Valid for (months)" hint="Leave empty if it does not expire.">
              <input
                className={inputCls}
                type="number"
                min={1}
                max={120}
                value={f.validMonths}
                onChange={(e) => setF({ ...f, validMonths: e.target.value })}
              />
            </Field>
            <Field label="Who must do it">
              <select
                className={inputCls}
                value={f.mandatoryFor}
                onChange={(e) => setF({ ...f, mandatoryFor: e.target.value })}
              >
                {Object.entries(AUDIENCE_LABEL).map(([k, v]) => (
                  <option key={k} value={k}>
                    {v}
                  </option>
                ))}
              </select>
            </Field>
          </div>
          <Btn
            disabled={!f.title.trim()}
            busy={busy === "add"}
            onClick={async () => {
              const r = await run(
                "add",
                () =>
                  sb<Course[]>("growth/courses", {
                    body: {
                      ...f,
                      hours: Number(f.hours || 0),
                      validMonths: f.validMonths ? Number(f.validMonths) : null,
                    },
                  }),
                "Course added",
              );
              if (r) {
                setCourses(r);
                setF(EMPTY);
              }
            }}
          >
            Add course
          </Btn>
        </Card>
      </section>
    </div>
  );
}
