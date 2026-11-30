"use client";

import { useState } from "react";
import { Badge, Btn, Card, Field, inputCls } from "@/components/kit";
import { STAGE_LABEL, day, type Appraisal, type Assessment } from "./types";

/**
 * One appraisal. "office" only reads; "staff" writes the self-assessment, goal progress and
 * sign-off; "reviewer" writes goal notes and the review. The server decides what each may see.
 */
export type Mode = "office" | "staff" | "reviewer";

export type Actions = {
  saveSelf?: (body: unknown) => Promise<boolean>;
  saveReview?: (body: unknown) => Promise<boolean>;
  addGoal?: (body: unknown) => Promise<boolean>;
  updateGoal?: (goalId: string, body: unknown) => Promise<boolean>;
  acknowledge?: (comment: string) => Promise<boolean>;
};

export function AppraisalSheet({
  a,
  mode,
  actions = {},
  busy,
}: {
  a: Appraisal;
  mode: Mode;
  actions?: Actions;
  busy?: string | null;
}) {
  const open = a.cycleStatus === "OPEN";
  const selfSent = !!a.self?.submittedAt;
  const reviewSent = !!a.review?.submittedAt;
  const [goal, setGoal] = useState({ title: "", measure: "" });
  const [comment, setComment] = useState("");
  const addGoals = open && !reviewSent && mode !== "office";

  return (
    <div className="space-y-4">
      <Card className="space-y-1">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <h2 className="text-xl font-bold">{a.staffName}</h2>
          <Badge tone={a.stage === "SIGNED_OFF" ? "green" : "amber"}>{STAGE_LABEL[a.stage]}</Badge>
        </div>
        <p className="text-ink-muted text-sm">
          {a.cycle} · reviewer {a.reviewer ?? "not chosen"}
          {a.selfDue ? ` · self-assessment by ${day(a.selfDue)}` : ""}
          {a.reviewDue ? ` · review by ${day(a.reviewDue)}` : ""}
        </p>
        {a.overall != null && <p className="text-lg font-bold">Overall {a.overall} of 5</p>}
      </Card>

      <Card className="space-y-3">
        <h3 className="font-semibold">Goals</h3>
        {a.goals.length === 0 && <p className="text-ink-muted text-sm">No goals yet.</p>}
        <ul className="space-y-3">
          {a.goals.map((g) => (
            <GoalRow
              key={g.id}
              g={g}
              mode={mode}
              open={open}
              reviewSent={reviewSent}
              signedOff={a.stage === "SIGNED_OFF"}
              onSave={actions.updateGoal}
            />
          ))}
        </ul>
        {addGoals && (
          <div className="flex flex-wrap items-end gap-2">
            <Field label="New goal">
              <input
                className={inputCls}
                maxLength={200}
                value={goal.title}
                onChange={(e) => setGoal({ ...goal, title: e.target.value })}
              />
            </Field>
            <Field label="How it will be measured">
              <input
                className={inputCls}
                maxLength={300}
                value={goal.measure}
                onChange={(e) => setGoal({ ...goal, measure: e.target.value })}
              />
            </Field>
            <Btn
              size="sm"
              disabled={!goal.title.trim()}
              busy={busy === "goal"}
              onClick={async () => {
                if (await actions.addGoal?.(goal)) setGoal({ title: "", measure: "" });
              }}
            >
              Add goal
            </Btn>
          </div>
        )}
      </Card>

      <Section
        title="Self-assessment"
        value={a.self}
        criteria={a.criteria.map((c) => c.name)}
        editable={mode === "staff" && open && !selfSent && !reviewSent}
        waiting="Not sent yet."
        busy={busy === "self"}
        sendLabel="Send self-assessment"
        onSave={(body, submit) => actions.saveSelf?.({ ...body, submit })}
      />

      <Section
        title="Review"
        value={a.review}
        criteria={a.criteria.map((c) => c.name)}
        plan={a.developmentPlan}
        withPlan
        editable={mode === "reviewer" && open && !reviewSent}
        waiting="The review has not been sent."
        busy={busy === "review"}
        sendLabel="Send review"
        sendBlocked={selfSent ? undefined : "You can send it once the self-assessment is in."}
        onSave={(body, submit) => actions.saveReview?.({ ...body, submit })}
      />

      {a.peerReviews && a.peers.length > 0 && (
        <Card className="space-y-2">
          <h3 className="font-semibold">Peer comments</h3>
          <ul className="space-y-2 text-sm">
            {a.peers.map((p, i) => (
              <li key={i}>
                {p.name && <p className="font-medium">{p.name}</p>}
                {p.strengths && <p>Goes well: {p.strengths}</p>}
                {p.suggestions && <p>Could try: {p.suggestions}</p>}
              </li>
            ))}
          </ul>
        </Card>
      )}

      {a.observations.length > 0 && (
        <Card className="space-y-2">
          <h3 className="font-semibold">Classroom observations in this period</h3>
          <ul className="space-y-2 text-sm">
            {a.observations.map((o, i) => (
              <li key={i}>
                <p className="font-medium">
                  {day(o.date)}
                  {o.observer ? ` · ${o.observer}` : ""}
                </p>
                <p className="text-ink-muted text-xs">
                  Out of 4:{" "}
                  {Object.entries(o.scores)
                    .map(([k, v]) => `${k} ${v}`)
                    .join(" · ")}
                </p>
                {o.strengths && <p>{o.strengths}</p>}
              </li>
            ))}
          </ul>
        </Card>
      )}

      {a.acknowledgedAt ? (
        <Card className="space-y-1 text-sm">
          <h3 className="font-semibold">Sign-off</h3>
          <p>Read and signed off on {day(a.acknowledgedAt)}.</p>
          {a.staffComment && <p>{a.staffComment}</p>}
        </Card>
      ) : (
        mode === "staff" &&
        reviewSent && (
          <Card className="space-y-3">
            <h3 className="font-semibold">Sign off</h3>
            <p className="text-ink-muted text-sm">
              Signing off records that you have read the review. It does not mean that you agree:
              say so below if you see it differently.
            </p>
            <Field label="My comment (optional)">
              <textarea
                className={inputCls}
                rows={3}
                maxLength={2000}
                value={comment}
                onChange={(e) => setComment(e.target.value)}
              />
            </Field>
            <Btn
              variant="primary"
              busy={busy === "ack"}
              onClick={() => void actions.acknowledge?.(comment)}
            >
              I have read this appraisal
            </Btn>
          </Card>
        )
      )}
    </div>
  );
}

