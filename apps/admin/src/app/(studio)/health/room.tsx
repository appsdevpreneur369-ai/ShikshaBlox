"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { Search } from "./search";
import { OUTCOME_LABEL, clock, type Pupil, type Visit } from "./types";

export function Room({ onOpen }: { onOpen: (studentId: string) => void }) {
  const [rows, setRows] = useState<Visit[] | null>(null);
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [f, setF] = useState({ complaint: "", temperature: "", observations: "", treatment: "" });
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("visits", () => sb<Visit[]>("health/visits"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!rows) return <Loading />;
  const here = rows.filter((v) => !v.leftAt);
  const gone = rows.filter((v) => v.leftAt);

  return (
    <div className="space-y-5">
      {!pupil ? (
        <Search label="Who has come in? (name or admission number)" onPick={setPupil} />
      ) : (
        <Card className="space-y-3 ring-2 ring-indigo-300">
          <h2 className="font-semibold">
            Arrival: {pupil.name}{" "}
            <span className="text-ink-muted text-sm font-normal">{pupil.classLabel}</span>
          </h2>
          {pupil.flagged && (
            <p role="alert" className="rounded-xl bg-amber-50 p-3 text-sm font-semibold">
              This child has a health alert.{" "}
              <button type="button" className="underline" onClick={() => onOpen(pupil.id)}>
                Read the record first.
              </button>
            </p>
          )}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="What is the complaint?">
              <input
                className={inputCls}
                maxLength={300}
                value={f.complaint}
                onChange={(e) => setF({ ...f, complaint: e.target.value })}
              />
            </Field>
            <Field label="Temperature °C (if taken)">
              <input
                className={inputCls}
                type="number"
                step="0.1"
                min={30}
                max={45}
                value={f.temperature}
                onChange={(e) => setF({ ...f, temperature: e.target.value })}
              />
            </Field>
            <Field label="What you see">
              <input
                className={inputCls}
                maxLength={2000}
                value={f.observations}
                onChange={(e) => setF({ ...f, observations: e.target.value })}
              />
            </Field>
            <Field label="Care given">
              <input
                className={inputCls}
                maxLength={1000}
                value={f.treatment}
                onChange={(e) => setF({ ...f, treatment: e.target.value })}
              />
            </Field>
          </div>
          <div className="flex gap-2">
            <Btn
              variant="primary"
              busy={busy === "arrive"}
              disabled={!f.complaint.trim()}
              onClick={async () => {
                const v = await run(
                  "arrive",
                  () =>
                    sb("health/visits", {
                      body: {
                        studentId: pupil.id,
                        ...f,
                        temperature: f.temperature ? Number(f.temperature) : null,
                      },
                    }),
                  "Recorded",
                );
                if (v !== undefined) {
                  setPupil(null);
                  setF({ complaint: "", temperature: "", observations: "", treatment: "" });
                  await load();
                }
              }}
            >
              Record arrival
            </Btn>
            <Btn variant="ghost" onClick={() => setPupil(null)}>
              Cancel
            </Btn>
          </div>
        </Card>
      )}

      <section aria-labelledby="here" className="space-y-2">
        <h2 id="here" className="text-lg font-semibold">
          Here now ({here.length})
        </h2>
        {here.length === 0 ? (
          <Empty>Nobody is in the health room.</Empty>
        ) : (
          here.map((v) => <VisitCard key={v.id} v={v} onOpen={onOpen} onChanged={load} />)
        )}
      </section>
      {gone.length > 0 && (
        <section aria-labelledby="gone" className="space-y-2">
          <h2 id="gone" className="text-lg font-semibold">
            Seen today
          </h2>
          {gone.map((v) => (
            <VisitCard key={v.id} v={v} onOpen={onOpen} onChanged={load} />
          ))}
        </section>
      )}
    </div>
  );
}

function VisitCard({
  v,
  onOpen,
  onChanged,
}: {
  v: Visit;
  onOpen: (studentId: string) => void;
  onChanged: () => Promise<void>;
}) {
  const [f, setF] = useState({ outcome: "BACK_TO_CLASS", treatment: v.treatment ?? "" });
  const [note, setNote] = useState<string | null>(null);
  const { busy, run } = useAction();
  return (
    <Card className="space-y-2 p-4 text-sm">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <button
            type="button"
            className="font-semibold underline"
            onClick={() => onOpen(v.studentId)}
          >
            {v.studentName}
          </button>{" "}
          <span className="text-ink-muted">{v.classLabel}</span>
          <p>{v.complaint}</p>
          <p className="text-ink-muted text-xs">
            {[
              `in ${clock(v.arrivedAt)}`,
              v.temperature ? `${v.temperature} °C` : null,
              v.observations,
              v.treatment,
              v.leftAt ? `left ${clock(v.leftAt)}` : null,
              v.parentToldAt ? `parents informed ${clock(v.parentToldAt)}` : null,
            ]
              .filter(Boolean)
              .join(" · ")}
          </p>
        </div>
        {v.outcome && (
          <Badge tone={v.outcome === "BACK_TO_CLASS" ? "green" : "amber"}>
            {OUTCOME_LABEL[v.outcome]}
          </Badge>
        )}
      </div>
      {!v.leftAt && (
        <div className="grid gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
          <Field label="Care given">
            <input
              className={inputCls}
              maxLength={1000}
              value={f.treatment}
              onChange={(e) => setF({ ...f, treatment: e.target.value })}
            />
          </Field>
          <Field label="Outcome">
            <select
              className={inputCls}
              value={f.outcome}
              onChange={(e) => setF({ ...f, outcome: e.target.value })}
            >
              {Object.entries(OUTCOME_LABEL).map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
          </Field>
          <Btn
            variant="success"
            busy={busy === "leave"}
            aria-label={`End visit of ${v.studentName}`}
            onClick={async () => {
              const r = await run(
                "leave",
                () => sb(`health/visits/${v.id}/leave`, { body: f }),
                "Visit ended",
              );
              if (r !== undefined) await onChanged();
            }}
          >
            End visit
          </Btn>
        </div>
      )}
      {!v.parentToldAt && (
        <div className="flex flex-wrap gap-2">
          <Btn
            size="sm"
            busy={busy === "notify"}
            aria-label={`Send parents of ${v.studentName} a notice`}
            onClick={async () => {
              const r = await run("notify", () =>
                sb<{ sent: boolean; reason?: string }>(`health/visits/${v.id}/notify`, {
                  method: "POST",
                }),
              );
              if (!r) return;
              if (r.sent) await onChanged();
              else setNote(r.reason ?? "The notice could not be sent. Please telephone.");
            }}
          >
            Send parents a notice
          </Btn>
          <Btn
            size="sm"
            variant="ghost"
            aria-label={`Parents of ${v.studentName} telephoned`}
            onClick={async () => {
              const r = await run(
                "phone",
                () => sb(`health/visits/${v.id}/telephoned`, { method: "POST" }),
                "Noted",
              );
              if (r !== undefined) await onChanged();
            }}
          >
            I telephoned them
          </Btn>
        </div>
      )}
      {note && (
        <p role="alert" className="font-medium text-amber-800">
          {note}
        </p>
      )}
    </Card>
  );
}
