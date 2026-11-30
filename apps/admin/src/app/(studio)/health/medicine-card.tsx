"use client";

import { useState } from "react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { CONSENT_LABEL, day, stamp, type HealthRecord, type Medication } from "./types";

/** One medicine: whether it may be given now, giving a dose, consent on paper and stopping. */
export function MedicineCard({
  m,
  guardians,
  onChanged,
  onOpen,
}: {
  m: Medication;
  /** Given on a student's record, where consent signed on paper can be entered. */
  guardians?: HealthRecord["guardians"];
  onChanged: () => Promise<void>;
  onOpen?: () => void;
}) {
  const [note, setNote] = useState("");
  const [paper, setPaper] = useState({ guardianId: "", note: "" });
  const { busy, run } = useAction();
  const act = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb(path, { body }), ok);
    if (r !== undefined) {
      setNote("");
      await onChanged();
    }
  };
  return (
    <Card className="space-y-2 p-4 text-sm">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          {onOpen && (
            <button type="button" className="block font-semibold underline" onClick={onOpen}>
              {m.studentName}
            </button>
          )}
          <p className="font-semibold">
            {m.medicine} · {m.dose}
          </p>
          <p>{m.instructions}</p>
          <p className="text-ink-muted text-xs">
            {day(m.startsOn)} to {day(m.endsOn)} · up to {m.maxPerDay} a day · given today{" "}
            {m.givenToday}
            {m.consentHow
              ? ` · answered ${m.consentHow === "PORTAL" ? "on the parent portal" : "on paper"}${m.consentBy ? ` by ${m.consentBy}` : ""}`
              : ""}
            {m.consentNote ? ` · ${m.consentNote}` : ""}
          </p>
        </div>
        <Badge
          tone={m.status === "CONSENTED" ? "green" : m.status === "WAITING" ? "amber" : "gray"}
        >
          {CONSENT_LABEL[m.status]}
        </Badge>
      </div>
      {m.doses.length > 0 && (
        <p className="text-ink-muted text-xs">
          Last given:{" "}
          {m.doses
            .slice(0, 3)
            .map((d) => `${stamp(d.at)}${d.by ? ` by ${d.by}` : ""}${d.note ? ` (${d.note})` : ""}`)
            .join("; ")}
        </p>
      )}
      {!m.blocked ? (
        <div className="flex flex-wrap items-center gap-2">
          <input
            aria-label={`Note on dose of ${m.medicine} for ${m.studentName}`}
            placeholder="Note (optional)"
            maxLength={300}
            className={`${inputCls} max-w-xs`}
            value={note}
            onChange={(e) => setNote(e.target.value)}
          />
          <Btn
            size="sm"
            variant="success"
            busy={busy === `health/medicines/${m.id}/doses`}
            aria-label={`Record a dose of ${m.medicine} for ${m.studentName}`}
            onClick={() => void act(`health/medicines/${m.id}/doses`, { note }, "Dose recorded")}
          >
            Record a dose
          </Btn>
        </div>
      ) : (
        <p className="font-medium text-amber-800">Do not give: {m.blocked}</p>
      )}
      {guardians && m.status === "WAITING" && (
        <div className="grid gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
          <Field label="Signed on paper by">
            <select
              className={inputCls}
              value={paper.guardianId}
              onChange={(e) => setPaper({ ...paper, guardianId: e.target.value })}
            >
              <option value="">Choose a guardian…</option>
              {guardians.map((g) => (
                <option key={g.id} value={g.id}>
                  {g.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Where the signed form is kept">
            <input
              className={inputCls}
              maxLength={300}
              value={paper.note}
              onChange={(e) => setPaper({ ...paper, note: e.target.value })}
            />
          </Field>
          <Btn
            size="sm"
            disabled={!paper.guardianId || !paper.note.trim()}
            onClick={() =>
              void act(`health/medicines/${m.id}/written-consent`, paper, "Consent recorded")
            }
          >
            Record consent
          </Btn>
        </div>
      )}
      {(m.status === "CONSENTED" || m.status === "WAITING") && (
        <Btn
          size="sm"
          variant="ghost"
          aria-label={`Stop ${m.medicine} for ${m.studentName}`}
          onClick={() => void act(`health/medicines/${m.id}/stop`, {}, "Stopped")}
        >
          Stop this medicine
        </Btn>
      )}
    </Card>
  );
}
