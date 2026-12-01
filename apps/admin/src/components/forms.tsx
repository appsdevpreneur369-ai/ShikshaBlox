"use client";

import { useCallback, useEffect, useState, type ReactNode } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";

/** Building blocks shared by module screens: loading, tabs, tiles, forms and pickers. */

/** Loads a Studio API path; `path` null means "not yet". */
export function useLoad<T>(path: string | null) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [turn, setTurn] = useState(0);
  useEffect(() => {
    if (!path) return;
    let live = true;
    sb<T>(path).then(
      (d) => {
        if (!live) return;
        setData(d);
        setError(null);
      },
      (e: unknown) => {
        if (live) setError(e instanceof Error ? e.message : "Something went wrong.");
      },
    );
    return () => {
      live = false;
    };
  }, [path, turn]);
  const reload = useCallback(() => setTurn((t) => t + 1), []);
  return { data: path ? data : null, error, reload, setData };
}

export function Tabs<T extends string>({
  tabs,
  value,
  onChange,
}: {
  tabs: [T, string][];
  value: T;
  onChange: (v: T) => void;
}) {
  return (
    <div className="mb-5 flex flex-wrap gap-2">
      {tabs.map(([k, label]) => (
        <button
          key={k}
          type="button"
          aria-pressed={value === k}
          onClick={() => onChange(k)}
          className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition ${value === k ? "bg-primary text-on-primary" : "text-ink-muted hover:text-ink bg-white ring-1 ring-black/10"}`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

export function Tiles({ items }: { items: [string, ReactNode][] }) {
  return (
    <dl className="mb-5 grid grid-cols-2 gap-2 sm:grid-cols-4">
      {items.map(([label, value]) => (
        <Card key={label} className="p-3">
          <dt className="text-ink-muted text-xs">{label}</dt>
          <dd className="text-lg font-bold">{value}</dd>
        </Card>
      ))}
    </dl>
  );
}

export function Problem({ text }: { text: string | null }) {
  return text ? (
    <p role="alert" className="mb-4 text-sm font-medium text-red-700">
      {text}
    </p>
  ) : null;
}

export type FieldDef = {
  name: string;
  label: string;
  type?:
    "text" | "textarea" | "number" | "money" | "date" | "time" | "datetime" | "select" | "checkbox";
  options?: readonly (readonly [string, string])[];
  required?: boolean;
  hint?: string;
  maxLength?: number;
  wide?: boolean;
};

type Raw = string | boolean;
export type Values = Record<string, string | number | boolean | null>;

const toRaw = (f: FieldDef, v: unknown): Raw => {
  if (f.type === "checkbox") return v === true;
  if (v === null || v === undefined) return "";
  if (f.type === "money") return String(Number(v) / 100);
  if (f.type === "datetime") return String(v).slice(0, 16);
  if (f.type === "time") return String(v).slice(0, 5);
  return String(v);
};

/**
 * A form described by its fields. Empty inputs are sent as null, numbers as numbers and money in
 * paise. `onSubmit` returns true to clear the form for the next entry.
 */
export function RecordForm({
  fields,
  initial,
  submit,
  onSubmit,
  onCancel,
  title,
}: {
  fields: FieldDef[];
  initial?: object;
  submit: string;
  onSubmit: (values: Values) => Promise<unknown>;
  onCancel?: () => void;
  title?: string;
}) {
  const start = () => {
    const from = (initial ?? {}) as Record<string, unknown>;
    return Object.fromEntries(fields.map((f) => [f.name, toRaw(f, from[f.name])])) as Record<
      string,
      Raw
    >;
  };
  const [raw, setRaw] = useState<Record<string, Raw>>(start);
  const [busy, setBusy] = useState(false);
  const set = (name: string, v: Raw) => setRaw((r) => ({ ...r, [name]: v }));
  return (
    <Card>
      <form
        className="grid gap-3 sm:grid-cols-2"
        aria-label={title ?? submit}
        onSubmit={async (e) => {
          e.preventDefault();
          const values: Values = {};
          for (const f of fields) {
            const v = raw[f.name] ?? "";
            if (f.type === "checkbox") values[f.name] = v === true;
            else if (v === "") values[f.name] = null;
            else if (f.type === "number") values[f.name] = Number(v);
            else if (f.type === "money") values[f.name] = Math.round(Number(v) * 100);
            else values[f.name] = String(v);
          }
          setBusy(true);
          const done = await onSubmit(values);
          setBusy(false);
          if (done === true) setRaw(start());
        }}
      >
        {title && <h2 className="font-semibold sm:col-span-2">{title}</h2>}
        {fields.map((f) =>
          f.type === "checkbox" ? (
            <label key={f.name} className="flex items-center gap-2 text-sm sm:col-span-2">
              <input
                type="checkbox"
                className="size-5"
                checked={raw[f.name] === true}
                onChange={(e) => set(f.name, e.target.checked)}
              />
              {f.label}
            </label>
          ) : (
            <div key={f.name} className={f.wide || f.type === "textarea" ? "sm:col-span-2" : ""}>
              <Field label={f.label} hint={f.hint}>
                {f.type === "textarea" ? (
                  <textarea
                    className={inputCls}
                    rows={3}
                    required={f.required}
                    maxLength={f.maxLength}
                    value={String(raw[f.name] ?? "")}
                    onChange={(e) => set(f.name, e.target.value)}
                  />
                ) : f.type === "select" ? (
                  <select
                    className={inputCls}
                    required={f.required}
                    value={String(raw[f.name] ?? "")}
                    onChange={(e) => set(f.name, e.target.value)}
                  >
                    <option value="">Choose…</option>
                    {(f.options ?? []).map(([v, label]) => (
                      <option key={v} value={v}>
                        {label}
                      </option>
                    ))}
                  </select>
                ) : (
                  <input
                    className={inputCls}
                    type={
                      f.type === "money"
                        ? "number"
                        : f.type === "datetime"
                          ? "datetime-local"
                          : (f.type ?? "text")
                    }
                    step={f.type === "money" ? "0.01" : undefined}
                    min={f.type === "money" ? 0 : undefined}
                    required={f.required}
                    maxLength={f.maxLength}
                    value={String(raw[f.name] ?? "")}
                    onChange={(e) => set(f.name, e.target.value)}
                  />
                )}
              </Field>
            </div>
          ),
        )}
        <div className="flex flex-wrap gap-2 sm:col-span-2">
          <Btn type="submit" variant="primary" busy={busy}>
            {submit}
          </Btn>
          {onCancel && <Btn onClick={onCancel}>Cancel</Btn>}
        </div>
      </form>
    </Card>
  );
}

export type Pupil = {
  id: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  sectionId?: string | null;
  house?: string | null;
};
export type Option = { id: string; label: string };
export type Colleague = { id: string; name: string; designation?: string | null };

/** Finds a student by name or admission number. */
export function PupilPicker({
  label = "Student",
  onPick,
}: {
  label?: string;
  onPick: (p: Pupil) => void;
}) {
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Pupil[]>([]);
  const { run } = useAction();
  useEffect(() => {
    const term = q.trim();
    const t = setTimeout(() => {
      if (term.length < 2) setFound([]);
      else
        void run("find", () => sb<Pupil[]>(`lookup/students?q=${encodeURIComponent(term)}`)).then(
          (r) => setFound(r ?? []),
        );
    }, 250);
    return () => clearTimeout(t);
  }, [q, run]);
  return (
    <div className="space-y-2">
      <Field label={label}>
        <input
          className={inputCls}
          type="search"
          placeholder="Name or admission number"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
      </Field>
      {found.length > 0 && (
        <ul className="flex flex-wrap gap-2">
          {found.map((p) => (
            <li key={p.id}>
              <Btn
                size="sm"
                onClick={() => {
                  setQ("");
                  setFound([]);
                  onPick(p);
                }}
              >
                {p.name}
                {p.classLabel ? ` · ${p.classLabel}` : ""}
              </Btn>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export const dayText = (iso?: string | null) =>
  iso
    ? new Date(`${iso.slice(0, 10)}T00:00:00`).toLocaleDateString("en-IN", {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : "";

export const timeText = (iso?: string | null) =>
  iso
    ? new Date(iso).toLocaleString("en-IN", {
        day: "numeric",
        month: "short",
        hour: "numeric",
        minute: "2-digit",
        timeZone: "Asia/Kolkata",
      })
    : "";

export const rupees = (paise?: number | null) =>
  `₹${((paise ?? 0) / 100).toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;

export const options = (labels: Record<string, string>) =>
  Object.entries(labels) as [string, string][];
