"use client";

import { dayLong, Section, useFeature } from "./shared";

type View = {
  studentId: string;
  name: string;
  record: {
    entries: {
      id: string;
      category: string;
      kind: "POSITIVE" | "CONCERN";
      note?: string | null;
      happenedOn: string;
    }[];
    actions: {
      id: string;
      kind: string;
      scheduledAt: string;
      venue?: string | null;
      reason: string;
      acknowledgedAt?: string | null;
    }[];
  };
}[];

const ACTION: Record<string, string> = {
  RESTORATIVE: "Restorative talk",
  MENTORING: "Mentoring",
  PARENT_MEETING: "Parent meeting",
  DETENTION: "Detention",
};

export function BehaviourFeature() {
  const { data, error, busy, act } = useFeature<View>("behaviour");
  if (!data) return null;
  return (
    <Section id="behaviour" title="Praise and behaviour" error={error}>
      {data.map((c) => (
        <div key={c.studentId} className="sb-card grid gap-2 p-5 text-sm">
          <p className="text-base font-bold">{c.name}</p>
          {c.record.actions.map((a) => (
            <div key={a.id} className="grid gap-1">
              <p>
                <span className="font-semibold">{ACTION[a.kind]}</span> ·{" "}
                {new Date(a.scheduledAt).toLocaleString("en-IN", {
                  day: "numeric",
                  month: "short",
                  hour: "numeric",
                  minute: "2-digit",
                })}
                {a.venue ? ` · ${a.venue}` : ""}
              </p>
              <p className="sb-muted">{a.reason}</p>
              {a.acknowledgedAt ? (
                <p className="font-medium text-emerald-700">You have confirmed you saw this.</p>
              ) : (
                <button
                  type="button"
                  disabled={busy}
                  className="text-primary justify-self-start font-semibold underline"
                  onClick={() => void act("seen", { studentId: c.studentId, actionId: a.id })}
                >
                  I have seen this
                </button>
              )}
            </div>
          ))}
          {c.record.entries.map((e) => (
            <p key={e.id}>
              {e.kind === "POSITIVE" ? "⭐" : "•"} <span className="font-medium">{e.category}</span>{" "}
              · {dayLong(e.happenedOn)}
              {e.note && <span className="sb-muted block">{e.note}</span>}
            </p>
          ))}
        </div>
      ))}
    </Section>
  );
}
