"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import { options, Problem, RecordForm, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { ActionRow, EntryRow } from "./rows";
import { ACTION, type Overview, type StudentRecord } from "./types";

export function Student({ id, o, onBack }: { id: string; o: Overview; onBack: () => void }) {
  const { data: r, error, setData } = useLoad<StudentRecord>(`behaviour/students/${id}`);
  const [category, setCategory] = useState("");
  const [cancelling, setCancelling] = useState<string | null>(null);
  const [closing, setClosing] = useState<string | null>(null);
  const [planning, setPlanning] = useState(false);
  const { run } = useAction();
  if (!r) return error ? <Problem text={error} /> : <Loading />;
  const send = async (path: string, body: unknown, ok: string) => {
    const x = await run(path, () => sb<StudentRecord>(path, { body }), ok);
    if (x) setData(x);
    return x !== undefined;
  };
  const chosen = o.categories.find((c) => c.id === category);
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← Back
      </Btn>
      <div>
        <h2 className="text-xl font-semibold">{r.name}</h2>
        <p className="text-ink-muted text-sm">
          {r.positivePoints} praise points · {r.concernPoints} concern points
        </p>
      </div>

      <Card className="space-y-3">
        <Field label="What happened?">
          <select
            className={inputCls}
            value={category}
            onChange={(e) => setCategory(e.target.value)}
          >
            <option value="">Choose a category…</option>
            {(["POSITIVE", "CONCERN"] as const).map((kind) => (
              <optgroup key={kind} label={kind === "POSITIVE" ? "Praise" : "Concern"}>
                {o.categories
                  .filter((c) => c.active && c.kind === kind)
                  .map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name} ({c.points})
                    </option>
                  ))}
              </optgroup>
            ))}
          </select>
        </Field>
        {chosen && (
          <RecordForm
            key={chosen.id}
            submit="Record"
            initial={{ familyVisible: chosen.kind === "POSITIVE", housePoints: o.houses }}
            fields={[
              { name: "note", label: "Note", type: "textarea", maxLength: 500 },
              { name: "happenedOn", label: "Date (empty for today)", type: "date" },
              { name: "familyVisible", label: "Show this to the family", type: "checkbox" },
              ...(chosen.kind === "POSITIVE" && o.houses
                ? [
                    {
                      name: "housePoints",
                      label: "Also count for the student's house",
                      type: "checkbox" as const,
                    },
                  ]
                : []),
            ]}
            onSubmit={async (v) => {
              if (
                await send(
                  "behaviour/entries",
                  { ...v, studentId: id, categoryId: chosen.id },
                  "Recorded",
                )
              )
                setCategory("");
            }}
            onCancel={() => setCategory("")}
          />
        )}
      </Card>

      {o.actions && (
        <section aria-labelledby="fu" className="space-y-2">
          <div className="flex items-center justify-between gap-2">
            <h3 id="fu" className="font-semibold">
              Follow-up
            </h3>
            {!planning && (
              <Btn size="sm" onClick={() => setPlanning(true)}>
                Plan a follow-up
              </Btn>
            )}
          </div>
          {planning && (
            <RecordForm
              submit="Save plan"
              initial={{ kind: "RESTORATIVE", familyVisible: true }}
              fields={[
                {
                  name: "kind",
                  label: "Kind",
                  type: "select",
                  required: true,
                  options: options(ACTION).filter(([k]) => o.manager || k !== "DETENTION"),
                },
                { name: "scheduledAt", label: "Date and time", type: "datetime", required: true },
                { name: "venue", label: "Where", maxLength: 80 },
                { name: "reason", label: "Why", required: true, maxLength: 300, wide: true },
                { name: "familyVisible", label: "Show this to the family", type: "checkbox" },
              ]}
              onSubmit={async (v) => {
                if (await send("behaviour/actions", { ...v, studentId: id }, "Planned"))
                  setPlanning(false);
              }}
              onCancel={() => setPlanning(false)}
            />
          )}
          {r.actions.length === 0 && <Empty>No follow-up planned.</Empty>}
          {r.actions.map((a) => (
            <ActionRow key={a.id} a={a}>
              {a.status === "PLANNED" &&
                (closing === a.id ? (
                  <RecordForm
                    submit="Save result"
                    initial={{ status: "DONE" }}
                    fields={[
                      {
                        name: "status",
                        label: "Result",
                        type: "select",
                        required: true,
                        options: [
                          ["DONE", "Done"],
                          ["MISSED", "Did not happen"],
                          ["CANCELLED", "Cancelled"],
                        ],
                      },
                      { name: "outcome", label: "What was agreed", type: "textarea" },
                    ]}
                    onSubmit={async (v) => {
                      if (await send(`behaviour/actions/${a.id}/close`, v, "Saved"))
                        setClosing(null);
                    }}
                    onCancel={() => setClosing(null)}
                  />
                ) : (
                  <Btn size="sm" onClick={() => setClosing(a.id)}>
                    Record the result
                  </Btn>
                ))}
            </ActionRow>
          ))}
        </section>
      )}

      <section aria-labelledby="his" className="space-y-2">
        <h3 id="his" className="font-semibold">
          History
        </h3>
        {r.entries.length === 0 && <Empty>Nothing recorded yet.</Empty>}
        {r.entries.map((e) => (
          <div key={e.id} className="space-y-2">
            <EntryRow e={e}>
              {e.canCancel && cancelling !== e.id && (
                <Btn
                  size="sm"
                  aria-label={`Cancel ${e.category}`}
                  onClick={() => setCancelling(e.id)}
                >
                  Cancel
                </Btn>
              )}
            </EntryRow>
            {cancelling === e.id && (
              <RecordForm
                submit="Cancel this entry"
                fields={[
                  { name: "reason", label: "Why is it wrong?", required: true, maxLength: 200 },
                ]}
                onSubmit={async (v) => {
                  if (await send(`behaviour/entries/${e.id}/cancel`, v, "Entry cancelled"))
                    setCancelling(null);
                }}
                onCancel={() => setCancelling(null)}
              />
            )}
          </div>
        ))}
      </section>

      {o.notes && (
        <section aria-labelledby="nt" className="space-y-2">
          <h3 id="nt" className="font-semibold">
            Pastoral notes
          </h3>
          <p className="text-ink-muted text-xs">
            Read by the writer and the school office. Never shown to families. Report child
            protection worries to the safeguarding lead, not here.
          </p>
          <RecordForm
            submit="Add note"
            fields={[
              { name: "body", label: "Note", type: "textarea", required: true, maxLength: 2000 },
            ]}
            onSubmit={(v) => send(`behaviour/students/${id}/notes`, v, "Note added")}
          />
          {r.notes.map((n) => (
            <Card key={n.id} className="p-3 text-sm">
              <p className="whitespace-pre-wrap">{n.body}</p>
              <p className="text-ink-muted text-xs">
                {n.author} · {timeText(n.writtenAt)}
              </p>
            </Card>
          ))}
        </section>
      )}
    </div>
  );
}
