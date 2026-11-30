"use client";

import { useCallback, useEffect, useState } from "react";
import { Download } from "lucide-react";
import { Badge, Btn, Card, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { TrainingForm } from "./training-form";
import { STANDING_LABEL, day, type Course, type Summary, type Training } from "./types";

export function TrainingTab({
  summary,
  onSummary,
}: {
  summary: Summary;
  onSummary: (s: Summary) => void;
}) {
  const [pending, setPending] = useState<Training[] | null>(null);
  const [courses, setCourses] = useState<Course[]>([]);
  const [adding, setAdding] = useState(false);
  const [chosen, setChosen] = useState<string[]>([]);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setPending((await run("pending", () => sb<Training[]>("growth/records?status=PENDING"))) ?? []);
    const s = await run("summary", () => sb<Summary>("growth/summary"));
    if (s) onSummary(s);
  }, [run, onSummary]);
  useEffect(() => {
    const t = setTimeout(() => {
      void load();
      void run("courses", () => sb<Course[]>("growth/courses")).then((r) => setCourses(r ?? []));
    }, 0);
    return () => clearTimeout(t);
  }, [load, run]);
  const decide = async (r: Training, decision: string) => {
    const x = await run(
      r.id,
      () =>
        sb(`growth/records/${r.id}/decision`, {
          body: { decision, note: notes[r.id] || null },
        }),
      decision === "VERIFIED" ? "Verified" : "Not accepted",
    );
    if (x !== undefined) await load();
  };

  return (
    <div className="space-y-6">
      <section aria-labelledby="rec" className="space-y-3">
        <h2 id="rec" className="text-lg font-semibold">
          Record training
        </h2>
        {!adding ? (
          <Btn variant="primary" onClick={() => setAdding(true)}>
            Record training for staff
          </Btn>
        ) : (
          <Card className="space-y-3">
            <fieldset className="flex flex-wrap gap-3 text-sm">
              <legend className="mb-1.5 font-medium">Who attended</legend>
              {summary.hours.map((p) => (
                <label key={p.staffId} className="flex items-center gap-1.5">
                  <input
                    type="checkbox"
                    checked={chosen.includes(p.staffId)}
                    onChange={(e) =>
                      setChosen(
                        e.target.checked
                          ? [...chosen, p.staffId]
                          : chosen.filter((x) => x !== p.staffId),
                      )
                    }
                  />
                  {p.staffName}
                </label>
              ))}
            </fieldset>
            <TrainingForm
              courses={courses.filter((c) => c.active)}
              busy={busy === "record"}
              disabled={chosen.length === 0}
              saveLabel="Save training"
              onCancel={() => setAdding(false)}
              onSave={async (training) => {
                const x = await run(
                  "record",
                  () => sb("growth/records", { body: { staffIds: chosen, training } }),
                  "Recorded",
                );
                if (x !== undefined) {
                  setAdding(false);
                  setChosen([]);
                  await load();
                }
              }}
            />
          </Card>
        )}
      </section>

      <section aria-labelledby="chk" className="space-y-3">
        <h2 id="chk" className="text-lg font-semibold">
          Waiting to be checked
        </h2>
        {!pending ? (
          <Loading />
        ) : pending.length === 0 ? (
          <Empty>Nothing to check.</Empty>
        ) : (
          <ul className="space-y-3">
            {pending.map((r) => (
              <li key={r.id}>
                <Card className="space-y-2 text-sm">
                  <p className="font-semibold">
                    {r.staffName}: {r.title}
                  </p>
                  <p className="text-ink-muted text-xs">
                    {day(r.completedOn)} · {r.hours} hours
                    {r.provider ? ` · ${r.provider}` : ""}
                    {r.note ? ` · ${r.note}` : ""}
                  </p>
                  <div className="flex flex-wrap items-center gap-2">
                    {r.fileName && (
                      <Btn
                        size="sm"
                        variant="ghost"
                        aria-label={`Certificate of ${r.staffName} for ${r.title}`}
                        onClick={async () => {
                          const x = await run("file", () =>
                            sb<{ url: string }>(`growth/records/${r.id}/certificate`),
                          );
                          if (x) window.location.assign(x.url);
                        }}
                      >
                        <Download className="size-4" aria-hidden /> Certificate
                      </Btn>
                    )}
                    <Btn
                      size="sm"
                      variant="success"
                      busy={busy === r.id}
                      aria-label={`Verify ${r.title} of ${r.staffName}`}
                      onClick={() => void decide(r, "VERIFIED")}
                    >
                      Verify
                    </Btn>
                    <input
                      aria-label={`Why not accept ${r.title}`}
                      placeholder="Reason, if not accepting"
                      maxLength={200}
                      className={`${inputCls} max-w-xs`}
                      value={notes[r.id] ?? ""}
                      onChange={(e) => setNotes({ ...notes, [r.id]: e.target.value })}
                    />
                    <Btn
                      size="sm"
                      variant="danger"
                      disabled={!notes[r.id]?.trim()}
                      aria-label={`Do not accept ${r.title} of ${r.staffName}`}
                      onClick={() => void decide(r, "REJECTED")}
                    >
                      Do not accept
                    </Btn>
                  </div>
                </Card>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section aria-labelledby="due" className="space-y-3">
        <h2 id="due" className="text-lg font-semibold">
          Required training that needs attention
        </h2>
        {summary.due.length === 0 ? (
          <Empty>Everyone is up to date.</Empty>
        ) : (
          <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
            {summary.due.map((d) => (
              <li
                key={`${d.staffId}-${d.courseId}`}
                className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 text-sm"
              >
                <span>
                  <span className="font-medium">{d.staffName}</span> · {d.course}
                </span>
                <Badge tone={d.standing === "EXPIRING" ? "amber" : "red"}>
                  {STANDING_LABEL[d.standing]}
                  {d.expiresOn ? ` · ${day(d.expiresOn)}` : ""}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section aria-labelledby="hrs" className="space-y-3">
        <h2 id="hrs" className="text-lg font-semibold">
          Verified hours since {day(summary.from)}
        </h2>
        <Card>
          <ul className="space-y-2 text-sm">
            {summary.hours.map((p) => (
              <li key={p.staffId} className="flex flex-wrap items-center justify-between gap-2">
                <span>{p.staffName}</span>
                <span className="tabular-nums">
                  {p.hours} of {summary.targetHours}
                </span>
              </li>
            ))}
          </ul>
        </Card>
      </section>
    </div>
  );
}
