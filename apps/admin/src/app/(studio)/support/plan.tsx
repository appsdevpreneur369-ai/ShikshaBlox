"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, inputCls, Loading, useAction } from "@/components/kit";
import { dayText, options, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { KIND, PROGRESS, SESSION, STATUS, type Plan, type PlanDetail } from "./types";

export function PlanForm({
  student,
  plan,
  onSaved,
  onCancel,
}: {
  student: { studentId: string; name: string };
  plan?: Plan;
  onSaved: (d: PlanDetail) => void;
  onCancel: () => void;
}) {
  const { run } = useAction();
  return (
    <RecordForm
      title={`Plan for ${student.name}`}
      submit="Save plan"
      initial={plan ?? { kind: "LEARNING" }}
      fields={[
        { name: "title", label: "Title", required: true, maxLength: 120 },
        { name: "kind", label: "Kind", type: "select", required: true, options: options(KIND) },
        { name: "startsOn", label: "Starts (empty for today)", type: "date" },
        { name: "reviewOn", label: "Review on", type: "date" },
        { name: "needs", label: "Needs (support team only)", type: "textarea" },
        {
          name: "classroom",
          label: "What teachers should do in class (all teachers see this)",
          type: "textarea",
          maxLength: 1000,
        },
        { name: "familySummary", label: "Summary for the family", type: "textarea" },
        {
          name: "sharedWithFamily",
          label: "Share with the family on the portal",
          type: "checkbox",
        },
      ]}
      onSubmit={async (v) => {
        const r = await run(
          "plan",
          () =>
            sb<PlanDetail>(plan ? `support/plans/${plan.id}` : "support/plans", {
              method: plan ? "PUT" : "POST",
              body: { ...v, studentId: student.studentId },
            }),
          "Plan saved",
        );
        if (r) onSaved(r);
      }}
      onCancel={onCancel}
    />
  );
}

export function PlanView({ id, onBack }: { id: string; onBack: () => void }) {
  const { data: d, error, setData } = useLoad<PlanDetail>(`support/plans/${id}`);
  const [editing, setEditing] = useState(false);
  const [kind, setKind] = useState("SESSION");
  const { run } = useAction();
  if (!d) return error ? <Problem text={error} /> : <Loading />;
  const p = d.plan;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<PlanDetail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const base = `support/plans/${id}`;
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← Back
      </Btn>
      {editing ? (
        <PlanForm
          student={{ studentId: p.studentId, name: p.studentName }}
          plan={p}
          onSaved={(x) => {
            setData(x);
            setEditing(false);
          }}
          onCancel={() => setEditing(false)}
        />
      ) : (
        <Card className="space-y-2 p-4 text-sm">
          <h2 className="text-xl font-semibold">
            {p.studentName} · {p.title}
          </h2>
          <p className="flex flex-wrap items-center gap-2">
            <Badge tone={p.status === "ACTIVE" ? "green" : "gray"}>{STATUS[p.status]}</Badge>
            {p.reviewOn && <span>Review {dayText(p.reviewOn)}</span>}
            {p.sharedWithFamily && (
              <Badge tone={p.agreedAt ? "green" : "amber"}>
                {p.agreedAt ? `Family agreed ${dayText(p.agreedAt)}` : "Shared, not yet agreed"}
              </Badge>
            )}
          </p>
          {p.needs && <p className="whitespace-pre-wrap">{p.needs}</p>}
          {p.classroom && <p>In class: {p.classroom}</p>}
          {p.familySummary && <p className="text-ink-muted">For the family: {p.familySummary}</p>}
          <div className="flex flex-wrap gap-2">
            <Btn size="sm" onClick={() => setEditing(true)}>
              Change
            </Btn>
            {p.status !== "ACTIVE" && (
              <Btn
                size="sm"
                variant="primary"
                onClick={() =>
                  void send(`${base}/status`, "POST", { status: "ACTIVE" }, "Plan started")
                }
              >
                Start the plan
              </Btn>
            )}
            {p.status === "ACTIVE" && (
              <Btn
                size="sm"
                onClick={() =>
                  void send(`${base}/status`, "POST", { status: "CLOSED" }, "Plan closed")
                }
              >
                Close the plan
              </Btn>
            )}
          </div>
        </Card>
      )}

      <section aria-labelledby="goals" className="space-y-2">
        <h3 id="goals" className="font-semibold">
          Goals
        </h3>
        {d.goals.map((g) => (
          <Card key={g.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{g.goal}</span>
              {g.measure && <span className="text-ink-muted block text-xs">{g.measure}</span>}
            </span>
            <select
              className={`${inputCls} w-auto!`}
              aria-label={`Progress of ${g.goal}`}
              value={g.progress}
              onChange={(e) =>
                void send(
                  `${base}/goals/${g.id}`,
                  "PUT",
                  { progress: e.target.value },
                  "Progress saved",
                )
              }
            >
              {options(PROGRESS).map(([v, label]) => (
                <option key={v} value={v}>
                  {label}
                </option>
              ))}
            </select>
          </Card>
        ))}
        <RecordForm
          submit="Add goal"
          fields={[
            { name: "goal", label: "Goal", required: true, maxLength: 300 },
            { name: "measure", label: "How will we know?", maxLength: 300 },
          ]}
          onSubmit={(v) => send(`${base}/goals`, "POST", v, "Goal added")}
        />
      </section>

      <section aria-labelledby="sess" className="space-y-2">
        <h3 id="sess" className="font-semibold">
          Sessions and reviews
        </h3>
        <label className="block text-sm font-medium">
          Record a
          <select
            className={`${inputCls} ml-2 w-auto!`}
            value={kind}
            onChange={(e) => setKind(e.target.value)}
          >
            {options(SESSION).map(([v, label]) => (
              <option key={v} value={v}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <RecordForm
          key={kind}
          submit="Save record"
          fields={[
            { name: "heldOn", label: "Date (empty for today)", type: "date" },
            { name: "minutes", label: "Minutes", type: "number" },
            ...(kind === "REVIEW"
              ? [{ name: "nextReview", label: "Next review", type: "date" as const }]
              : []),
            { name: "note", label: "Note", type: "textarea", required: true },
            { name: "confidential", label: "Only I may read this note", type: "checkbox" },
          ]}
          onSubmit={(v) => send(`${base}/sessions`, "POST", { ...v, kind }, "Saved")}
        />
        {d.sessions.length === 0 && <Empty>Nothing recorded yet.</Empty>}
        {d.sessions.map((s) => (
          <Card key={s.id} className="p-3 text-sm">
            <p className="text-ink-muted text-xs">
              {SESSION[s.kind]} · {dayText(s.heldOn)}
              {s.minutes ? ` · ${s.minutes} min` : ""} · {s.author}
              {s.confidential ? " · confidential" : ""}
            </p>
            <p className="whitespace-pre-wrap">
              {s.note ?? "Confidential note, readable only by its writer."}
            </p>
          </Card>
        ))}
      </section>
    </div>
  );
}
