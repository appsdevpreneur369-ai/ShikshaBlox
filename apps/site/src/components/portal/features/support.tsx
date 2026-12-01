"use client";

import { dayLong, Section, useFeature } from "./shared";

type View = {
  studentId: string;
  name: string;
  plans: {
    id: string;
    title: string;
    summary: string;
    classroom?: string | null;
    reviewOn?: string | null;
    agreedAt?: string | null;
    goals: { id: string; goal: string; progress: string }[];
  }[];
}[];

const PROGRESS: Record<string, string> = {
  NOT_STARTED: "not started",
  WORKING: "working on it",
  MET: "met",
  DROPPED: "stopped",
};

export function SupportFeature() {
  const { data, error, busy, act } = useFeature<View>("support");
  if (!data) return null;
  return (
    <Section id="support" title="Learning support" error={error}>
      {data.map((c) =>
        c.plans.map((p) => (
          <div key={p.id} className="sb-card grid gap-2 p-5 text-sm">
            <p className="text-base font-bold">
              {c.name} · {p.title}
            </p>
            <p>{p.summary}</p>
            {p.classroom && <p className="sb-muted">In class: {p.classroom}</p>}
            {p.goals.map((g) => (
              <p key={g.id}>
                • {g.goal} <span className="sb-muted">({PROGRESS[g.progress]})</span>
              </p>
            ))}
            {p.reviewOn && <p className="sb-muted">Next review {dayLong(p.reviewOn)}</p>}
            {p.agreedAt ? (
              <p className="font-medium text-emerald-700">
                You agreed to this plan on {dayLong(p.agreedAt)}.
              </p>
            ) : (
              <button
                type="button"
                disabled={busy}
                className="sb-btn sb-btn-primary justify-self-start"
                onClick={() => void act("agree", { studentId: c.studentId, planId: p.id })}
              >
                I agree to this plan
              </button>
            )}
          </div>
        )),
      )}
    </Section>
  );
}
