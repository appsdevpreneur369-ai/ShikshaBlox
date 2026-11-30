"use client";

import { useCallback, useEffect, useState } from "react";
import { Download, Trash2 } from "lucide-react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { LeaveForm } from "./leave-form";
import { StaffForm } from "./staff-form";
import {
  CHECK_LABEL,
  TYPE_LABEL,
  day,
  range,
  todayIst,
  type Application,
  type Balance,
  type Detail,
  type Overview,
} from "./types";

export function Profile({ id, ov, onGone }: { id: string; ov: Overview; onGone: () => void }) {
  const [d, setD] = useState<Detail | null>(null);
  const [editing, setEditing] = useState(false);
  const [leaving, setLeaving] = useState<{ date: string; reason: string } | null>(null);
  const [confirming, setConfirming] = useState(false);
  const { busy, run } = useAction();
  const has = (f: string) => ov.features.includes(f);
  useEffect(() => {
    const t = setTimeout(
      () => void run("load", () => sb<Detail>(`hr/staff/${id}`)).then((x) => x && setD(x)),
      0,
    );
    return () => clearTimeout(t);
  }, [id, run]);
  const apply = async (key: string, fn: () => Promise<Detail>, ok?: string) => {
    const r = await run(key, fn, ok);
    if (r) setD(r);
    return !!r;
  };
  if (!d) return <Loading />;
  const facts: [string, string | null | undefined][] = [
    ["Employee code", d.employeeCode],
    ["Employment", TYPE_LABEL[d.employmentType]],
    ["Department", d.department],
    ["Joined", d.joinDate && day(d.joinDate)],
    ["Contract ends", d.contractEnds && day(d.contractEnds)],
    ["Mobile", d.phone],
    ["Email", d.email],
    ["Date of birth", d.dateOfBirth && day(d.dateOfBirth)],
    ["Address", d.address],
    ["Emergency contact", d.emergencyContact],
    ["Studio sign-in", d.login ?? "None"],
  ];
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div>
            <h2 className="text-xl font-bold">{d.name}</h2>
            <p className="text-ink-muted text-sm">
              {d.designation ?? "No designation"}
              {d.teaching ? " · Teaching" : ""}
            </p>
          </div>
          {d.status === "EXITED" ? (
            <Badge>
              Left{d.exitDate ? ` ${day(d.exitDate)}` : ""}: {d.exitReason}
            </Badge>
          ) : (
            <Badge tone="green">Working here</Badge>
          )}
        </div>
        <dl className="grid gap-x-4 gap-y-1 text-sm sm:grid-cols-2">
          {facts
            .filter(([, v]) => v)
            .map(([k, v]) => (
              <div key={k}>
                <dt className="text-ink-muted text-xs">{k}</dt>
                <dd className="break-words">{v}</dd>
              </div>
            ))}
        </dl>
        <div className="flex flex-wrap gap-2">
          <Btn size="sm" onClick={() => setEditing((v) => !v)}>
            Edit details
          </Btn>
          {d.status === "ACTIVE" ? (
            <Btn size="sm" onClick={() => setLeaving({ date: todayIst(), reason: "" })}>
              Record that they left
            </Btn>
          ) : (
            <Btn
              size="sm"
              onClick={() =>
                void apply(
                  "rejoin",
                  () => sb<Detail>(`hr/staff/${id}/rejoin`, { method: "POST" }),
                  "Marked as working here",
                )
              }
            >
              They are back
            </Btn>
          )}
          {confirming ? (
            <>
              <Btn
                size="sm"
                variant="danger"
                onClick={async () => {
                  const ok = await run(
                    "delete",
                    async () => {
                      await sb(`hr/staff/${id}`, { method: "DELETE" });
                      return true;
                    },
                    "Record deleted",
                  );
                  setConfirming(false);
                  if (ok) onGone();
                }}
              >
                Yes, delete this record
              </Btn>
              <Btn size="sm" variant="ghost" onClick={() => setConfirming(false)}>
                Keep it
              </Btn>
            </>
          ) : (
            <Btn size="sm" variant="ghost" onClick={() => setConfirming(true)}>
              <Trash2 className="size-4" aria-hidden /> Added by mistake
            </Btn>
          )}
        </div>
        {leaving && (
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Last working day">
              <input
                className={inputCls}
                type="date"
                value={leaving.date}
                onChange={(e) => setLeaving({ ...leaving, date: e.target.value })}
              />
            </Field>
            <Field label="Reason">
              <input
                className={inputCls}
                maxLength={200}
                value={leaving.reason}
                onChange={(e) => setLeaving({ ...leaving, reason: e.target.value })}
              />
            </Field>
            <Btn
              variant="primary"
              disabled={!leaving.date || !leaving.reason.trim()}
              onClick={async () => {
                if (
                  await apply(
                    "exit",
                    () => sb<Detail>(`hr/staff/${id}/exit`, { body: leaving }),
                    "Saved",
                  )
                )
                  setLeaving(null);
              }}
            >
              Save
            </Btn>
          </div>
        )}
      </Card>
      {editing && (
        <StaffForm
          ov={ov}
          person={d}
          onCancel={() => setEditing(false)}
          onSaved={(x) => {
            setD(x);
            setEditing(false);
          }}
        />
      )}
      {has("staff_leave") && <LeaveCard staffId={id} ov={ov} />}
      <Qualifications d={d} apply={apply} />
      {has("verifications") && <Checks d={d} apply={apply} />}
      {has("staff_documents") && (
        <Documents d={d} apply={apply} busy={busy === "upload"} run={run} />
      )}
    </div>
  );
}

