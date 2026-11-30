"use client";

import { useState } from "react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { VEHICLE_LABEL, day, type Crew, type Overview, type Vehicle } from "./types";

const DATES = [
  ["fitnessUntil", "Fitness certificate to"],
  ["permitUntil", "Permit to"],
  ["insuranceUntil", "Insurance to"],
  ["pollutionUntil", "Pollution certificate to"],
  ["taxUntil", "Road tax to"],
] as const;

export function Fleet({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const [vehicle, setVehicle] = useState<Vehicle | "new" | null>(null);
  const [crew, setCrew] = useState<Crew | "new" | null>(null);
  return (
    <div className="space-y-6">
      <section aria-labelledby="veh" className="space-y-3">
        <h2 id="veh" className="text-lg font-semibold">
          Vehicles
        </h2>
        {vehicle ? (
          <VehicleForm
            key={vehicle === "new" ? "new" : vehicle.id}
            vehicle={vehicle === "new" ? undefined : vehicle}
            onDone={(o) => {
              if (o) onChange(o);
              setVehicle(null);
            }}
          />
        ) : (
          <Btn variant="primary" onClick={() => setVehicle("new")}>
            Add vehicle
          </Btn>
        )}
        <ul className="space-y-2">
          {ov.vehicles.map((v) => (
            <li key={v.id}>
              <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
                <span className="min-w-44 flex-1">
                  <span className="font-semibold">
                    {v.registration}
                    {v.name ? ` · ${v.name}` : ""}
                  </span>
                  <span className="text-ink-muted block text-xs">
                    {VEHICLE_LABEL[v.kind]} · {v.capacity} seats
                    {v.insuranceUntil ? ` · insured to ${day(v.insuranceUntil)}` : ""}
                  </span>
                </span>
                {!v.active && <Badge>Not in use</Badge>}
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Edit vehicle ${v.registration}`}
                  onClick={() => setVehicle(v)}
                >
                  Edit
                </Btn>
              </Card>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="crew" className="space-y-3">
        <h2 id="crew" className="text-lg font-semibold">
          Drivers and attendants
        </h2>
        {crew ? (
          <CrewForm
            key={crew === "new" ? "new" : crew.id}
            ov={ov}
            crew={crew === "new" ? undefined : crew}
            onDone={(o) => {
              if (o) onChange(o);
              setCrew(null);
            }}
          />
        ) : (
          <Btn variant="primary" onClick={() => setCrew("new")}>
            Add driver or attendant
          </Btn>
        )}
        <ul className="space-y-2">
          {ov.crew.map((c) => (
            <li key={c.id}>
              <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
                <span className="min-w-44 flex-1">
                  <span className="font-semibold">{c.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {c.kind === "DRIVER" ? "Driver" : "Attendant"} · {c.phone}
                    {c.login ? ` · signs in as ${c.login}` : ""}
                    {c.licenceUntil ? ` · licence to ${day(c.licenceUntil)}` : ""}
                    {c.policeCheckedUntil
                      ? ` · police check to ${day(c.policeCheckedUntil)}`
                      : " · no police check"}
                  </span>
                </span>
                {!c.active && <Badge>Not working</Badge>}
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Edit ${c.name}`}
                  onClick={() => setCrew(c)}
                >
                  Edit
                </Btn>
              </Card>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

function VehicleForm({ vehicle, onDone }: { vehicle?: Vehicle; onDone: (o?: Overview) => void }) {
  const [f, setF] = useState({
    registration: vehicle?.registration ?? "",
    name: vehicle?.name ?? "",
    kind: vehicle?.kind ?? "BUS",
    capacity: String(vehicle?.capacity ?? ""),
    contractor: vehicle?.contractor ?? "",
    fitnessUntil: vehicle?.fitnessUntil ?? "",
    permitUntil: vehicle?.permitUntil ?? "",
    insuranceUntil: vehicle?.insuranceUntil ?? "",
    pollutionUntil: vehicle?.pollutionUntil ?? "",
    taxUntil: vehicle?.taxUntil ?? "",
    trackingUrl: vehicle?.trackingUrl ?? "",
    active: vehicle?.active ?? true,
  });
  const { busy, run } = useAction();
  const input = (k: Exclude<keyof typeof f, "active">, label: string, type = "text") => (
    <Field key={k} label={label}>
      <input
        className={inputCls}
        type={type}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <Card className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        {input("registration", "Registration number")}
        {input("name", "Nickname")}
        <Field label="Type">
          <select
            className={inputCls}
            value={f.kind}
            onChange={(e) => setF({ ...f, kind: e.target.value })}
          >
            {Object.entries(VEHICLE_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        {input("capacity", "Seats for children", "number")}
        {input("contractor", "Contractor, if hired")}
        {DATES.map(([k, label]) => input(k, label, "date"))}
      </div>
      <Field
        label="Tracking link from your GPS provider (optional)"
        hint="Parents see it only while a trip of this vehicle is running. ShikshaBlox does not track vehicles itself."
      >
        <input
          className={inputCls}
          placeholder="https://"
          value={f.trackingUrl}
          onChange={(e) => setF({ ...f, trackingUrl: e.target.value })}
        />
      </Field>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={f.active}
          onChange={(e) => setF({ ...f, active: e.target.checked })}
        />
        In use
      </label>
      <div className="flex gap-2">
        <Btn
          variant="primary"
          busy={busy === "vehicle"}
          disabled={!f.registration.trim() || !f.capacity}
          onClick={async () => {
            const body: Record<string, unknown> = { ...f, capacity: Number(f.capacity) };
            for (const [k] of DATES) body[k] = f[k] || null;
            const o = await run(
              "vehicle",
              () =>
                sb<Overview>(vehicle ? `transport/vehicles/${vehicle.id}` : "transport/vehicles", {
                  method: vehicle ? "PUT" : "POST",
                  body,
                }),
              "Vehicle saved",
            );
            if (o) onDone(o);
          }}
        >
          Save vehicle
        </Btn>
        <Btn variant="ghost" onClick={() => onDone()}>
          Cancel
        </Btn>
        {vehicle && (
          <Btn
            variant="danger"
            onClick={async () => {
              const o = await run(
                "delete",
                () => sb<Overview>(`transport/vehicles/${vehicle.id}`, { method: "DELETE" }),
                "Vehicle removed",
              );
              if (o) onDone(o);
            }}
          >
            Remove vehicle
          </Btn>
        )}
      </div>
    </Card>
  );
}

function CrewForm({
  ov,
  crew,
  onDone,
}: {
  ov: Overview;
  crew?: Crew;
  onDone: (o?: Overview) => void;
}) {
  const [f, setF] = useState({
    kind: crew?.kind ?? "DRIVER",
    name: crew?.name ?? "",
    phone: crew?.phone ?? "",
    userId: crew?.userId ?? "",
    licenceNo: crew?.licenceNo ?? "",
    licenceUntil: crew?.licenceUntil ?? "",
    policeCheckedUntil: crew?.policeCheckedUntil ?? "",
    active: crew?.active ?? true,
  });
  const { busy, run } = useAction();
  const input = (
    k: "name" | "phone" | "licenceNo" | "licenceUntil" | "policeCheckedUntil",
    label: string,
    type = "text",
  ) => (
    <Field label={label}>
      <input
        className={inputCls}
        type={type}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <Card className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Works as">
          <select
            className={inputCls}
            value={f.kind}
            onChange={(e) => setF({ ...f, kind: e.target.value as Crew["kind"] })}
          >
            <option value="DRIVER">Driver</option>
            <option value="ATTENDANT">Attendant</option>
          </select>
        </Field>
        {input("name", "Full name")}
        {input("phone", "Mobile number", "tel")}
        <Field label="Studio sign-in (to run trips)">
          <select
            className={inputCls}
            value={f.userId}
            onChange={(e) => setF({ ...f, userId: e.target.value })}
          >
            <option value="">None</option>
            {ov.logins.map((l) => (
              <option key={l.userId} value={l.userId}>
                {l.name}
              </option>
            ))}
          </select>
        </Field>
        {input("licenceNo", "Licence number")}
        {input("licenceUntil", "Licence valid to", "date")}
        {input("policeCheckedUntil", "Police verification valid to", "date")}
      </div>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={f.active}
          onChange={(e) => setF({ ...f, active: e.target.checked })}
        />
        Working
      </label>
      <div className="flex gap-2">
        <Btn
          variant="primary"
          busy={busy === "crew"}
          disabled={!f.name.trim() || !f.phone.trim()}
          onClick={async () => {
            const o = await run(
              "crew",
              () =>
                sb<Overview>(crew ? `transport/crew/${crew.id}` : "transport/crew", {
                  method: crew ? "PUT" : "POST",
                  body: {
                    ...f,
                    userId: f.userId || null,
                    licenceUntil: f.licenceUntil || null,
                    policeCheckedUntil: f.policeCheckedUntil || null,
                  },
                }),
              "Saved",
            );
            if (o) onDone(o);
          }}
        >
          Save person
        </Btn>
        <Btn variant="ghost" onClick={() => onDone()}>
          Cancel
        </Btn>
        {crew && (
          <Btn
            variant="danger"
            onClick={async () => {
              const o = await run(
                "delete",
                () => sb<Overview>(`transport/crew/${crew.id}`, { method: "DELETE" }),
                "Removed",
              );
              if (o) onDone(o);
            }}
          >
            Remove person
          </Btn>
        )}
      </div>
    </Card>
  );
}
