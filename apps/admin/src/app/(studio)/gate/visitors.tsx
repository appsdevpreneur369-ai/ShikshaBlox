"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { VisitorForm } from "./visitor-form";
import { ID_LABEL, clock, todayIst, type Gate, type Visit } from "./types";

export function Visitors({ manage }: { manage: boolean }) {
  const [gate, setGate] = useState<Gate | null>(null);
  const [adding, setAdding] = useState(false);
  const [code, setCode] = useState("");
  const [open, setOpen] = useState<Visit | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const g = await run("gate", () => sb<Gate>("gate/visitors"));
    if (g) setGate(g);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!gate) return <Loading />;

  const pass = (v: Visit) => (
    <a
      href={`/print/visitor-pass?id=${v.id}`}
      target="_blank"
      rel="noreferrer"
      aria-label={`Pass of ${v.visitorName}`}
      className="text-primary text-xs font-semibold underline"
    >
      Pass {v.passCode}
    </a>
  );
  const row = (v: Visit, actions: React.ReactNode) => (
    <li key={v.id}>
      <Card className="space-y-2 p-4">
        <div className="text-sm">
          <p className="font-semibold">
            {v.visitorName}
            {v.people > 1 ? ` and ${v.people - 1} more` : ""}
          </p>
          <p className="text-ink-muted text-xs">
            {[
              v.purpose,
              v.host ? `to meet ${v.host}` : null,
              v.company,
              v.vehicleNo,
              v.badgeNo ? `badge ${v.badgeNo}` : null,
              v.checkedInAt ? `in ${clock(v.checkedInAt)}` : null,
              v.checkedOutAt ? `out ${clock(v.checkedOutAt)}` : null,
              v.note,
            ]
              .filter(Boolean)
              .join(" · ")}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3">{actions}</div>
      </Card>
    </li>
  );

  return (
    <div className="space-y-6">
      <Card className="space-y-3">
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Pass code shown by the visitor">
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
            busy={busy === "find"}
            disabled={code.trim().length < 6}
            onClick={async () => {
              const v = await run("find", () =>
                sb<Visit>(`gate/visitors/code/${encodeURIComponent(code.trim())}`),
              );
              if (v) {
                setOpen(v);
                setCode("");
              }
            }}
          >
            Find pass
          </Btn>
          <Btn onClick={() => setAdding(!adding)}>New visitor</Btn>
        </div>
        {adding && (
          <VisitorForm
            hosts={gate.hosts}
            busy={busy === "add"}
            saveLabel="Make pass"
            onCancel={() => setAdding(false)}
            onSave={async (body) => {
              const v = await run("add", () => sb<Visit>("gate/visitors", { body }), "Pass made");
              if (v) {
                setAdding(false);
                // Someone standing at the gate now is shown for letting in straight away.
                if (v.expectedOn === todayIst()) setOpen(v);
                await load();
              }
            }}
          />
        )}
      </Card>

      {open && (
        <Arrival
          key={open.id}
          visit={open}
          manage={manage}
          onDone={async () => {
            setOpen(null);
            await load();
          }}
        />
      )}

      <section aria-labelledby="exp" className="space-y-2">
        <h2 id="exp" className="text-lg font-semibold">
          Expected today
        </h2>
        {gate.expected.length === 0 ? (
          <Empty>Nobody else is expected.</Empty>
        ) : (
          <ul className="space-y-2">
            {gate.expected.map((v) =>
              row(
                v,
                <>
                  <Btn
                    size="sm"
                    variant="primary"
                    aria-label={`Let in ${v.visitorName}`}
                    onClick={() => setOpen(v)}
                  >
                    Let in
                  </Btn>
                  {pass(v)}
                </>,
              ),
            )}
          </ul>
        )}
      </section>
      <section aria-labelledby="in" className="space-y-2">
        <h2 id="in" className="text-lg font-semibold">
          Inside now ({gate.inside.reduce((n, v) => n + v.people, 0)})
        </h2>
        {gate.inside.length === 0 ? (
          <Empty>No visitors are inside.</Empty>
        ) : (
          <ul className="space-y-2">
            {gate.inside.map((v) =>
              row(
                v,
                <Btn
                  size="sm"
                  aria-label={`${v.visitorName} has left`}
                  onClick={async () => {
                    const ok = await run(
                      "out",
                      () => sb(`gate/visitors/${v.id}/check-out`, { method: "POST" }),
                      "Recorded",
                    );
                    if (ok !== undefined) await load();
                  }}
                >
                  Has left
                </Btn>,
              ),
            )}
          </ul>
        )}
      </section>
      {gate.done.length > 0 && (
        <section aria-labelledby="done" className="space-y-2">
          <h2 id="done" className="text-lg font-semibold">
            Earlier today
          </h2>
          <ul className="space-y-2">
            {gate.done.map((v) =>
              row(
                v,
                <Badge tone={v.status === "DENIED" ? "red" : "gray"}>
                  {v.status === "DENIED" ? "Turned away" : "Left"}
                </Badge>,
              ),
            )}
          </ul>
        </section>
      )}
    </div>
  );
}