type Apply = (key: string, fn: () => Promise<Detail>, ok?: string) => Promise<boolean>;

function Qualifications({ d, apply }: { d: Detail; apply: Apply }) {
  const [f, setF] = useState({ title: "", institution: "", year: "" });
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Qualifications</h3>
      <ul className="space-y-1 text-sm">
        {d.qualifications.map((q) => (
          <li key={q.id} className="flex flex-wrap items-center gap-2">
            <span className="flex-1">
              {q.title}
              {q.institution ? `, ${q.institution}` : ""}
              {q.year ? ` (${q.year})` : ""}
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Remove ${q.title}`}
              onClick={() =>
                void apply("q", () => sb<Detail>(`hr/qualifications/${q.id}`, { method: "DELETE" }))
              }
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          </li>
        ))}
      </ul>
      <div className="grid gap-2 sm:grid-cols-3">
        <Field label="Qualification">
          <input
            className={inputCls}
            maxLength={120}
            value={f.title}
            onChange={(e) => setF({ ...f, title: e.target.value })}
          />
        </Field>
        <Field label="Institution">
          <input
            className={inputCls}
            maxLength={160}
            value={f.institution}
            onChange={(e) => setF({ ...f, institution: e.target.value })}
          />
        </Field>
        <Field label="Year">
          <input
            className={inputCls}
            type="number"
            min={1950}
            max={2100}
            value={f.year}
            onChange={(e) => setF({ ...f, year: e.target.value })}
          />
        </Field>
      </div>
      <Btn
        size="sm"
        disabled={!f.title.trim()}
        onClick={async () => {
          const ok = await apply(
            "q",
            () =>
              sb<Detail>(`hr/staff/${d.id}/qualifications`, {
                body: {
                  title: f.title,
                  institution: f.institution || null,
                  year: f.year ? Number(f.year) : null,
                },
              }),
            "Added",
          );
          if (ok) setF({ title: "", institution: "", year: "" });
        }}
      >
        Add qualification
      </Btn>
    </Card>
  );
}

function Checks({ d, apply }: { d: Detail; apply: Apply }) {
  const [f, setF] = useState({ kind: "POLICE", status: "CLEARED", checkedOn: "", expiresOn: "" });
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Verifications</h3>
      <ul className="space-y-1 text-sm">
        {d.checks.map((c) => (
          <li key={c.id} className="flex flex-wrap items-center gap-2">
            <span className="min-w-[10rem] flex-1">
              {CHECK_LABEL[c.kind]}
              <span className="text-ink-muted block text-xs">
                {c.checkedOn ? `checked ${day(c.checkedOn)}` : "not checked yet"}
                {c.expiresOn ? ` · valid till ${day(c.expiresOn)}` : ""}
                {c.note ? ` · ${c.note}` : ""}
              </span>
            </span>
            <Badge
              tone={
                c.expired || c.status === "CONCERN"
                  ? "red"
                  : c.status === "PENDING"
                    ? "amber"
                    : "green"
              }
            >
              {c.expired ? "expired" : c.status.toLowerCase()}
            </Badge>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Remove ${CHECK_LABEL[c.kind]}`}
              onClick={() =>
                void apply("c", () => sb<Detail>(`hr/checks/${c.id}`, { method: "DELETE" }))
              }
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          </li>
        ))}
      </ul>
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label="Check">
          <select
            className={inputCls}
            value={f.kind}
            onChange={(e) => setF({ ...f, kind: e.target.value })}
          >
            {Object.entries(CHECK_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Result">
          <select
            className={inputCls}
            value={f.status}
            onChange={(e) => setF({ ...f, status: e.target.value })}
          >
            <option value="CLEARED">Cleared</option>
            <option value="PENDING">Pending</option>
            <option value="CONCERN">Concern</option>
          </select>
        </Field>
        <Field label="Checked on">
          <input
            className={inputCls}
            type="date"
            max={todayIst()}
            value={f.checkedOn}
            onChange={(e) => setF({ ...f, checkedOn: e.target.value })}
          />
        </Field>
        <Field label="Valid till">
          <input
            className={inputCls}
            type="date"
            value={f.expiresOn}
            onChange={(e) => setF({ ...f, expiresOn: e.target.value })}
          />
        </Field>
      </div>
      <Btn
        size="sm"
        onClick={() =>
          void apply(
            "c",
            () =>
              sb<Detail>(`hr/staff/${d.id}/checks`, {
                body: {
                  ...f,
                  checkedOn: f.checkedOn || null,
                  expiresOn: f.expiresOn || null,
                },
              }),
            "Recorded",
          )
        }
      >
        Record check
      </Btn>
    </Card>
  );
}

