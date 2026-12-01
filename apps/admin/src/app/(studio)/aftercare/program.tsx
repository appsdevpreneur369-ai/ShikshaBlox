"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import {
  dayText,
  Problem,
  PupilPicker,
  RecordForm,
  rupees,
  useLoad,
  type Values,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import type { Detail, Due, Program } from "./types";

export function ProgramForm({
  program,
  onSubmit,
  onCancel,
}: {
  program?: Program;
  onSubmit: (v: Values) => Promise<unknown>;
  onCancel: () => void;
}) {
  return (
    <RecordForm
      title={program ? "Change the programme" : "New programme"}
      submit="Save programme"
      initial={
        program ?? {
          kind: "ACTIVITY",
          allocation: "FIRST_COME",
          feeBasis: "TERM",
          active: true,
        }
      }
      fields={[
        { name: "name", label: "Name", required: true, maxLength: 80 },
        {
          name: "kind",
          label: "Kind",
          type: "select",
          required: true,
          options: [
            ["ACTIVITY", "Activity"],
            ["DAYCARE", "Day-care"],
          ],
        },
        { name: "capacity", label: "Places", type: "number", required: true },
        { name: "grades", label: "For classes (empty for all)", hint: "Class 3, Class 4" },
        { name: "meets", label: "Days and time", maxLength: 120 },
        { name: "venue", label: "Venue", maxLength: 80 },
        { name: "provider", label: "Outside provider", maxLength: 120 },
        { name: "term", label: "Term", maxLength: 40 },
        { name: "bookingOpens", label: "Booking opens (empty for today)", type: "date" },
        { name: "bookingCloses", label: "Booking closes", type: "date", required: true },
        {
          name: "allocation",
          label: "Places are given",
          type: "select",
          required: true,
          options: [
            ["FIRST_COME", "First come, first served"],
            ["LOTTERY", "By lot after booking closes"],
          ],
        },
        { name: "feePaise", label: "Charge (₹)", type: "money" },
        {
          name: "feeBasis",
          label: "Charged",
          type: "select",
          required: true,
          options: [
            ["TERM", "Per term"],
            ["MONTH", "Per month"],
            ["HOUR", "Per hour (day-care)"],
          ],
        },
        { name: "description", label: "Description", type: "textarea", maxLength: 500 },
        { name: "active", label: "Running", type: "checkbox" },
      ]}
      onSubmit={onSubmit}
      onCancel={onCancel}
    />
  );
}