function Arrival({
  visit,
  manage,
  onDone,
}: {
  visit: Visit;
  manage: boolean;
  onDone: () => Promise<void>;
}) {
  const [f, setF] = useState({
    idSeen: "NONE",
    badgeNo: "",
    vehicleNo: visit.vehicleNo ?? "",
    overrideReason: "",
  });
  const [why, setWhy] = useState("");
  const [blocked, setBlocked] = useState<string | null>(null);
  const { busy, run } = useAction();
  if (visit.status !== "EXPECTED")
    return (
      <Card className="space-y-2">
        <p className="text-sm">
          {visit.visitorName} is already inside (pass {visit.passCode}).
        </p>
        <Btn size="sm" onClick={() => void onDone()}>
          Close
        </Btn>
      </Card>
    );
  return (
    <Card className="space-y-3 ring-2 ring-indigo-300">
      <h2 className="font-semibold">
        Arriving: {visit.visitorName} (pass {visit.passCode})
      </h2>
      <p className="text-ink-muted text-sm">
        {visit.purpose}
        {visit.host ? ` · to meet ${visit.host}` : ""}
      </p>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Identity paper seen" hint="Do not write down its number.">
          <select
            className={inputCls}
            value={f.idSeen}
            onChange={(e) => setF({ ...f, idSeen: e.target.value })}
          >
            {Object.entries(ID_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Badge number">
          <input
            className={inputCls}
            maxLength={20}
            value={f.badgeNo}
            onChange={(e) => setF({ ...f, badgeNo: e.target.value })}
          />
        </Field>
        <Field label="Vehicle">
          <input
            className={inputCls}
            maxLength={20}
            value={f.vehicleNo}
            onChange={(e) => setF({ ...f, vehicleNo: e.target.value })}
          />
        </Field>
      </div>
      {blocked && (
        <p role="alert" className="rounded-xl bg-red-50 p-3 text-sm font-semibold text-red-800">
          {blocked}
        </p>
      )}
      {blocked && manage && (
        <Field label="Why let them in despite the watch list?">
          <input
            className={inputCls}
            maxLength={200}
            value={f.overrideReason}
            onChange={(e) => setF({ ...f, overrideReason: e.target.value })}
          />
        </Field>
      )}
      <div className="flex flex-wrap items-end gap-2">
        <Btn
          variant="success"
          busy={busy === "in"}
          onClick={async () => {
            try {
              await sb(`gate/visitors/${visit.id}/check-in`, {
                body: { ...f, overrideReason: f.overrideReason || null },
              });
              await onDone();
            } catch (e) {
              const message = (e as Error).message;
              if (/watch list/i.test(message)) setBlocked(message);
              else await run("in", () => Promise.reject(e));
            }
          }}
        >
          Let in
        </Btn>
        <input
          aria-label="Why turn them away"
          placeholder="Reason to turn away"
          maxLength={200}
          className={`${inputCls} max-w-xs`}
          value={why}
          onChange={(e) => setWhy(e.target.value)}
        />
        <Btn
          variant="danger"
          disabled={!why.trim()}
          onClick={async () => {
            const ok = await run(
              "deny",
              () => sb(`gate/visitors/${visit.id}/close`, { body: { denied: true, note: why } }),
              "Turned away",
            );
            if (ok !== undefined) await onDone();
          }}
        >
          Turn away
        </Btn>
        <Btn variant="ghost" onClick={() => void onDone()}>
          Close
        </Btn>
      </div>
    </Card>
  );
}
