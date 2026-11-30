"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { KIND_LABEL, VERDICT_LABEL, when, type Application, type Interview } from "./types";

export function Scorecards({ interview }: { interview: Interview }) {
  const averages = Object.entries(interview.averages);
  return (
    <div className="space-y-2">
      <ul className="space-y-1 text-sm">
        {interview.panel.map((c) => (
          <li key={c.userId}>
            <span className="font-medium">{c.name}</span>:{" "}
            {c.submittedAt ? (
              <>
                {VERDICT_LABEL[c.recommendation ?? ""] ?? ""}
                {c.comments ? ` · ${c.comments}` : ""}
              </>
            ) : (
              <span className="text-ink-muted">not scored yet</span>
            )}
          </li>
        ))}
      </ul>
      {averages.length > 0 && (
        <p className="text-ink-muted text-xs">
          Average of 5: {averages.map(([k, v]) => `${k} ${v}`).join(" · ")}
        </p>
      )}
    </div>
  );
}

export function InterviewPanel({
  application,
  onChanged,
}: {
  application: Application;
  onChanged: () => Promise<void>;
}) {
  const [list, setList] = useState<Interview[]>([]);
  const [people, setPeople] = useState<{ userId: string; name: string }[]>([]);
  const [adding, setAdding] = useState(false);
  const [f, setF] = useState({ at: "", kind: "IN_PERSON", place: "", panel: [] as string[] });
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setList(
      (await run("interviews", () =>
        sb<Interview[]>(`recruitment/interviews?applicationId=${application.id}`),
      )) ?? [],
    );
  }, [application.id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  const open = ["NEW", "SHORTLISTED", "INTERVIEW", "SELECTED"].includes(application.stage);

  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Interviews</h3>
      {list.length === 0 && <p className="text-ink-muted text-sm">None scheduled.</p>}
      <ul className="space-y-3">
        {list.map((i) => (
          <li key={i.id} className="space-y-2 rounded-xl bg-black/[0.02] p-3">
            <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
              <span>
                <span className="font-medium">{when(i.startsAt)}</span> · {KIND_LABEL[i.kind]}
                {i.place ? ` · ${i.place}` : ""}
              </span>
              {i.cancelled ? (
                <Badge>Cancelled</Badge>
              ) : (
                open && (
                  <Btn
                    size="sm"
                    variant="ghost"
                    aria-label={`Cancel interview on ${when(i.startsAt)}`}
                    onClick={async () => {
                      const r = await run(
                        "cancel",
                        () =>
                          sb<Interview[]>(`recruitment/interviews/${i.id}/cancel`, {
                            method: "POST",
                          }),
                        "Cancelled",
                      );
                      if (r) {
                        setList(r);
                        await onChanged();
                      }
                    }}
                  >
                    Cancel interview
                  </Btn>
                )
              )}
            </div>
            {!i.cancelled && <Scorecards interview={i} />}
          </li>
        ))}
      </ul>
      {open && !adding && (
        <Btn
          size="sm"
          onClick={async () => {
            setAdding(true);
            setPeople(
              (await run("people", () =>
                sb<{ userId: string; name: string }[]>("recruitment/interviewers"),
              )) ?? [],
            );
          }}
        >
          Schedule interview
        </Btn>
      )}
      {open && adding && (
        <div className="space-y-3 rounded-xl p-3 ring-1 ring-black/10">
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="Date and time">
              <input
                className={inputCls}
                type="datetime-local"
                value={f.at}
                onChange={(e) => setF({ ...f, at: e.target.value })}
              />
            </Field>
            <Field label="How">
              <select
                className={inputCls}
                value={f.kind}
                onChange={(e) => setF({ ...f, kind: e.target.value })}
              >
                {Object.entries(KIND_LABEL).map(([k, v]) => (
                  <option key={k} value={k}>
                    {v}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="Place or meeting link">
              <input
                className={inputCls}
                maxLength={200}
                value={f.place}
                onChange={(e) => setF({ ...f, place: e.target.value })}
              />
            </Field>
          </div>
          <fieldset className="flex flex-wrap gap-3 text-sm">
            <legend className="mb-1.5 text-sm font-medium">Interviewers</legend>
            {people.map((p) => (
              <label key={p.userId} className="flex items-center gap-1.5">
                <input
                  type="checkbox"
                  checked={f.panel.includes(p.userId)}
                  onChange={(e) =>
                    setF({
                      ...f,
                      panel: e.target.checked
                        ? [...f.panel, p.userId]
                        : f.panel.filter((x) => x !== p.userId),
                    })
                  }
                />
                {p.name}
              </label>
            ))}
          </fieldset>
          <div className="flex gap-2">
            <Btn
              size="sm"
              variant="primary"
              busy={busy === "schedule"}
              disabled={!f.at || f.panel.length === 0}
              onClick={async () => {
                const r = await run(
                  "schedule",
                  () =>
                    sb<Interview[]>(`recruitment/applications/${application.id}/interviews`, {
                      body: {
                        // The box gives local wall time; the school works in Indian time.
                        startsAt: new Date(`${f.at}:00+05:30`).toISOString(),
                        kind: f.kind,
                        place: f.place || null,
                        panel: f.panel,
                      },
                    }),
                  "Interview scheduled",
                );
                if (r) {
                  setList(r);
                  setAdding(false);
                  await onChanged();
                }
              }}
            >
              Save interview
            </Btn>
            <Btn size="sm" variant="ghost" onClick={() => setAdding(false)}>
              Cancel
            </Btn>
          </div>
        </div>
      )}
    </Card>
  );
}
