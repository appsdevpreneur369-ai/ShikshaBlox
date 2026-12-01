"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { dayText, options, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { CHECK, RESULT, type Check, type CheckDetail, type Work } from "./types";

export function Inspections() {
  const { data, error, setData, reload } = useLoad<Work>("facilities/work");
  const [editing, setEditing] = useState<Check | "new" | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-3">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save inspection"
          initial={editing === "new" ? { everyDays: 365, active: true } : editing}
          fields={[
            { name: "title", label: "Title", required: true, maxLength: 120 },
            {
              name: "kind",
              label: "Kind",
              type: "select",
              required: true,
              options: options(CHECK),
            },
            { name: "everyDays", label: "Every how many days", type: "number", required: true },
            { name: "nextDue", label: "Next due", type: "date" },
            { name: "responsible", label: "Responsible", maxLength: 120 },
            { name: "statutory", label: "Required by law or the board", type: "checkbox" },
            { name: "active", label: "In use", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const r = await run(
              "check",
              () =>
                sb<Work>(
                  editing === "new"
                    ? "facilities/inspections"
                    : `facilities/inspections/${editing.id}`,
                  { method: editing === "new" ? "POST" : "PUT", body: v },
                ),
              "Saved",
            );
            if (r) {
              setData(r);
              setEditing(null);
            }
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setEditing("new")}>
          Plan an inspection
        </Btn>
      )}
      {data.checks.length === 0 && <Empty>No inspections planned.</Empty>}
      {data.checks.map((c) => (
        <Card key={c.id} className="space-y-2 p-3 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{c.title}</span>
              <span className="text-ink-muted block text-xs">
                {CHECK[c.kind]} · next {dayText(c.nextDue)}
                {c.certificateNo
                  ? ` · certificate ${c.certificateNo}${c.certificateExpires ? ` until ${dayText(c.certificateExpires)}` : ""}`
                  : ""}
              </span>
            </span>
            {c.statutory && <Badge tone="purple">Required</Badge>}
            {c.due && <Badge tone="red">Due</Badge>}
            {c.expiring && <Badge tone="amber">Certificate ending</Badge>}
            <Btn size="sm" aria-label={`Change ${c.title}`} onClick={() => setEditing(c)}>
              Change
            </Btn>
            <Btn
              size="sm"
              aria-label={`Records of ${c.title}`}
              onClick={() => setOpen(open === c.id ? null : c.id)}
            >
              Records
            </Btn>
          </div>
          {open === c.id && <Records id={c.id} onSaved={reload} />}
        </Card>
      ))}
    </div>
  );
}

function Records({ id, onSaved }: { id: string; onSaved: () => void }) {
  const { data, setData } = useLoad<CheckDetail>(`facilities/inspections/${id}`);
  const { run } = useAction();
  return (
    <div className="space-y-2">
      <RecordForm
        submit="Record this inspection"
        initial={{ result: "PASS" }}
        fields={[
          { name: "doneOn", label: "Date (empty for today)", type: "date" },
          {
            name: "result",
            label: "Result",
            type: "select",
            required: true,
            options: options(RESULT),
          },
          { name: "certificateNo", label: "Certificate number", maxLength: 80 },
          { name: "certificateExpires", label: "Certificate valid until", type: "date" },
          { name: "note", label: "What was found", required: true, maxLength: 500, wide: true },
        ]}
        onSubmit={async (v) => {
          const r = await run(
            "inspect",
            () => sb<CheckDetail>(`facilities/inspections/${id}/records`, { body: v }),
            "Recorded",
          );
          if (r) {
            setData(r);
            onSaved();
          }
          return r !== undefined;
        }}
      />
      {data?.history.map((h, i) => (
        <p key={i}>
          <span className="font-medium">
            {dayText(h.doneOn)} · {RESULT[h.result]}
          </span>
          <span className="block">
            {h.note}
            {h.certificateNo ? ` · ${h.certificateNo}` : ""} · {h.by}
          </span>
        </p>
      ))}
    </div>
  );
}
