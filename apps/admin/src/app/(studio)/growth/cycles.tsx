"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Trash2 } from "lucide-react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { CyclePeople } from "./cycle-people";
import { day, todayIst, type Criterion, type Cycle } from "./types";

const TONE = { DRAFT: "gray", OPEN: "green", CLOSED: "gray" } as const;
const LABEL = { DRAFT: "Draft", OPEN: "Open", CLOSED: "Closed" } as const;

export function Cycles() {
  const [rows, setRows] = useState<Cycle[] | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const [editing, setEditing] = useState<Cycle | "new" | null>(null);
  const { run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("cycles", () => sb<Cycle[]>("growth/cycles"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!rows) return <Loading />;
  const chosen = rows.find((c) => c.id === open);

  if (editing)
    return (
      <CycleForm
        cycle={editing === "new" ? null : editing}
        onDone={(id) => {
          setEditing(null);
          if (id) setOpen(id);
          void load();
        }}
      />
    );
  if (chosen)
    return (
      <div className="space-y-4">
        <Btn
          size="sm"
          variant="ghost"
          onClick={() => {
            setOpen(null);
            void load();
          }}
        >
          <ArrowLeft className="size-4" aria-hidden /> All cycles
        </Btn>
        <CyclePeople cycle={chosen} onChanged={load} onEdit={() => setEditing(chosen)} />
      </div>
    );
  return (
    <div className="space-y-4">
      <Btn variant="primary" onClick={() => setEditing("new")}>
        New appraisal cycle
      </Btn>
      {rows.length === 0 ? (
        <Empty>No appraisal cycles yet.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((c) => (
            <li key={c.id}>
              <button
                type="button"
                onClick={() => setOpen(c.id)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left text-sm hover:bg-black/[0.02]"
              >
                <span>
                  <span className="font-semibold">{c.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {day(c.startsOn)} to {day(c.endsOn)} · {c.people} people · {c.reviewed} reviewed
                    · {c.signedOff} signed off
                  </span>
                </span>
                <Badge tone={TONE[c.status]}>{LABEL[c.status]}</Badge>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function CycleForm({ cycle, onDone }: { cycle: Cycle | null; onDone: (id?: string) => void }) {
  const year = Number(todayIst().slice(0, 4)) - (Number(todayIst().slice(5, 7)) >= 4 ? 0 : 1);
  const [f, setF] = useState({
    name: cycle?.name ?? "",
    startsOn: cycle?.startsOn ?? `${year}-04-01`,
    endsOn: cycle?.endsOn ?? `${year + 1}-03-31`,
    selfDue: cycle?.selfDue ?? "",
    reviewDue: cycle?.reviewDue ?? "",
    peerReviews: cycle?.peerReviews ?? false,
  });
  const [criteria, setCriteria] = useState<{ name: string; weight: string }[]>(
    (
      cycle?.criteria ??
      ([
        { name: "Teaching and learning", weight: 40 },
        { name: "Pupil care and safety", weight: 30 },
        { name: "Teamwork", weight: 15 },
        { name: "Professional development", weight: 15 },
      ] as Criterion[])
    ).map((c) => ({ name: c.name, weight: String(c.weight) })),
  );
  const { busy, run } = useAction();
  const fixed = !!cycle && cycle.status !== "DRAFT";
  const date = (k: "startsOn" | "endsOn" | "selfDue" | "reviewDue", label: string) => (
    <Field label={label}>
      <input
        className={inputCls}
        type="date"
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">{cycle ? "Edit cycle" : "New appraisal cycle"}</h2>
      <Field label="Name of the cycle">
        <input
          className={inputCls}
          maxLength={80}
          value={f.name}
          onChange={(e) => setF({ ...f, name: e.target.value })}
        />
      </Field>
      <div className="grid gap-3 sm:grid-cols-4">
        {date("startsOn", "Period from")}
        {date("endsOn", "Period to")}
        {date("selfDue", "Self-assessment by")}
        {date("reviewDue", "Review by")}
      </div>
      {fixed ? (
        <p className="text-ink-muted text-sm">
          The criteria and peer setting are fixed once a cycle has opened.
        </p>
      ) : (
        <>
          <fieldset className="space-y-2">
            <legend className="mb-1 text-sm font-medium">Criteria and weights</legend>
            {criteria.map((c, i) => (
              <div key={i} className="flex flex-wrap items-center gap-2">
                <input
                  aria-label={`Criterion ${i + 1}`}
                  className={`${inputCls} max-w-xs`}
                  maxLength={80}
                  value={c.name}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((x, j) => (j === i ? { ...x, name: e.target.value } : x)),
                    )
                  }
                />
                <input
                  aria-label={`Weight of criterion ${i + 1}`}
                  className={`${inputCls} w-24!`}
                  type="number"
                  min={0}
                  max={100}
                  value={c.weight}
                  onChange={(e) =>
                    setCriteria(
                      criteria.map((x, j) => (j === i ? { ...x, weight: e.target.value } : x)),
                    )
                  }
                />
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Remove criterion ${i + 1}`}
                  onClick={() => setCriteria(criteria.filter((_, j) => j !== i))}
                >
                  <Trash2 className="size-4" aria-hidden />
                </Btn>
              </div>
            ))}
            <Btn size="sm" onClick={() => setCriteria([...criteria, { name: "", weight: "10" }])}>
              Add criterion
            </Btn>
          </fieldset>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={f.peerReviews}
              onChange={(e) => setF({ ...f, peerReviews: e.target.checked })}
            />
            Collect comments from peers (shown to the person without names)
          </label>
        </>
      )}
      <div className="flex flex-wrap gap-2">
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={!f.name.trim() || !f.startsOn || !f.endsOn}
          onClick={async () => {
            const r = await run(
              "save",
              () =>
                sb<Cycle>(cycle ? `growth/cycles/${cycle.id}` : "growth/cycles", {
                  method: cycle ? "PUT" : "POST",
                  body: {
                    ...f,
                    selfDue: f.selfDue || null,
                    reviewDue: f.reviewDue || null,
                    criteria: criteria.map((c) => ({ name: c.name, weight: Number(c.weight) })),
                  },
                }),
              "Saved",
            );
            if (r) onDone(r.id);
          }}
        >
          Save cycle
        </Btn>
        <Btn variant="ghost" onClick={() => onDone(cycle?.id)}>
          Cancel
        </Btn>
      </div>
    </Card>
  );
}