function GoalRow({
  g,
  mode,
  open,
  reviewSent,
  signedOff,
  onSave,
}: {
  g: Appraisal["goals"][number];
  mode: Mode;
  open: boolean;
  reviewSent: boolean;
  signedOff: boolean;
  onSave?: (goalId: string, body: unknown) => Promise<boolean>;
}) {
  const mine = mode === "staff" && open && !signedOff;
  const reviewing = mode === "reviewer" && open && !reviewSent;
  const [progress, setProgress] = useState(String(g.progress));
  const [note, setNote] = useState((mode === "reviewer" ? g.reviewerNote : g.staffNote) ?? "");
  return (
    <li className="space-y-1 text-sm">
      <p className="font-medium">{g.title}</p>
      <p className="text-ink-muted text-xs">
        {g.measure ? `${g.measure} · ` : ""}
        {g.progress}% done
      </p>
      {g.staffNote && mode !== "staff" && <p>Own note: {g.staffNote}</p>}
      {g.reviewerNote && mode !== "reviewer" && <p>Reviewer: {g.reviewerNote}</p>}
      {(mine || reviewing) && (
        <div className="flex flex-wrap items-end gap-2">
          {mine && (
            <label className="space-y-1">
              <span className="text-ink-muted block text-xs">Progress %</span>
              <input
                aria-label={`Progress of ${g.title}`}
                className={`${inputCls} w-24!`}
                type="number"
                min={0}
                max={100}
                value={progress}
                onChange={(e) => setProgress(e.target.value)}
              />
            </label>
          )}
          <input
            aria-label={`Note on ${g.title}`}
            placeholder={mine ? "My note" : "Reviewer note"}
            maxLength={1000}
            className={`${inputCls} max-w-sm`}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
          <Btn
            size="sm"
            aria-label={`Save goal ${g.title}`}
            onClick={() =>
              void onSave?.(g.id, { progress: mine ? Number(progress) : null, note: note || null })
            }
          >
            Save
          </Btn>
        </div>
      )}
    </li>
  );
}

