"use client";

import { useState } from "react";
import { dayLong, Section, useFeature } from "./shared";

type Child = {
  studentId: string;
  name: string;
  consentOn?: string | null;
  surveyOn?: string | null;
  interests: { code: string; name: string; score: number }[];
  places: {
    university: string;
    course: string;
    country: string;
    status: string;
    deadline?: string | null;
    conditions?: string | null;
  }[];
  documents: { kind: string; university?: string | null; status: string; dueOn: string }[];
  tests: { id: string; test: string; takenOn: string; score?: string | null }[];
  meetings: {
    summary: string;
    nextStep?: string | null;
    due?: string | null;
    done: boolean;
    metOn: string;
  }[];
};
type View = { statements: string[]; children: Child[] };
type Act = (action: string, body: Record<string, unknown>) => Promise<boolean>;

const STATUS: Record<string, string> = {
  SHORTLISTED: "Shortlisted",
  APPLYING: "Preparing",
  SUBMITTED: "Submitted",
  WAITLISTED: "Waiting list",
  OFFER: "Offer",
  CONDITIONAL: "Conditional offer",
  REJECTED: "Not offered",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
  WITHDRAWN: "Withdrawn",
};
const KIND: Record<string, string> = {
  TRANSCRIPT: "Transcript",
  PREDICTED_GRADES: "Predicted grades",
  COUNSELLOR_RECOMMENDATION: "Counsellor recommendation",
  TEACHER_RECOMMENDATION: "Teacher recommendation",
  SCHOOL_PROFILE: "School profile",
  OTHER: "Document",
};
const PAPER: Record<string, string> = {
  REQUESTED: "Asked",
  IN_PROGRESS: "Being written",
  SENT: "Sent",
  DECLINED: "To be arranged",
};

export function GuidanceFeature() {
  const { data, error, busy, act } = useFeature<View>("guidance");
  if (!data) return null;
  return (
    <Section id="guidance" title="Universities and careers" error={error}>
      {data.children.map((c) => (
        <details key={c.studentId} className="sb-card p-5 text-sm">
          <summary className="cursor-pointer text-base font-bold">{c.name}</summary>
          <div className="mt-3 grid gap-4">
            <div className="grid gap-2">
              <p>
                {c.consentOn
                  ? `You agreed on ${dayLong(c.consentOn)} that the school may send ${c.name}'s documents to the universities applied to.`
                  : `The school sends ${c.name}'s documents to universities only if you agree.`}
              </p>
              <button
                type="button"
                className="sb-btn sb-btn-primary justify-self-start"
                disabled={busy}
                onClick={() => act("consent", { studentId: c.studentId, given: !c.consentOn })}
              >
                {c.consentOn ? "Withdraw my agreement" : "I agree"}
              </button>
            </div>
            {c.places.length > 0 && (
              <div>
                <h4 className="font-semibold">Universities</h4>
                <ul className="grid gap-1">
                  {c.places.map((p) => (
                    <li key={p.university + p.course}>
                      {p.university}, {p.course} ({p.country}): <strong>{STATUS[p.status]}</strong>
                      {p.deadline && ["SHORTLISTED", "APPLYING"].includes(p.status)
                        ? ` · apply by ${dayLong(p.deadline)}`
                        : ""}
                      {p.conditions ? ` · ${p.conditions}` : ""}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {c.documents.length > 0 && (
              <div>
                <h4 className="font-semibold">Documents</h4>
                <ul>
                  {c.documents.map((d, i) => (
                    <li key={i}>
                      {KIND[d.kind]}
                      {d.university ? ` for ${d.university}` : ""}: {PAPER[d.status] ?? d.status}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {c.tests.length > 0 && (
              <p>
                Tests:{" "}
                {c.tests
                  .map((t) => `${t.test} ${t.score ?? `on ${dayLong(t.takenOn)}`}`)
                  .join(", ")}
              </p>
            )}
            {c.meetings.length > 0 && (
              <div>
                <h4 className="font-semibold">Meetings with the counsellor</h4>
                <ul className="grid gap-2">
                  {c.meetings.map((m, i) => (
                    <li key={i}>
                      {dayLong(m.metOn)}: {m.summary}
                      {m.nextStep && (
                        <span className="sb-muted block">
                          Next: {m.nextStep}
                          {m.due ? ` by ${dayLong(m.due)}` : ""}
                          {m.done ? " (done)" : ""}
                        </span>
                      )}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            <Survey child={c} statements={data.statements} busy={busy} act={act} />
          </div>
        </details>
      ))}
    </Section>
  );
}

function Survey({
  child,
  statements,
  busy,
  act,
}: {
  child: Child;
  statements: string[];
  busy: boolean;
  act: Act;
}) {
  const [answers, setAnswers] = useState<number[]>(() => statements.map(() => 0));
  const [open, setOpen] = useState(false);
  const done = answers.every((a) => a > 0);
  return (
    <div className="grid gap-3">
      <h4 className="font-semibold">Interest survey for {child.name}</h4>
      {child.interests.length > 0 && !open && (
        <p>Strongest interests: {child.interests.map((a) => a.name).join(", ")}.</p>
      )}
      {!open ? (
        <button
          type="button"
          className="sb-btn sb-btn-primary justify-self-start"
          onClick={() => setOpen(true)}
        >
          {child.surveyOn ? "Answer again" : "Start the survey"}
        </button>
      ) : (
        <form
          className="grid gap-4"
          aria-label={`Interest survey for ${child.name}`}
          onSubmit={async (e) => {
            e.preventDefault();
            if (await act("survey", { studentId: child.studentId, answers })) setOpen(false);
          }}
        >
          <p className="sb-muted">
            For the student to answer: 1 means not at all like me, 5 means very like me.
          </p>
          {statements.map((s, i) => (
            <fieldset key={s} className="grid gap-1">
              <legend className="font-medium">{s}</legend>
              <div className="flex gap-4">
                {[1, 2, 3, 4, 5].map((n) => (
                  <label key={n} className="flex items-center gap-1 py-1">
                    <input
                      type="radio"
                      name={`${child.studentId}-${i}`}
                      className="size-5"
                      checked={answers[i] === n}
                      onChange={() => setAnswers((a) => a.map((v, j) => (j === i ? n : v)))}
                    />
                    {n}
                  </label>
                ))}
              </div>
            </fieldset>
          ))}
          <button
            type="submit"
            className="sb-btn sb-btn-primary justify-self-start"
            disabled={busy || !done}
          >
            Send answers
          </button>
        </form>
      )}
    </div>
  );
}
