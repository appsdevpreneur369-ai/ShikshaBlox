"use client";

import { useState } from "react";
import { dayLong, Section, useFeature } from "./shared";

type Child = {
  studentId: string;
  name: string;
  programme: string;
  session?: string | null;
  courses: string[];
  grades: {
    course: string;
    level?: string | null;
    term: string;
    grade?: string | null;
    comment?: string | null;
  }[];
  predicted: { course: string; grade: string }[];
  projects: { kind: string; title: string; dueOn?: string | null; status: string }[];
  activities: { id: string; title: string; status: string; reflection?: string | null }[];
};
type Act = (action: string, body: Record<string, unknown>) => Promise<boolean>;

const PROGRAMME: Record<string, string> = {
  PYP: "IB Primary Years",
  MYP: "IB Middle Years",
  DP: "IB Diploma",
  CP: "IB Career-related",
  CAMBRIDGE: "Cambridge",
  AP: "Advanced Placement",
  US: "High school",
};
const STATUS: Record<string, string> = {
  PLANNED: "Planned",
  IN_PROGRESS: "In progress",
  SUBMITTED: "Submitted",
  ASSESSED: "Assessed",
  PROPOSED: "Proposed",
  APPROVED: "Approved",
  COMPLETED: "Signed off",
};

export function ProgrammeFeature() {
  const { data, error, busy, act } = useFeature<Child[]>("programme");
  if (!data) return null;
  return (
    <Section id="programme" title="Programme" error={error}>
      {data.map((c) => (
        <details key={c.studentId} className="sb-card p-5 text-sm">
          <summary className="cursor-pointer text-base font-bold">
            {c.name}
            <span className="sb-muted block text-sm font-normal">
              {PROGRAMME[c.programme] ?? c.programme}
              {c.session ? ` · ${c.session}` : ""}
            </span>
          </summary>
          <div className="mt-3 grid gap-4">
            {c.courses.length > 0 && <p>Courses: {c.courses.join(", ")}</p>}
            {c.grades.length > 0 && (
              <div>
                <h4 className="font-semibold">Results</h4>
                <ul className="grid gap-1">
                  {c.grades.map((g, i) => (
                    <li key={i}>
                      {g.term} · {g.course}: <strong>{g.grade ?? "report"}</strong>
                      {g.comment && <span className="sb-muted block">{g.comment}</span>}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {c.predicted.length > 0 && (
              <p>Predicted grades: {c.predicted.map((p) => `${p.course} ${p.grade}`).join(", ")}</p>
            )}
            {c.projects.length > 0 && (
              <div>
                <h4 className="font-semibold">Projects</h4>
                <ul className="grid gap-1">
                  {c.projects.map((p) => (
                    <li key={p.kind + p.title}>
                      {p.title} · {STATUS[p.status]}
                      {p.dueOn ? ` · due ${dayLong(p.dueOn)}` : ""}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {c.activities.map((a) => (
              <Reflection key={a.id} studentId={c.studentId} a={a} busy={busy} act={act} />
            ))}
          </div>
        </details>
      ))}
    </Section>
  );
}

function Reflection({
  studentId,
  a,
  busy,
  act,
}: {
  studentId: string;
  a: Child["activities"][number];
  busy: boolean;
  act: Act;
}) {
  const [text, setText] = useState(a.reflection ?? "");
  const [saved, setSaved] = useState(false);
  return (
    <div className="grid gap-2">
      <p className="font-semibold">
        {a.title} · {STATUS[a.status]}
      </p>
      {a.status === "COMPLETED" ? (
        <p className="whitespace-pre-wrap">{a.reflection}</p>
      ) : (
        <>
          <label className="grid gap-1">
            Your reflection on {a.title}
            <textarea
              className="sb-input"
              rows={4}
              maxLength={1500}
              value={text}
              onChange={(e) => {
                setText(e.target.value);
                setSaved(false);
              }}
            />
          </label>
          <button
            type="button"
            className="sb-btn sb-btn-primary justify-self-start"
            disabled={busy || !text.trim()}
            onClick={async () =>
              setSaved(await act("reflect", { studentId, activityId: a.id, reflection: text }))
            }
          >
            Save reflection
          </button>
          {saved && (
            <p role="status" className="font-semibold text-emerald-700">
              Saved.
            </p>
          )}
        </>
      )}
    </div>
  );
}
