"use client";

import { useEffect, useState } from "react";
import { Download } from "lucide-react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { KIND_LABEL, VERDICT_LABEL, when, type Card as Scorecard } from "../recruitment/types";

type Mine = {
  id: string;
  applicant: string;
  vacancy: string;
  qualification?: string | null;
  startsAt: string;
  kind: string;
  place?: string | null;
  files: { id: string; label: string }[];
  criteria: string[];
  card?: Scorecard | null;
};

/** Interviews the signed-in person sits on. Hidden when there are none. */
export function MyInterviews() {
  const [rows, setRows] = useState<Mine[]>([]);
  useEffect(() => {
    const t = setTimeout(
      () =>
        void sb<Mine[]>("my-interviews")
          .then(setRows)
          .catch(() => setRows([])),
      0,
    );
    return () => clearTimeout(t);
  }, []);
  if (rows.length === 0) return null;
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">My interviews</h2>
      <ul className="space-y-3">
        {rows.map((m) => (
          <ScoreRow key={m.id} m={m} onSaved={setRows} />
        ))}
      </ul>
    </Card>
  );
}

function ScoreRow({ m, onSaved }: { m: Mine; onSaved: (rows: Mine[]) => void }) {
  const [open, setOpen] = useState(false);
  const [scores, setScores] = useState<Record<string, number>>(m.card?.scores ?? {});
  const [verdict, setVerdict] = useState(m.card?.recommendation ?? "");
  const [comments, setComments] = useState(m.card?.comments ?? "");
  const { busy, run } = useAction();
  const done = !!m.card?.submittedAt;
  return (
    <li className="space-y-2 rounded-xl bg-black/[0.02] p-3 text-sm">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <p className="font-medium">{m.applicant}</p>
          <p className="text-ink-muted text-xs">
            {m.vacancy} · {when(m.startsAt)} · {KIND_LABEL[m.kind]}
            {m.place ? ` · ${m.place}` : ""}
            {m.qualification ? ` · ${m.qualification}` : ""}
          </p>
        </div>
        {done && <Badge tone="green">Scored</Badge>}
      </div>
      <div className="flex flex-wrap gap-2">
        {m.files.map((f) => (
          <Btn
            key={f.id}
            size="sm"
            variant="ghost"
            aria-label={`${f.label} of ${m.applicant}`}
            onClick={async () => {
              const r = await run("file", () =>
                sb<{ url: string }>(`my-interviews/files/${f.id}/download`),
              );
              if (r) window.location.assign(r.url);
            }}
          >
            <Download className="size-4" aria-hidden /> {f.label}
          </Btn>
        ))}
        {!open && (
          <Btn size="sm" aria-label={`Score ${m.applicant}`} onClick={() => setOpen(true)}>
            {done ? "Change my score" : "Score"}
          </Btn>
        )}
      </div>
      {open && (
        <div className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            {m.criteria.map((c) => (
              <Field key={c} label={c}>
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
                  <option value="">Not assessed</option>
                  {[1, 2, 3, 4, 5].map((n) => (
                    <option key={n} value={n}>
                      {n}
                      {n === 1 ? " (weak)" : n === 5 ? " (excellent)" : ""}
                    </option>
                  ))}
                </select>
              </Field>
            ))}
            <Field label="My recommendation">
              <select
                className={inputCls}
                value={verdict}
                onChange={(e) => setVerdict(e.target.value)}
              >
                <option value="">Choose…</option>
                {Object.entries(VERDICT_LABEL).map(([k, v]) => (
                  <option key={k} value={k}>
                    {v}
                  </option>
                ))}
              </select>
            </Field>
          </div>
          <Field label="Comments">
            <textarea
              className={inputCls}
              rows={3}
              maxLength={2000}
              value={comments}
              onChange={(e) => setComments(e.target.value)}
            />
          </Field>
          <div className="flex gap-2">
            <Btn
              size="sm"
              variant="primary"
              busy={busy === "score"}
              disabled={!verdict || Object.keys(scores).length === 0}
              onClick={async () => {
                const r = await run(
                  "score",
                  () =>
                    sb<Mine[]>(`my-interviews/${m.id}/scorecard`, {
                      method: "PUT",
                      body: { scores, recommendation: verdict, comments: comments || null },
                    }),
                  "Scorecard saved",
                );
                if (r) {
                  onSaved(r);
                  setOpen(false);
                }
              }}
            >
              Save scorecard
            </Btn>
            <Btn size="sm" variant="ghost" onClick={() => setOpen(false)}>
              Close
            </Btn>
          </div>
        </div>
      )}
    </li>
  );
}