function Section({
  title,
  value,
  criteria,
  plan,
  withPlan,
  editable,
  waiting,
  busy,
  sendLabel,
  sendBlocked,
  onSave,
}: {
  title: string;
  value?: Assessment | null;
  criteria: string[];
  plan?: string | null;
  withPlan?: boolean;
  editable: boolean;
  waiting: string;
  busy: boolean;
  sendLabel: string;
  sendBlocked?: string;
  onSave: (body: Record<string, unknown>, submit: boolean) => void;
}) {
  const [scores, setScores] = useState<Record<string, number>>(value?.scores ?? {});
  const [summary, setSummary] = useState(value?.summary ?? "");
  const [development, setDevelopment] = useState(plan ?? "");
  const complete = criteria.every((c) => scores[c]) && !!summary.trim();
  const body = () => ({
    scores,
    summary: summary || null,
    ...(withPlan ? { developmentPlan: development || null } : {}),
  });

  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">{title}</h3>
      {editable ? (
        <>
          <div className="grid gap-3 sm:grid-cols-2">
            {criteria.map((c) => (
              <Field key={c} label={`${title}: ${c}`}>
                <select
                  className={inputCls}
                  value={scores[c] ?? ""}
                  onChange={(e) => {
                    const next = { ...scores };
                    if (e.target.value) next[c] = Number(e.target.value);
                    else delete next[c];
                    setScores(next);
                  }}
                >
                  <option value="">Choose 1 to 5</option>
                  {[1, 2, 3, 4, 5].map((n) => (
                    <option key={n} value={n}>
                      {n}
                      {n === 1 ? " (needs much support)" : n === 5 ? " (outstanding)" : ""}
                    </option>
                  ))}
                </select>
              </Field>
            ))}
          </div>
          <Field label={`${title} summary`}>
            <textarea
              className={inputCls}
              rows={4}
              maxLength={4000}
              value={summary}
              onChange={(e) => setSummary(e.target.value)}
            />
          </Field>
          {withPlan && (
            <Field label="Development plan">
              <textarea
                className={inputCls}
                rows={3}
                maxLength={4000}
                value={development}
                onChange={(e) => setDevelopment(e.target.value)}
              />
            </Field>
          )}
          <div className="flex flex-wrap items-center gap-2">
            <Btn size="sm" onClick={() => onSave(body(), false)}>
              Save draft
            </Btn>
            <Btn
              size="sm"
              variant="primary"
              busy={busy}
              disabled={!complete || !!sendBlocked}
              onClick={() => onSave(body(), true)}
            >
              {sendLabel}
            </Btn>
            <p className="text-ink-muted text-xs">
              {sendBlocked ?? "Once sent it cannot be changed."}
            </p>
          </div>
        </>
      ) : value?.submittedAt ? (
        <div className="space-y-1 text-sm">
          <ul>
            {criteria.map((c) => (
              <li key={c} className="flex justify-between gap-3">
                <span>{c}</span>
                <span className="tabular-nums">{value.scores[c] ?? "-"}</span>
              </li>
            ))}
          </ul>
          <p className="whitespace-pre-line">{value.summary}</p>
          {withPlan && plan && <p className="whitespace-pre-line">Development plan: {plan}</p>}
          <p className="text-ink-muted text-xs">Sent on {day(value.submittedAt)}</p>
        </div>
      ) : (
        <p className="text-ink-muted text-sm">{waiting}</p>
      )}
    </Card>
  );
}
