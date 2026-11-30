"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { TYPE_LABEL, type Detail, type Overview } from "./types";

export function StaffForm({
  ov,
  person,
  onSaved,
  onCancel,
}: {
  ov: Overview;
  person?: Detail;
  onSaved: (d: Detail) => void;
  onCancel: () => void;
}) {
  const [f, setF] = useState({
    userId: person?.userId ?? "",
    employeeCode: person?.employeeCode ?? "",
    name: person?.name ?? "",
    designation: person?.designation ?? "",
    department: person?.department ?? "",
    employmentType: person?.employmentType ?? "PERMANENT",
    teaching: person?.teaching ?? false,
    joinDate: person?.joinDate ?? "",
    contractEnds: person?.contractEnds ?? "",
    phone: person?.phone ?? "",
    email: person?.email ?? "",
    dateOfBirth: person?.dateOfBirth ?? "",
    gender: person?.gender ?? "",
    address: person?.address ?? "",
    emergencyContact: person?.emergencyContact ?? "",
  });
  const { busy, run } = useAction();
  const text = (
    key: keyof typeof f,
    label: string,
    max: number,
    type: "text" | "date" | "tel" | "email" = "text",
  ) => (
    <Field label={label}>
      <input
        className={inputCls}
        type={type}
        maxLength={type === "date" ? undefined : max}
        value={f[key] as string}
        onChange={(e) => setF({ ...f, [key]: e.target.value })}
      />
    </Field>
  );
  const logins = [
    ...(person?.userId
      ? [{ userId: person.userId, name: person.name, email: person.login ?? "" }]
      : []),
    ...ov.unlinkedLogins,
  ];

  async function save() {
    const body = Object.fromEntries(Object.entries(f).map(([k, v]) => [k, v === "" ? null : v]));
    const d = await run(
      "save",
      () =>
        person
          ? sb<Detail>(`hr/staff/${person.id}`, { method: "PUT", body })
          : sb<Detail>("hr/staff", { body }),
      "Saved",
    );
    if (d) onSaved(d);
  }

  return (
    <Card className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {text("name", "Full name", 120)}
        {text("designation", "Designation", 80)}
        {text("department", "Department", 80)}
        <Field label="Employment">
          <select
            className={inputCls}
            value={f.employmentType}
            onChange={(e) => setF({ ...f, employmentType: e.target.value })}
          >
            {Object.entries(TYPE_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        {text("joinDate", "Joined on", 10, "date")}
        {text("contractEnds", "Contract ends", 10, "date")}
        {text("phone", "Mobile", 20, "tel")}
        {text("email", "Email", 200, "email")}
        {text("dateOfBirth", "Date of birth", 10, "date")}
        <Field label="Gender">
          <select
            className={inputCls}
            value={f.gender}
            onChange={(e) => setF({ ...f, gender: e.target.value })}
          >
            <option value="">Not recorded</option>
            <option value="FEMALE">Female</option>
            <option value="MALE">Male</option>
            <option value="OTHER">Other</option>
          </select>
        </Field>
        {text("address", "Address", 500)}
        {text("emergencyContact", "Emergency contact", 200)}
        {text("employeeCode", "Employee code (blank = automatic)", 30)}
        <Field label="Studio sign-in" hint="Lets this person check in and apply for leave">
          <select
            className={inputCls}
            value={f.userId}
            onChange={(e) => setF({ ...f, userId: e.target.value })}
          >
            <option value="">No sign-in</option>
            {logins.map((l) => (
              <option key={l.userId} value={l.userId}>
                {l.name} ({l.email})
              </option>
            ))}
          </select>
        </Field>
      </div>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={f.teaching}
          onChange={(e) => setF({ ...f, teaching: e.target.checked })}
        />
        Teaching staff
      </label>
      <div className="flex gap-2">
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={!f.name.trim()}
          onClick={() => void save()}
        >
          {person ? "Save changes" : "Add to staff"}
        </Btn>
        <Btn variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </Card>
  );
}
