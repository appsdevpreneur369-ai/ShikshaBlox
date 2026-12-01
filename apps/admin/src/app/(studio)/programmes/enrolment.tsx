"use client";

import { useState } from "react";
import { Badge, Btn, Card } from "@/components/kit";
import { dayText, RecordForm, type FieldDef } from "@/components/forms";
import { GRADES, type Row, type Send } from "./types";

const LETTERS = ["a", "b", "c", "d"] as const;

const levels = (x: Partial<Record<(typeof LETTERS)[number], number | null>>) =>
  LETTERS.map((k) => `${k.toUpperCase()} ${x[k] ?? "–"}`).join(" · ");

/** One learner's work on one course: judgements, term results and predicted grades. */
export function Enrolment({
  row,
  title,
  coordinator,
  send,
}: {
  row: Row;
  title: string;
  coordinator: boolean;
  send: Send;
}) {
  const [open, setOpen] = useState<"judge" | "result" | "predict" | null>(null);
  const criteria = row.grading === "CRITERIA";
  const narrative = row.grading === "NARRATIVE";
  const base = `programmes/enrolments/${row.enrolmentId}`;
  const levelFields: FieldDef[] = criteria
    ? LETTERS.map((k, i) => ({
        name: k,
        label: `${k.toUpperCase()}: ${row.criteria[i]} (0–8)`,
        type: "number",
      }))
    : [];
  const options = (GRADES[row.grading] ?? []).map((g) => [g, g] as [string, string]);
  const done = async (ok: Promise<boolean>) => {
    if (await ok) setOpen(null);
  };
  const suggested = Object.fromEntries(LETTERS.map((k, i) => [k, row.suggested[i]]));
  return (
    <Card className="space-y-3 p-4 text-sm">
      <h3 className="font-semibold">{title}</h3>
      {row.judgements.length > 0 && (
        <details>
          <summary className="text-primary cursor-pointer font-semibold">
            {row.judgements.length} assessed pieces of work
          </summary>
          <ul className="mt-2 space-y-1">
            {row.judgements.map((j) => (
              <li key={j.id} className="flex flex-wrap items-center gap-2">
                <span className="flex-1">
                  {dayText(j.assessedOn)} · {j.title} · {levels(j)}
                  {j.comment ? ` · ${j.comment}` : ""}
                </span>
                {(j.mine || coordinator) && (
                  <Btn
                    size="sm"
                    variant="ghost"
                    aria-label={`Remove ${j.title}`}
                    onClick={() =>
                      void send(`programmes/judgements/${j.id}`, "DELETE", undefined, "Removed")
                    }
                  >
                    Remove
                  </Btn>
                )}
              </li>
            ))}
          </ul>
        </details>
      )}
      {row.results.map((r) => (
        <p key={r.id} className="flex flex-wrap items-center gap-2">
          <span className="font-medium">
            {r.term}: {r.grade ?? "report"}
          </span>
          {criteria && <span className="text-ink-muted">{levels(r)}</span>}
          <Badge tone={r.status === "APPROVED" ? "green" : "amber"}>
            {r.status === "APPROVED" ? "Approved" : "Draft"}
          </Badge>
          {coordinator && (
            <Btn
              size="sm"
              aria-label={`${r.status === "APPROVED" ? "Reopen" : "Approve"} ${r.term} for ${title}`}
              onClick={() =>
                void send(
                  `programmes/results/${r.id}/decide`,
                  "POST",
                  { approve: r.status !== "APPROVED" },
                  "Saved",
                )
              }
            >
              {r.status === "APPROVED" ? "Reopen" : "Approve"}
            </Btn>
          )}
          {r.comment && <span className="w-full whitespace-pre-wrap">{r.comment}</span>}
        </p>
      ))}
      {row.predictions.map((p) => (
        <p key={p.id} className="flex flex-wrap items-center gap-2">
          <span className="font-medium">Predicted {p.grade}</span>
          <Badge
            tone={p.status === "APPROVED" ? "green" : p.status === "PROPOSED" ? "amber" : "gray"}
          >
            {p.status === "APPROVED"
              ? "Approved"
              : p.status === "PROPOSED"
                ? "Waiting for approval"
                : "Returned"}
          </Badge>
          <span className="text-ink-muted w-full text-xs">
            {p.proposedBy ?? "Staff"}: {p.rationale}
            {p.decisionNote ? ` · Reply: ${p.decisionNote}` : ""}
          </span>
        </p>
      ))}
      <div className="flex flex-wrap gap-2">
        {criteria && (
          <Btn size="sm" aria-label={`Assess work: ${title}`} onClick={() => setOpen("judge")}>
            Assess work
          </Btn>
        )}
        <Btn size="sm" aria-label={`Term result: ${title}`} onClick={() => setOpen("result")}>
          Term result
        </Btn>
        {!narrative && (
          <Btn
            size="sm"
            aria-label={`Predict a grade: ${title}`}
            onClick={() => setOpen("predict")}
          >
            Predict a grade
          </Btn>
        )}
      </div>
      {open === "judge" && (
        <RecordForm
          submit="Save assessment"
          fields={[
            { name: "title", label: "Piece of work", required: true, maxLength: 160 },
            { name: "assessedOn", label: "Date (today if empty)", type: "date" },
            ...levelFields,
            { name: "comment", label: "Comment", maxLength: 1000, wide: true },
          ]}
          onSubmit={(v) => done(send(`${base}/judgements`, "POST", v, "Assessment saved"))}
          onCancel={() => setOpen(null)}
        />
      )}
      {open === "result" && (
        <>
          {criteria && row.judgements.length > 0 && (
            <p className="text-ink-muted text-xs">
              The recent work suggests {levels(suggested)}. Use your best-fit judgement.
            </p>
          )}
          <RecordForm
            submit="Save result"
            initial={suggested}
            fields={[
              { name: "term", label: "Term", required: true, maxLength: 60 },
              ...(criteria || narrative
                ? []
                : [
                    {
                      name: "grade",
                      label: "Grade",
                      type: "select" as const,
                      required: true,
                      options,
                    },
                  ]),
              ...levelFields.map((f) => ({ ...f, required: true })),
              {
                name: "comment",
                label: "Report comment",
                type: "textarea",
                required: narrative,
                maxLength: 2000,
              },
            ]}
            onSubmit={(v) => done(send(`${base}/results`, "PUT", v, "Result saved as a draft"))}
            onCancel={() => setOpen(null)}
          />
        </>
      )}
      {open === "predict" && (
        <RecordForm
          submit="Send for approval"
          fields={[
            { name: "grade", label: "Predicted grade", type: "select", required: true, options },
            {
              name: "rationale",
              label: "What it rests on",
              type: "textarea",
              required: true,
              maxLength: 1000,
            },
          ]}
          onSubmit={(v) => done(send(`${base}/predictions`, "POST", v, "Sent for approval"))}
          onCancel={() => setOpen(null)}
        />
      )}
    </Card>
  );
}
