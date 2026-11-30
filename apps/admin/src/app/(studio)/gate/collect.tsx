"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  METHOD_LABEL,
  RELEASE_LABEL,
  clock,
  day,
  type Check,
  type Pupil,
  type Release,
} from "./types";

export function Collect({ manage }: { manage: boolean }) {
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Pupil[]>([]);
  const [check, setCheck] = useState<Check | null>(null);
  const [releases, setReleases] = useState<Release[]>([]);
  const { run } = useAction();
  const load = useCallback(async () => {
    setReleases((await run("releases", () => sb<Release[]>("gate/releases"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("search", () =>
          sb<Pupil[]>(`gate/students?q=${encodeURIComponent(q.trim())}`),
        ).then((r) => setFound(r ?? [])),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  const open = async (id: string) => {
    const c = await run("check", () => sb<Check>(`gate/students/${id}`));
    if (c) setCheck(c);
  };

  return (
    <div className="space-y-4">
      {check ? (
        <Handover
          key={check.student.id}
          check={check}
          manage={manage}
          onChange={setCheck}
          onClose={async () => {
            setCheck(null);
            setQ("");
            await load();
          }}
        />
      ) : (
        <Card className="space-y-3">
          <Field label="Child's name or admission number">
            <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
          </Field>
          {q.trim().length >= 2 && (
            <ul className="divide-y divide-black/5 text-sm">
              {found.map((p) => (
                <li key={p.id}>
                  <button
                    type="button"
                    className="flex w-full flex-wrap items-center justify-between gap-2 py-2.5 text-left hover:bg-black/[0.02]"
                    onClick={() => void open(p.id)}
                  >
                    <span>
                      <span className="font-medium">{p.name}</span>{" "}
                      <span className="text-ink-muted">{p.classLabel}</span>
                    </span>
                    <span className="flex gap-1">
                      {p.custody && <Badge tone="red">Custody restriction</Badge>}
                      {p.left && <Badge>Left today</Badge>}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Card>
      )}

      <section aria-labelledby="col" className="space-y-2">
        <h2 id="col" className="text-lg font-semibold">
          Collections
        </h2>
        {releases.length === 0 ? (
          <Empty>No collections arranged or recorded today.</Empty>
        ) : (
          <ul className="space-y-2">
            {releases.map((r) => (
              <ReleaseRow key={r.id} r={r} manage={manage} onChanged={load} />
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function ReleaseRow({
  r,
  manage,
  onChanged,
}: {
  r: Release;
  manage: boolean;
  onChanged: () => Promise<void>;
}) {
  const [why, setWhy] = useState("");
  const { run } = useAction();
  const act = async (path: string, body: unknown, ok: string) => {
    const x = await run(path, () => sb(path, { method: "POST", body }), ok);
    if (x !== undefined) await onChanged();
  };
  return (
    <li>
      <Card className="space-y-2 p-4 text-sm">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div>
            <p className="font-semibold">
              {r.studentName} <span className="text-ink-muted font-normal">{r.classLabel}</span>
            </p>
            <p className="text-ink-muted text-xs">
              {day(r.neededOn)}
              {r.neededAt ? ` at ${r.neededAt.slice(0, 5)}` : ""} · {r.collectorName}
              {r.collectorRelation ? ` (${r.collectorRelation})` : ""}
              {r.reason ? ` · ${r.reason}` : ""}
              {r.fromParent ? " · asked by a parent" : ""}
              {r.releasedAt
                ? ` · left ${clock(r.releasedAt)}${r.releasedBy ? `, released by ${r.releasedBy}` : ""}`
                : ""}
              {r.method ? ` · ${METHOD_LABEL[r.method]}` : ""}
              {r.passCode && r.status === "APPROVED" ? ` · code ${r.passCode}` : ""}
            </p>
          </div>
          <Badge
            tone={r.status === "RELEASED" ? "green" : r.status === "REQUESTED" ? "amber" : "gray"}
          >
            {RELEASE_LABEL[r.status]}
          </Badge>
        </div>
        {manage && r.status === "REQUESTED" && (
          <div className="flex flex-wrap items-center gap-2">
            <Btn
              size="sm"
              variant="success"
              aria-label={`Approve collection of ${r.studentName}`}
              onClick={() =>
                void act(`gate/collections/${r.id}/decision`, { approve: true }, "Approved")
              }
            >
              Approve
            </Btn>
            <input
              aria-label={`Why refuse collection of ${r.studentName}`}
              placeholder="Reason to refuse"
              maxLength={300}
              className={`${inputCls} max-w-xs`}
              value={why}
              onChange={(e) => setWhy(e.target.value)}
            />
            <Btn
              size="sm"
              variant="danger"
              disabled={!why.trim()}
              onClick={() =>
                void act(
                  `gate/collections/${r.id}/decision`,
                  { approve: false, note: why },
                  "Refused",
                )
              }
            >
              Refuse
            </Btn>
          </div>
        )}
        {manage && r.status === "APPROVED" && (
          <Btn
            size="sm"
            variant="ghost"
            aria-label={`Cancel collection of ${r.studentName}`}
            onClick={() => void act(`gate/collections/${r.id}/cancel`, {}, "Cancelled")}
          >
            Cancel
          </Btn>
        )}
      </Card>
    </li>
  );
}

function Handover({
  check,
  manage,
  onChange,
  onClose,
}: {
  check: Check;
  manage: boolean;
  onChange: (c: Check) => void;
  onClose: () => Promise<void>;
}) {
  const s = check.student;
  const [code, setCode] = useState("");
  const [who, setWho] = useState("");
  const [other, setOther] = useState("");
  const [checked, setChecked] = useState(false);
  const [reason, setReason] = useState("");
  const [add, setAdd] = useState({ name: "", relation: "", phone: "", validUntil: "" });
  const [arrange, setArrange] = useState(false);
  const { busy, run } = useAction();
  const release = async (body: Record<string, unknown>) => {
    const r = await run(
      "release",
      () => sb("gate/releases", { body: { studentId: s.id, reason: reason || null, ...body } }),
      `${s.name} released`,
    );
    if (r !== undefined) await onClose();
  };

  return (
    <div className="space-y-3">
      <Card className="space-y-2">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <h2 className="text-xl font-bold">
            {s.name} <span className="text-ink-muted text-sm font-normal">{s.classLabel}</span>
          </h2>
          <Btn size="sm" variant="ghost" onClick={() => void onClose()}>
            Another child
          </Btn>
        </div>
        {s.left && (
          <p role="alert" className="rounded-xl bg-amber-50 p-3 text-sm font-semibold">
            Already collected today.
          </p>
        )}
        {s.custody && (
          <p role="alert" className="rounded-xl bg-red-50 p-3 text-sm font-semibold text-red-800">
            Custody restriction.{" "}
            {manage ? check.custodyNote : "Do not release this child. Call the office."}
          </p>
        )}
        {check.notAllowed.length > 0 && (
          <p className="text-sm font-medium text-red-700">
            May NOT collect: {check.notAllowed.join(", ")}
          </p>
        )}
        {check.today.map((r) => (
          <p key={r.id} className="text-sm">
            Today: {r.collectorName}, {RELEASE_LABEL[r.status].toLowerCase()}
            {r.neededAt ? ` (${r.neededAt.slice(0, 5)})` : ""}
          </p>
        ))}
      </Card>

      {!s.left && (!s.custody || manage) && (
        <>
          {(s.custody || manage) && (
            <Card>
              <Field
                label={
                  s.custody
                    ? "How was the custody restriction checked?"
                    : "Reason (needed for anyone not on the list)"
                }
              >
                <input
                  className={inputCls}
                  maxLength={300}
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                />
              </Field>
            </Card>
          )}
          <Card className="space-y-2">
            <h3 className="font-semibold">With a pass code</h3>
            <div className="flex flex-wrap items-end gap-2">
              <Field label="Code shown on the parent's phone">
                <input
                  className={`${inputCls} uppercase`}
                  maxLength={8}
                  autoCapitalize="characters"
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                />
              </Field>
              <Btn
                variant="primary"
                disabled={code.trim().length < 6}
                busy={busy === "release"}
                onClick={() => void release({ passCode: code })}
              >
                Release with code
              </Btn>
            </div>
          </Card>
          <Card className="space-y-3">
            <h3 className="font-semibold">Authorised to collect</h3>
            <fieldset className="space-y-2">
              <legend className="sr-only">Who is collecting {s.name}</legend>
              {check.authorised.map((c) => (
                <div key={c.key} className="flex flex-wrap items-center gap-2 text-sm">
                  <label className="flex min-w-52 flex-1 items-center gap-2">
                    <input
                      type="radio"
                      name="collector"
                      checked={who === c.key}
                      onChange={() => {
                        setWho(c.key);
                        setChecked(false);
                      }}
                    />
                    <span>
                      {c.name}
                      <span className="text-ink-muted">
                        {c.relation ? ` · ${c.relation}` : ""}
                        {c.phone ? ` · ${c.phone}` : ""}
                      </span>
                    </span>
                  </label>
                  {manage && c.source === "ADDED" && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Remove ${c.name}`}
                      onClick={async () => {
                        const x = await run(
                          "remove",
                          () => sb<Check>(`gate/collectors/${c.id}`, { method: "DELETE" }),
                          "Removed",
                        );
                        if (x) onChange(x);
                      }}
                    >
                      Remove
                    </Btn>
                  )}
                </div>
              ))}
              {manage && (
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="radio"
                    name="collector"
                    checked={who === "other"}
                    onChange={() => setWho("other")}
                  />
                  Someone else (office decision)
                </label>
              )}
            </fieldset>
            {who === "other" && (
              <Field label="Name of the person collecting">
                <input
                  className={inputCls}
                  maxLength={120}
                  value={other}
                  onChange={(e) => setOther(e.target.value)}
                />
              </Field>
            )}
            {who && who !== "other" && (
              <label className="flex items-start gap-2 text-sm">
                <input
                  type="checkbox"
                  className="mt-0.5 size-5"
                  checked={checked}
                  onChange={(e) => setChecked(e.target.checked)}
                />
                I have checked this person&apos;s identity.
              </label>
            )}
            <Btn
              variant="success"
              busy={busy === "release"}
              disabled={!who || (who === "other" ? !other.trim() || !reason.trim() : !checked)}
              onClick={() =>
                void release(
                  who === "other"
                    ? { otherName: other }
                    : { collectorKey: who, identityChecked: checked },
                )
              }
            >
              Release child
            </Btn>
          </Card>
        </>
      )}

      {manage && (
        <>
          <Card className="space-y-3">
            <h3 className="font-semibold">Authorise another adult</h3>
            <div className="grid gap-3 sm:grid-cols-4">
              {(
                [
                  ["name", "Adult's name", "text"],
                  ["relation", "Relationship to child", "text"],
                  ["phone", "Adult's mobile", "tel"],
                  ["validUntil", "Authorised until", "date"],
                ] as const
              ).map(([k, label, type]) => (
                <Field key={k} label={label}>
                  <input
                    className={inputCls}
                    type={type}
                    value={add[k]}
                    onChange={(e) => setAdd({ ...add, [k]: e.target.value })}
                  />
                </Field>
              ))}
            </div>
            <Btn
              size="sm"
              disabled={!add.name.trim()}
              onClick={async () => {
                const x = await run(
                  "add",
                  () =>
                    sb<Check>(`gate/students/${s.id}/collectors`, {
                      body: { ...add, validUntil: add.validUntil || null },
                    }),
                  "Added",
                );
                if (x) {
                  onChange(x);
                  setAdd({ name: "", relation: "", phone: "", validUntil: "" });
                }
              }}
            >
              Add adult
            </Btn>
          </Card>
          {!arrange ? (
            <Btn onClick={() => setArrange(true)}>Arrange an early collection</Btn>
          ) : (
            <Arrange
              studentId={s.id}
              onDone={async () => {
                setArrange(false);
                await onClose();
              }}
            />
          )}
        </>
      )}
    </div>
  );
}

function Arrange({ studentId, onDone }: { studentId: string; onDone: () => Promise<void> }) {
  const [f, setF] = useState({ collectorName: "", neededAt: "", reason: "" });
  const [made, setMade] = useState<Release | null>(null);
  const { busy, run } = useAction();
  if (made)
    return (
      <Card className="space-y-2">
        <p className="text-sm">
          Arranged. Give this code to the parent: <strong>{made.passCode}</strong>
        </p>
        <Btn size="sm" onClick={() => void onDone()}>
          Done
        </Btn>
      </Card>
    );
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Early collection today</h3>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Who will collect">
          <input
            className={inputCls}
            value={f.collectorName}
            onChange={(e) => setF({ ...f, collectorName: e.target.value })}
          />
        </Field>
        <Field label="Around what time">
          <input
            className={inputCls}
            type="time"
            value={f.neededAt}
            onChange={(e) => setF({ ...f, neededAt: e.target.value })}
          />
        </Field>
        <Field label="Why">
          <input
            className={inputCls}
            value={f.reason}
            onChange={(e) => setF({ ...f, reason: e.target.value })}
          />
        </Field>
      </div>
      <Btn
        variant="primary"
        busy={busy === "arrange"}
        disabled={!f.collectorName.trim()}
        onClick={async () => {
          const r = await run("arrange", () =>
            sb<Release>("gate/collections", {
              body: { studentId, ...f, neededAt: f.neededAt || null },
            }),
          );
          if (r) setMade(r);
        }}
      >
        Arrange and get code
      </Btn>
    </Card>
  );
}
