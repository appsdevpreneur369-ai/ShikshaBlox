"use client";

import { useCallback, useEffect, useState } from "react";
import { Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { MedicineCard } from "./medicine-card";
import { OUTCOME_LABEL, day, stamp, todayIst, type HealthRecord, type Profile } from "./types";

export function RecordView({ id, onClose }: { id: string; onClose: () => void }) {
  const [r, setR] = useState<HealthRecord | null>(null);
  const { run } = useAction();
  const load = useCallback(async () => {
    const x = await run("record", () => sb<HealthRecord>(`health/students/${id}`));
    if (x) setR(x);
  }, [id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!r) return <Loading />;
  return (
    <div className="space-y-4">
      <Card className="space-y-2">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <h2 className="text-xl font-bold">
            {r.name} <span className="text-ink-muted text-sm font-normal">{r.classLabel}</span>
          </h2>
          <Btn size="sm" variant="ghost" onClick={onClose}>
            Another child
          </Btn>
        </div>
        <p className="text-ink-muted text-sm">
          {[
            r.dateOfBirth ? `Born ${day(r.dateOfBirth)}` : null,
            r.bloodGroup ? `Blood group ${r.bloodGroup}` : null,
          ]
            .filter(Boolean)
            .join(" · ")}
        </p>
        {(r.profile.allergies || r.officeAlert) && (
          <p role="alert" className="rounded-xl bg-red-50 p-3 text-sm font-semibold text-red-800">
            {[
              r.profile.allergies ? `Allergies: ${r.profile.allergies}` : null,
              r.officeAlert ? `Office note: ${r.officeAlert}` : null,
            ]
              .filter(Boolean)
              .join(" · ")}
          </p>
        )}
        <p className="text-sm">
          {r.guardians.map((g) => `${g.name}${g.phone ? ` ${g.phone}` : ""}`).join(" · ") ||
            "No guardian on record"}
        </p>
      </Card>

      <ProfileForm id={id} profile={r.profile} onSaved={setR} />
      <Medicines r={r} onChanged={load} onSaved={setR} />
      <Checks r={r} onSaved={setR} />
      <Immunisations r={r} onSaved={setR} />

      <Card className="space-y-2">
        <h3 className="font-semibold">Visits</h3>
        {r.visits.length === 0 ? (
          <p className="text-ink-muted text-sm">No visits recorded.</p>
        ) : (
          <ul className="divide-y divide-black/5 text-sm">
            {r.visits.map((v) => (
              <li key={v.id} className="py-2">
                <span className="font-medium">{stamp(v.arrivedAt)}</span> · {v.complaint}
                <span className="text-ink-muted block text-xs">
                  {[
                    v.temperature ? `${v.temperature} °C` : null,
                    v.observations,
                    v.treatment,
                    v.outcome ? OUTCOME_LABEL[v.outcome] : "Still here",
                    v.recordedBy,
                  ]
                    .filter(Boolean)
                    .join(" · ")}
                </span>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}

function ProfileForm({
  id,
  profile,
  onSaved,
}: {
  id: string;
  profile: Profile;
  onSaved: (r: HealthRecord) => void;
}) {
  const [f, setF] = useState<Profile>(profile);
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">What the school should know</h3>
      <div className="grid gap-3 sm:grid-cols-2">
        {(
          [
            ["allergies", "Allergies", 1000],
            ["conditions", "Medical conditions", 1000],
            ["regularMedicines", "Regular medicines taken at home", 1000],
            ["doctor", "Doctor and contact", 200],
            ["emergencyPlan", "What to do in an emergency", 2000],
          ] as const
        ).map(([k, label, max]) => (
          <Field key={k} label={label}>
            <textarea
              className={inputCls}
              rows={2}
              maxLength={max}
              value={f[k] ?? ""}
              onChange={(e) => setF({ ...f, [k]: e.target.value })}
            />
          </Field>
        ))}
      </div>
      <Btn
        variant="primary"
        busy={busy === "profile"}
        onClick={async () => {
          const r = await run(
            "profile",
            () => sb<HealthRecord>(`health/students/${id}`, { method: "PUT", body: f }),
            "Saved",
          );
          if (r) onSaved(r);
        }}
      >
        Save health record
      </Btn>
    </Card>
  );
}

function Medicines({
  r,
  onChanged,
  onSaved,
}: {
  r: HealthRecord;
  onChanged: () => Promise<void>;
  onSaved: (r: HealthRecord) => void;
}) {
  const blank = {
    medicine: "",
    dose: "",
    instructions: "",
    startsOn: todayIst(),
    endsOn: todayIst(),
    maxPerDay: "1",
  };
  const [f, setF] = useState(blank);
  const [adding, setAdding] = useState(false);
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Medicines at school</h3>
      {r.medications.map((m) => (
        <MedicineCard key={m.id} m={m} guardians={r.guardians} onChanged={onChanged} />
      ))}
      {!adding ? (
        <Btn size="sm" onClick={() => setAdding(true)}>
          Ask parents to agree to a medicine
        </Btn>
      ) : (
        <div className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-3">
            {(
              [
                ["medicine", "Medicine", "text"],
                ["dose", "Dose", "text"],
                ["instructions", "When to give it", "text"],
                ["startsOn", "From", "date"],
                ["endsOn", "Until", "date"],
                ["maxPerDay", "Most doses in a day", "number"],
              ] as const
            ).map(([k, label, type]) => (
              <Field key={k} label={label}>
                <input
                  className={inputCls}
                  type={type}
                  value={f[k]}
                  onChange={(e) => setF({ ...f, [k]: e.target.value })}
                />
              </Field>
            ))}
          </div>
          <div className="flex gap-2">
            <Btn
              size="sm"
              variant="primary"
              busy={busy === "medicine"}
              disabled={!f.medicine.trim() || !f.dose.trim() || !f.instructions.trim()}
              onClick={async () => {
                const x = await run(
                  "medicine",
                  () =>
                    sb<HealthRecord>(`health/students/${r.studentId}/medicines`, {
                      body: { ...f, maxPerDay: Number(f.maxPerDay || 1) },
                    }),
                  "Sent to the parent portal",
                );
                if (x) {
                  onSaved(x);
                  setF(blank);
                  setAdding(false);
                }
              }}
            >
              Ask for consent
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

function Checks({ r, onSaved }: { r: HealthRecord; onSaved: (r: HealthRecord) => void }) {
  const blank = {
    checkedOn: todayIst(),
    heightCm: "",
    weightKg: "",
    visionLeft: "",
    visionRight: "",
    dental: "",
    remarks: "",
  };
  const [f, setF] = useState(blank);
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Health checks</h3>
      {r.checks.length > 0 && (
        <ul className="divide-y divide-black/5 text-sm">
          {r.checks.map((c) => (
            <li key={c.id} className="py-2">
              <span className="font-medium">{day(c.checkedOn)}</span>
              <span className="text-ink-muted block text-xs">
                {[
                  c.heightCm ? `${c.heightCm} cm` : null,
                  c.weightKg ? `${c.weightKg} kg` : null,
                  c.bmi ? `BMI ${c.bmi}` : null,
                  c.visionLeft || c.visionRight
                    ? `eyes L ${c.visionLeft ?? "-"} R ${c.visionRight ?? "-"}`
                    : null,
                  c.dental,
                  c.remarks,
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </span>
            </li>
          ))}
        </ul>
      )}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        {(
          [
            ["checkedOn", "Date of check", "date"],
            ["heightCm", "Height (cm)", "number"],
            ["weightKg", "Weight (kg)", "number"],
            ["visionLeft", "Left eye", "text"],
            ["visionRight", "Right eye", "text"],
            ["dental", "Teeth", "text"],
            ["remarks", "Remarks", "text"],
          ] as const
        ).map(([k, label, type]) => (
          <Field key={k} label={label}>
            <input
              className={inputCls}
              type={type}
              value={f[k]}
              onChange={(e) => setF({ ...f, [k]: e.target.value })}
            />
          </Field>
        ))}
      </div>
      <Btn
        size="sm"
        busy={busy === "check"}
        onClick={async () => {
          const x = await run(
            "check",
            () =>
              sb<HealthRecord>(`health/students/${r.studentId}/checks`, {
                body: {
                  ...f,
                  heightCm: f.heightCm ? Number(f.heightCm) : null,
                  weightKg: f.weightKg ? Number(f.weightKg) : null,
                },
              }),
            "Saved",
          );
          if (x) {
            onSaved(x);
            setF(blank);
          }
        }}
      >
        Save check
      </Btn>
    </Card>
  );
}

function Immunisations({ r, onSaved }: { r: HealthRecord; onSaved: (r: HealthRecord) => void }) {
  const [f, setF] = useState({ vaccine: "", givenOn: "", note: "" });
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Immunisations</h3>
      {r.immunisations.length > 0 && (
        <ul className="divide-y divide-black/5 text-sm">
          {r.immunisations.map((i) => (
            <li key={i.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>
                {i.vaccine}
                <span className="text-ink-muted">
                  {" "}
                  · {day(i.givenOn)}
                  {i.note ? ` · ${i.note}` : ""}
                </span>
              </span>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Remove ${i.vaccine}`}
                onClick={async () => {
                  const x = await run(
                    i.id,
                    () => sb<HealthRecord>(`health/immunisations/${i.id}`, { method: "DELETE" }),
                    "Removed",
                  );
                  if (x) onSaved(x);
                }}
              >
                Remove
              </Btn>
            </li>
          ))}
        </ul>
      )}
      <div className="grid gap-3 sm:grid-cols-3">
        {(
          [
            ["vaccine", "Vaccine", "text"],
            ["givenOn", "Given on", "date"],
            ["note", "Note", "text"],
          ] as const
        ).map(([k, label, type]) => (
          <Field key={k} label={label}>
            <input
              className={inputCls}
              type={type}
              value={f[k]}
              onChange={(e) => setF({ ...f, [k]: e.target.value })}
            />
          </Field>
        ))}
      </div>
      <Btn
        size="sm"
        busy={busy === "jab"}
        disabled={!f.vaccine.trim() || !f.givenOn}
        onClick={async () => {
          const x = await run(
            "jab",
            () => sb<HealthRecord>(`health/students/${r.studentId}/immunisations`, { body: f }),
            "Added",
          );
          if (x) {
            onSaved(x);
            setF({ vaccine: "", givenOn: "", note: "" });
          }
        }}
      >
        Add immunisation
      </Btn>
    </Card>
  );
}
