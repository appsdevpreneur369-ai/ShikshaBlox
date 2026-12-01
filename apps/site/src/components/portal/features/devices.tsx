"use client";

import { useState } from "react";
import { dayLong, Section, useFeature } from "./shared";

type Child = {
  studentId: string;
  name: string;
  loans: {
    id: string;
    tag: string;
    model: string;
    dueOn?: string | null;
    conditionOut: string;
    acceptedBy?: string | null;
  }[];
  personal: { id: string; model: string; status: string }[];
};
type View = { policy?: { version: number; body: string } | null; children: Child[] };
type Act = (action: string, body: Record<string, unknown>) => Promise<boolean>;

const STATUS: Record<string, string> = {
  PENDING: "waiting for the school",
  APPROVED: "allowed",
  BLOCKED: "blocked",
};

export function DevicesFeature() {
  const { data, error, busy, act } = useFeature<View>("devices");
  if (!data) return null;
  return (
    <Section id="devices" title="Devices" error={error}>
      {data.policy && (
        <details className="sb-card p-5 text-sm">
          <summary className="cursor-pointer font-semibold">The school&apos;s device rules</summary>
          <p className="mt-2 whitespace-pre-wrap">{data.policy.body}</p>
        </details>
      )}
      {data.children.map((c) => (
        <div key={c.studentId} className="sb-card grid gap-3 p-5 text-sm">
          <p className="text-base font-bold">{c.name}</p>
          {c.loans.map((l) => (
            <div key={l.id} className="grid gap-1">
              <p>
                School device {l.tag}: {l.model}
                {l.dueOn ? ` · return by ${dayLong(l.dueOn)}` : ""}
              </p>
              <p className="sb-muted">Given with: {l.conditionOut}</p>
              {l.acceptedBy ? (
                <p className="font-medium text-emerald-700">Accepted by {l.acceptedBy}</p>
              ) : (
                <button
                  type="button"
                  disabled={busy}
                  className="sb-btn sb-btn-primary justify-self-start"
                  onClick={() => void act("accept", { studentId: c.studentId, loanId: l.id })}
                >
                  We received it and accept the rules
                </button>
              )}
            </div>
          ))}
          {c.personal.map((p) => (
            <p key={p.id}>
              Own device: {p.model} ({STATUS[p.status]}){" "}
              <button
                type="button"
                disabled={busy}
                className="text-primary font-semibold underline"
                aria-label={`Remove ${p.model}`}
                onClick={() => void act("remove", { studentId: c.studentId, deviceId: p.id })}
              >
                Remove
              </button>
            </p>
          ))}
          {data.policy && <Register child={c} busy={busy} act={act} />}
        </div>
      ))}
    </Section>
  );
}

function Register({ child, busy, act }: { child: Child; busy: boolean; act: Act }) {
  const [model, setModel] = useState("");
  const [kind, setKind] = useState("TABLET");
  const [accept, setAccept] = useState(false);
  return (
    <details>
      <summary className="cursor-pointer font-semibold">
        Register your child&apos;s own device
      </summary>
      <form
        className="mt-3 grid gap-3"
        aria-label={`Own device of ${child.name}`}
        onSubmit={async (e) => {
          e.preventDefault();
          if (await act("register", { studentId: child.studentId, kind, model, accept })) {
            setModel("");
            setAccept(false);
          }
        }}
      >
        <label className="block font-semibold">
          Kind
          <select className="sb-input mt-1" value={kind} onChange={(e) => setKind(e.target.value)}>
            <option value="TABLET">Tablet</option>
            <option value="LAPTOP">Laptop</option>
            <option value="PHONE">Phone</option>
            <option value="OTHER">Other</option>
          </select>
        </label>
        <label className="block font-semibold">
          Make and model
          <input
            className="sb-input mt-1"
            required
            maxLength={120}
            value={model}
            onChange={(e) => setModel(e.target.value)}
          />
        </label>
        <label className="flex items-center gap-2">
          <input
            type="checkbox"
            className="size-5"
            required
            checked={accept}
            onChange={(e) => setAccept(e.target.checked)}
          />
          We accept the device rules
        </label>
        <button type="submit" disabled={busy} className="sb-btn sb-btn-primary justify-self-start">
          Register device
        </button>
      </form>
    </details>
  );
}
