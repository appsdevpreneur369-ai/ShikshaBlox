"use client";

import { useState } from "react";
import { Btn, Field, inputCls } from "@/components/kit";
import { todayIst } from "./types";

/** The details of an expected visitor. "hosts" is left out when the person is the host. */
export function VisitorForm({
  hosts,
  busy,
  saveLabel,
  onSave,
  onCancel,
}: {
  hosts?: { userId: string; name: string }[];
  busy: boolean;
  saveLabel: string;
  onSave: (body: unknown) => Promise<void>;
  onCancel: () => void;
}) {
  const [f, setF] = useState({
    visitorName: "",
    phone: "",
    company: "",
    purpose: "",
    hostUserId: "",
    hostName: "",
    expectedOn: todayIst(),
    people: "1",
    vehicleNo: "",
  });
  const input = (k: keyof typeof f, label: string, type = "text") => (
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
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        {input("visitorName", "Visitor's name")}
        {input("phone", "Visitor's mobile", "tel")}
        {input("company", "Company or organisation")}
        {input("purpose", "Why are they coming?")}
        {hosts && (
          <>
            <Field label="Meeting (staff)">
              <select
                className={inputCls}
                value={f.hostUserId}
                onChange={(e) => setF({ ...f, hostUserId: e.target.value })}
              >
                <option value="">Someone else</option>
                {hosts.map((h) => (
                  <option key={h.userId} value={h.userId}>
                    {h.name}
                  </option>
                ))}
              </select>
            </Field>
            {!f.hostUserId && input("hostName", "Meeting (name or office)")}
          </>
        )}
        {input("expectedOn", "Day of the visit", "date")}
        {input("people", "How many people", "number")}
        {input("vehicleNo", "Vehicle number")}
      </div>
      <div className="flex gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy}
          disabled={!f.visitorName.trim() || !f.purpose.trim()}
          onClick={() =>
            void onSave({
              ...f,
              hostUserId: f.hostUserId || null,
              people: Number(f.people || 1),
            })
          }
        >
          {saveLabel}
        </Btn>
        <Btn size="sm" variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </div>
  );
}