function Documents({
  d,
  apply,
  busy,
  run,
}: {
  d: Detail;
  apply: Apply;
  busy: boolean;
  run: ReturnType<typeof useAction>["run"];
}) {
  const [title, setTitle] = useState("");
  const [file, setFile] = useState<File | null>(null);
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Documents (private)</h3>
      <ul className="space-y-1 text-sm">
        {d.documents.map((x) => (
          <li key={x.id} className="flex flex-wrap items-center gap-2">
            <span className="flex-1">
              {x.title} <span className="text-ink-muted text-xs">{x.filename}</span>
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Download ${x.title}`}
              onClick={async () => {
                const r = await run("dl", () =>
                  sb<{ url: string }>(`hr/documents/${x.id}/download`),
                );
                if (r) window.location.assign(r.url);
              }}
            >
              <Download className="size-4" aria-hidden />
            </Btn>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Delete ${x.title}`}
              onClick={() =>
                void apply("doc", () => sb<Detail>(`hr/documents/${x.id}`, { method: "DELETE" }))
              }
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap items-end gap-2">
        <Field label="Title">
          <input
            className={inputCls}
            maxLength={120}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </Field>
        <Field label="File (PDF, JPG or PNG, up to 10 MB)">
          <input
            className="block text-sm"
            type="file"
            accept="application/pdf,image/jpeg,image/png"
            onChange={(e) => setFile(e.target.files?.[0] ?? null)}
          />
        </Field>
        <Btn
          size="sm"
          busy={busy}
          disabled={!title.trim() || !file}
          onClick={async () => {
            const form = new FormData();
            form.set("title", title);
            form.set("file", file!);
            if (
              await apply(
                "upload",
                () => sb<Detail>(`hr/staff/${d.id}/documents`, { method: "POST", form }),
                "Uploaded",
              )
            ) {
              setTitle("");
              setFile(null);
            }
          }}
        >
          Upload
        </Btn>
      </div>
    </Card>
  );
}

function LeaveCard({ staffId, ov }: { staffId: string; ov: Overview }) {
  const [balances, setBalances] = useState<Balance[]>([]);
  const [apps, setApps] = useState<Application[]>([]);
  const [adj, setAdj] = useState({ typeId: "", days: "", reason: "" });
  const [applying, setApplying] = useState(false);
  const { run } = useAction();
  const load = useCallback(async () => {
    const r = await run("leave", async () => ({
      b: await sb<Balance[]>(`hr/staff/${staffId}/balances`),
      a: await sb<Application[]>(`hr/leave?staffId=${staffId}`),
    }));
    if (r) {
      setBalances(r.b);
      setApps(r.a);
    }
  }, [staffId, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  return (
    <Card className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-semibold">Leave this year</h3>
        <Btn size="sm" onClick={() => setApplying((v) => !v)}>
          Apply on their behalf
        </Btn>
      </div>
      <ul className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
        {balances.map((b) => (
          <li key={b.typeId} className="rounded-xl bg-black/[0.03] px-3 py-2 text-sm">
            <span className="block font-medium">{b.name}</span>
            {b.paid ? `${b.available} left` : "Unpaid"}
            <span className="text-ink-muted block text-xs">
              {b.used} used{b.pending ? ` · ${b.pending} waiting` : ""}
            </span>
          </li>
        ))}
      </ul>
      {applying && (
        <LeaveForm
          types={ov.leaveTypes.filter((t) => t.active)}
          onSubmit={async (body) => {
            const r = await run(
              "apply",
              () => sb(`hr/staff/${staffId}/leave`, { body }),
              "Leave applied",
            );
            if (r !== undefined) {
              setApplying(false);
              await load();
            }
            return r !== undefined;
          }}
        />
      )}
      {apps.length > 0 && (
        <ul className="space-y-1 text-sm">
          {apps.slice(0, 8).map((a) => (
            <li key={a.id} className="flex flex-wrap items-center gap-2">
              <span className="flex-1">
                {a.type} · {range(a.from, a.to)}
                {a.halfDay ? " (half day)" : ""}
              </span>
              <Badge
                tone={a.status === "APPROVED" ? "green" : a.status === "PENDING" ? "amber" : "gray"}
              >
                {a.status.toLowerCase()}
              </Badge>
            </li>
          ))}
        </ul>
      )}
      <div className="flex flex-wrap items-end gap-2">
        <Field label="Adjust balance">
          <select
            className={inputCls}
            value={adj.typeId}
            onChange={(e) => setAdj({ ...adj, typeId: e.target.value })}
          >
            <option value="">Choose…</option>
            {ov.leaveTypes
              .filter((t) => t.paid && t.active)
              .map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
          </select>
        </Field>
        <Field label="Days (+ or −)">
          <input
            className={inputCls}
            type="number"
            step="0.5"
            value={adj.days}
            onChange={(e) => setAdj({ ...adj, days: e.target.value })}
          />
        </Field>
        <Field label="Reason">
          <input
            className={inputCls}
            maxLength={200}
            value={adj.reason}
            onChange={(e) => setAdj({ ...adj, reason: e.target.value })}
          />
        </Field>
        <Btn
          size="sm"
          disabled={!adj.typeId || !Number(adj.days) || !adj.reason.trim()}
          onClick={async () => {
            const r = await run(
              "adjust",
              () =>
                sb<Balance[]>(`hr/staff/${staffId}/adjustments`, {
                  body: { typeId: adj.typeId, days: Number(adj.days), reason: adj.reason },
                }),
              "Balance changed",
            );
            if (r) {
              setBalances(r);
              setAdj({ typeId: "", days: "", reason: "" });
            }
          }}
        >
          Apply change
        </Btn>
      </div>
    </Card>
  );
}