export function ProgramView({
  id,
  billing,
  onBack,
}: {
  id: string;
  billing: boolean;
  onBack: () => void;
}) {
  const { data: d, error, setData } = useLoad<Detail>(`aftercare/programs/${id}`);
  const [editing, setEditing] = useState(false);
  const [collecting, setCollecting] = useState<string | null>(null);
  const { run } = useAction();
  if (!d) return error ? <Problem text={error} /> : <Loading />;
  const p = d.program;
  const base = `aftercare/programs/${id}`;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Detail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← All programmes
      </Btn>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-xl font-semibold">{p.name}</h2>
          <p className="text-ink-muted text-sm">
            {p.booked} of {p.capacity} places · booking until {dayText(p.bookingCloses)}
          </p>
        </div>
        {d.manager && (
          <div className="flex gap-2">
            <Btn size="sm" onClick={() => setEditing(true)}>
              Change
            </Btn>
            {p.allocation === "LOTTERY" && !p.drawn && (
              <Btn
                size="sm"
                variant="primary"
                onClick={() => void send(`${base}/draw`, "POST", {}, "Places drawn")}
              >
                Draw places
              </Btn>
            )}
          </div>
        )}
      </div>
      {editing && (
        <ProgramForm
          program={p}
          onCancel={() => setEditing(false)}
          onSubmit={async (v) => {
            if (await send(base, "PUT", v, "Saved")) setEditing(false);
          }}
        />
      )}
      {d.manager && (
        <Card>
          <PupilPicker
            label="Add a student"
            onPick={(s) =>
              void send(`${base}/bookings`, "POST", { studentId: s.id }, "Student added")
            }
          />
        </Card>
      )}
      {d.places.length === 0 && <Empty>Nobody has a place yet.</Empty>}
      {d.places.map((x) => (
        <Card key={x.studentId} className="space-y-2 p-3 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{x.name}</span>
              <span className="text-ink-muted block text-xs">
                {x.classLabel}
                {x.arrived ? ` · in ${x.arrived.slice(0, 5)}` : ""}
                {x.left ? ` · out ${x.left.slice(0, 5)} with ${x.collectedBy}` : ""}
              </span>
            </span>
            {x.status === "WAITING" && <Badge tone="amber">Waiting {x.position}</Badge>}
            {x.status === "REQUESTED" && <Badge tone="blue">In the draw</Badge>}
            {x.status === "BOOKED" && !x.arrived && (
              <Btn
                size="sm"
                variant="primary"
                aria-label={`Check in ${x.name}`}
                onClick={() =>
                  void send(`${base}/arrivals`, "POST", { studentId: x.studentId }, "Checked in")
                }
              >
                Check in
              </Btn>
            )}
            {x.arrived && !x.left && (
              <Btn
                size="sm"
                variant="success"
                aria-label={`Collect ${x.name}`}
                onClick={() => setCollecting(x.studentId)}
              >
                Collected
              </Btn>
            )}
            {d.manager && (
              <Btn
                size="sm"
                aria-label={`Remove ${x.name}`}
                onClick={() =>
                  void send(`${base}/bookings/${x.studentId}`, "DELETE", undefined, "Removed")
                }
              >
                Remove
              </Btn>
            )}
          </div>
          {collecting === x.studentId && (
            <RecordForm
              submit="Record collection"
              fields={[
                {
                  name: "collectedBy",
                  label: "Who collected the child?",
                  required: true,
                  maxLength: 120,
                },
                { name: "at", label: "Time (empty for now)", type: "time" },
              ]}
              onSubmit={async (v) => {
                if (
                  await send(
                    `${base}/collections`,
                    "POST",
                    { ...v, studentId: x.studentId },
                    "Recorded",
                  )
                )
                  setCollecting(null);
              }}
              onCancel={() => setCollecting(null)}
            />
          )}
        </Card>
      ))}
      {billing && p.feePaise > 0 && <Billing program={p} />}
    </div>
  );
}

function Billing({ program: p }: { program: Program }) {
  const last = new Date();
  last.setDate(0);
  const [period, setPeriod] = useState(
    p.feeBasis === "HOUR"
      ? `${last.getFullYear()}-${String(last.getMonth() + 1).padStart(2, "0")}`
      : new Date().toISOString().slice(0, 7),
  );
  const [head, setHead] = useState("");
  const query = p.feeBasis === "TERM" ? "" : `?period=${period}`;
  const { data: dues, setData } = useLoad<Due[]>(`aftercare/programs/${p.id}/dues${query}`);
  const { data: fees } = useLoad<{ heads: { id: string; name: string; active: boolean }[] }>(
    "fees/overview",
  );
  const { busy, run } = useAction();
  return (
    <section aria-labelledby="bill" className="space-y-2">
      <h3 id="bill" className="font-semibold">
        Charges
      </h3>
      <Card className="space-y-3 text-sm">
        {p.feeBasis !== "TERM" && (
          <Field label="Month">
            <input
              className={inputCls}
              type="month"
              value={period}
              onChange={(e) => setPeriod(e.target.value)}
            />
          </Field>
        )}
        {(dues ?? []).map((x) => (
          <p key={x.studentId} className="flex justify-between gap-2">
            <span>{x.name}</span>
            <span>
              {rupees(x.amountPaise)} {x.billed ? "· charged" : ""}
            </span>
          </p>
        ))}
        {dues && dues.length === 0 && <p className="text-ink-muted">Nothing to charge.</p>}
        <Field label="Add to fees under">
          <select className={inputCls} value={head} onChange={(e) => setHead(e.target.value)}>
            <option value="">Choose a fee head…</option>
            {(fees?.heads ?? [])
              .filter((h) => h.active)
              .map((h) => (
                <option key={h.id} value={h.id}>
                  {h.name}
                </option>
              ))}
          </select>
        </Field>
        <Btn
          disabled={!head || !(dues ?? []).some((x) => !x.billed)}
          busy={busy === "bill"}
          onClick={async () => {
            const r = await run(
              "bill",
              () =>
                sb<Due[]>(`aftercare/programs/${p.id}/bill`, { body: { headId: head, period } }),
              "Charges added",
            );
            if (r) setData(r);
          }}
        >
          Add charges to fees
        </Btn>
      </Card>
    </section>
  );
}
