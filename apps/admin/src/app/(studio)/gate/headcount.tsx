"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { clock, type Muster } from "./types";

export function Headcount({ operate, manage }: { operate: boolean; manage: boolean }) {
  const [m, setM] = useState<Muster | null | undefined>(undefined);
  const [group, setGroup] = useState("");
  const [note, setNote] = useState("");
  const [finished, setFinished] = useState<Muster | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const r = await run("muster", () => sb<{ muster?: Muster }>("gate/muster"));
    if (r) setM(r.muster ?? null);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    // Several people count at once: refresh what the others have marked.
    const again = setInterval(() => void load(), 15000);
    return () => {
      clearTimeout(t);
      clearInterval(again);
    };
  }, [load]);
  if (m === undefined) return <Loading />;

  if (!m)
    return (
      <div className="space-y-3">
        {finished && (
          <Card className="text-sm">
            Last headcount ended: {finished.safe} safe, {finished.missing} missing,{" "}
            {finished.notOnSite} not on site, {finished.unknown} not counted, of {finished.total}.
          </Card>
        )}
        {operate ? (
          <Card className="space-y-3">
            <p className="text-sm">
              A headcount lists everyone who may be on the premises: students not recorded absent or
              collected, staff not marked away, and visitors inside. Class teachers mark their own
              class.
            </p>
            <div className="flex flex-wrap gap-2">
              <Btn
                variant="danger"
                busy={busy === "start"}
                onClick={async () => {
                  const x = await run("start", () =>
                    sb<Muster>("gate/muster", { body: { kind: "EMERGENCY" } }),
                  );
                  if (x) setM(x);
                }}
              >
                Start emergency headcount
              </Btn>
              <Btn
                onClick={async () => {
                  const x = await run("start", () =>
                    sb<Muster>("gate/muster", { body: { kind: "DRILL" } }),
                  );
                  if (x) setM(x);
                }}
              >
                Start a drill
              </Btn>
            </div>
          </Card>
        ) : (
          <Card className="text-sm">No headcount is running.</Card>
        )}
      </div>
    );

  const groups = [...new Set(m.people.map((p) => p.group))];
  const shown = group ? m.people.filter((p) => p.group === group) : [];
  const mark = async (marks: { id: string; state: string }[]) => {
    const x = await run("mark", () => sb<Muster>(`gate/muster/${m.id}/marks`, { body: { marks } }));
    if (x) setM(x);
  };

  return (
    <div className="space-y-4">
      <Card className="space-y-1 ring-2 ring-red-300">
        <h2 className="text-lg font-bold">
          {m.kind === "DRILL" ? "Drill" : "Emergency"} headcount since {clock(m.startedAt)}
        </h2>
        <p role="status" className="font-medium">
          {m.safe} safe · {m.missing} missing · {m.unknown} not counted · {m.notOnSite} not on site,
          of {m.total}
        </p>
      </Card>
      <Field label="Class or group to count">
        <select className={inputCls} value={group} onChange={(e) => setGroup(e.target.value)}>
          <option value="">Choose…</option>
          {groups.map((g) => {
            const left = m.people.filter(
              (p) => p.group === g && (p.state === "UNKNOWN" || p.state === "MISSING"),
            ).length;
            return (
              <option key={g} value={g}>
                {g} {left ? `(${left} to account for)` : "(all accounted)"}
              </option>
            );
          })}
        </select>
      </Field>
      {group && (
        <>
          <Btn
            variant="success"
            onClick={() =>
              void mark(
                shown
                  .filter((p) => p.state === "UNKNOWN")
                  .map((p) => ({ id: p.id, state: "SAFE" })),
              )
            }
            disabled={!shown.some((p) => p.state === "UNKNOWN")}
          >
            Mark the rest of {group} safe
          </Btn>
          <ul className="space-y-2">
            {shown.map((p) => (
              <li key={p.id}>
                <Card className="flex flex-wrap items-center justify-between gap-2 p-3 text-sm">
                  <span className="min-w-36 flex-1 font-medium">{p.name}</span>
                  <Badge
                    tone={p.state === "SAFE" ? "green" : p.state === "MISSING" ? "red" : "gray"}
                  >
                    {p.state === "SAFE"
                      ? "Safe"
                      : p.state === "MISSING"
                        ? "Missing"
                        : p.state === "NOT_ON_SITE"
                          ? "Not on site"
                          : "Not counted"}
                  </Badge>
                  <span className="flex flex-wrap gap-1">
                    {(
                      [
                        ["SAFE", "Safe"],
                        ["MISSING", "Missing"],
                        ["NOT_ON_SITE", "Not here today"],
                      ] as const
                    ).map(([state, label]) => (
                      <Btn
                        key={state}
                        size="sm"
                        variant={state === "MISSING" ? "danger" : "secondary"}
                        disabled={p.state === state}
                        aria-label={`${label}: ${p.name}`}
                        onClick={() => void mark([{ id: p.id, state }])}
                      >
                        {label}
                      </Btn>
                    ))}
                  </span>
                </Card>
              </li>
            ))}
          </ul>
        </>
      )}
      {manage && (
        <Card className="space-y-2">
          <Field label="What happened (needed if anyone is unaccounted for)">
            <input
              className={inputCls}
              maxLength={500}
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </Field>
          <Btn
            busy={busy === "end"}
            onClick={async () => {
              const x = await run(
                "end",
                () => sb<Muster>(`gate/muster/${m.id}/end`, { body: { note: note || null } }),
                "Headcount ended",
              );
              if (x) {
                setFinished(x);
                setM(null);
                setNote("");
                setGroup("");
              }
            }}
          >
            End headcount
          </Btn>
        </Card>
      )}
    </div>
  );
}
