"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { INCIDENT_LABEL, stamp, type Incident } from "./types";

export function Incidents({ manage }: { manage: boolean }) {
  const [rows, setRows] = useState<Incident[] | null>(null);
  const [f, setF] = useState({ kind: "OTHER", description: "" });
  const [notes, setNotes] = useState<Record<string, string>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    if (!manage) return;
    setRows((await run("incidents", () => sb<Incident[]>("gate/incidents"))) ?? []);
  }, [manage, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  const follow = async (i: Incident, close: boolean) => {
    const r = await run(
      i.id,
      () => sb<Incident[]>(`gate/incidents/${i.id}/notes`, { body: { note: notes[i.id], close } }),
      close ? "Closed" : "Note added",
    );
    if (r) {
      setRows(r);
      setNotes({ ...notes, [i.id]: "" });
    }
  };

  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="font-semibold">Report an incident</h2>
        <p className="text-ink-muted text-sm">
          Write facts only. An entry cannot be changed afterwards; follow-up notes can be added. For
          a child protection concern, tell the safeguarding lead directly.
        </p>
        <div className="grid gap-3 sm:grid-cols-3">
          <Field label="Kind of incident">
            <select
              className={inputCls}
              value={f.kind}
              onChange={(e) => setF({ ...f, kind: e.target.value })}
            >
              {Object.entries(INCIDENT_LABEL).map(([k, v]) => (
                <option key={k} value={k}>
                  {v}
                </option>
              ))}
            </select>
          </Field>
          <div className="sm:col-span-2">
            <Field label="What happened">
              <textarea
                className={inputCls}
                rows={3}
                maxLength={2000}
                value={f.description}
                onChange={(e) => setF({ ...f, description: e.target.value })}
              />
            </Field>
          </div>
        </div>
        <Btn
          variant="primary"
          busy={busy === "report"}
          disabled={!f.description.trim()}
          onClick={async () => {
            const r = await run("report", () => sb("gate/incidents", { body: f }), "Reported");
            if (r !== undefined) {
              setF({ kind: "OTHER", description: "" });
              await load();
            }
          }}
        >
          Report
        </Btn>
      </Card>
      {manage &&
        (!rows ? (
          <Loading />
        ) : rows.length === 0 ? (
          <Empty>No incidents recorded.</Empty>
        ) : (
          <ul className="space-y-3">
            {rows.map((i) => (
              <li key={i.id}>
                <Card className="space-y-2 text-sm">
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <p className="font-semibold">{INCIDENT_LABEL[i.kind]}</p>
                    <Badge tone={i.status === "OPEN" ? "amber" : "gray"}>
                      {i.status === "OPEN" ? "Open" : "Closed"}
                    </Badge>
                  </div>
                  <p className="whitespace-pre-line">{i.description}</p>
                  <p className="text-ink-muted text-xs">
                    {stamp(i.occurredAt)}
                    {i.student ? ` · ${i.student}` : ""}
                    {i.reportedBy ? ` · reported by ${i.reportedBy}` : ""}
                  </p>
                  {i.notes.map((n, k) => (
                    <p key={k} className="border-l-2 border-black/10 pl-2">
                      {n.note}
                      <span className="text-ink-muted text-xs">
                        {" "}
                        · {stamp(n.at)}
                        {n.by ? ` · ${n.by}` : ""}
                      </span>
                    </p>
                  ))}
                  <div className="flex flex-wrap items-center gap-2">
                    <input
                      aria-label={`Follow-up on ${INCIDENT_LABEL[i.kind]} of ${stamp(i.occurredAt)}`}
                      placeholder="Follow-up note"
                      maxLength={1000}
                      className={`${inputCls} max-w-sm`}
                      value={notes[i.id] ?? ""}
                      onChange={(e) => setNotes({ ...notes, [i.id]: e.target.value })}
                    />
                    <Btn
                      size="sm"
                      disabled={!notes[i.id]?.trim()}
                      onClick={() => void follow(i, false)}
                    >
                      Add note
                    </Btn>
                    {i.status === "OPEN" && (
                      <Btn
                        size="sm"
                        variant="success"
                        disabled={!notes[i.id]?.trim()}
                        onClick={() => void follow(i, true)}
                      >
                        Close with note
                      </Btn>
                    )}
                  </div>
                </Card>
              </li>
            ))}
          </ul>
        ))}
    </div>
  );
}
