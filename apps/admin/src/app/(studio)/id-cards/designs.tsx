"use client";

import { useEffect, useState } from "react";
import { Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { CardFace } from "./card-face";
import type { Design, IdCard } from "./types";

export function Designs() {
  const [rows, setRows] = useState<Design[] | null>(null);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("designs", () => sb<Design[]>("id-cards/designs")).then((r) => setRows(r ?? [])),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  if (!rows) return <Loading />;
  return (
    <div className="space-y-5">
      {rows.map((d) => (
        <DesignForm key={d.holderType} design={d} />
      ))}
    </div>
  );
}

function sample(d: Design): IdCard {
  const student = d.holderType === "STUDENT";
  return {
    id: "sample",
    holderType: d.holderType,
    holderId: "sample",
    name: student ? "Sample Student" : "Sample Teacher",
    number: student ? "GDS/0001" : "EMP-001",
    group: student ? "Class 5 A" : "Teacher",
    serial: "ID-000000",
    code: "",
    status: "ACTIVE",
    issuedOn: "2026-04-01",
    validUntil: d.validUntil,
    feePaise: 0,
    feeStatus: "NONE",
    birthDate: "2016-06-15",
    bloodGroup: "O+",
    phone: "+91 90000 00000",
    verifyUrl: "",
  };
}

function DesignForm({ design }: { design: Design }) {
  const [f, setF] = useState({
    ...design,
    replacement: String(design.replacementPaise / 100),
  });
  const { busy, run } = useAction();
  const who = design.holderType === "STUDENT" ? "Student" : "Staff";
  const preview: Design = { ...f, replacementPaise: 0 };
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">{who} card</h2>
      <div className="flex flex-wrap items-start gap-5">
        <div className="min-w-64 flex-1 space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label={`${who} card heading`}>
              <input
                className={inputCls}
                maxLength={60}
                value={f.heading}
                onChange={(e) => setF({ ...f, heading: e.target.value })}
              />
            </Field>
            <Field label={`${who} card shape`}>
              <select
                className={inputCls}
                value={f.layout}
                onChange={(e) => setF({ ...f, layout: e.target.value as Design["layout"] })}
              >
                <option value="PORTRAIT">Upright</option>
                <option value="LANDSCAPE">Sideways</option>
              </select>
            </Field>
            <Field label={`${who} card colour`}>
              <input
                className={`${inputCls} h-11`}
                type="color"
                value={f.accent}
                onChange={(e) => setF({ ...f, accent: e.target.value })}
              />
            </Field>
            <Field label={`${who} cards valid until`}>
              <input
                className={inputCls}
                type="date"
                value={f.validUntil ?? ""}
                onChange={(e) => setF({ ...f, validUntil: e.target.value || null })}
              />
            </Field>
            <Field label={`${who} card signatory`}>
              <input
                className={inputCls}
                maxLength={60}
                value={f.signatory ?? ""}
                onChange={(e) => setF({ ...f, signatory: e.target.value })}
              />
            </Field>
            <Field label={`${who} replacement charge (₹)`}>
              <input
                className={inputCls}
                type="number"
                min={0}
                value={f.replacement}
                onChange={(e) => setF({ ...f, replacement: e.target.value })}
              />
            </Field>
          </div>
          <Field label={`${who} card footer`}>
            <input
              className={inputCls}
              maxLength={200}
              value={f.footer ?? ""}
              onChange={(e) => setF({ ...f, footer: e.target.value })}
            />
          </Field>
          <div className="flex flex-wrap gap-4 text-sm">
            {(
              [
                ["showBirthDate", "Date of birth"],
                ["showBloodGroup", "Blood group"],
                ["showPhone", "Phone number"],
              ] as const
            ).map(([k, label]) => (
              <label key={k} className="flex items-center gap-2">
                <input
                  type="checkbox"
                  className="size-5"
                  checked={f[k]}
                  onChange={(e) => setF({ ...f, [k]: e.target.checked })}
                />
                {label}
              </label>
            ))}
          </div>
          <Btn
            variant="primary"
            busy={busy === "save"}
            aria-label={`Save ${who.toLowerCase()} card design`}
            onClick={() =>
              void run(
                "save",
                () =>
                  sb<Design>(`id-cards/designs/${design.holderType}`, {
                    method: "PUT",
                    body: {
                      ...f,
                      replacementPaise: Math.round(Number(f.replacement || 0) * 100),
                    },
                  }),
                "Saved",
              )
            }
          >
            Save design
          </Btn>
        </div>
        <div className="max-w-full overflow-x-auto">
          <CardFace card={sample(preview)} design={preview} school="Your school" />
        </div>
      </div>
    </Card>
  );
}
