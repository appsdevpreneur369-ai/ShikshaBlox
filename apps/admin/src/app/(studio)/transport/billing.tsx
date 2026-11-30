"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { DIRECTION_LABEL, money, todayIst } from "./types";

type Line = {
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  route: string;
  stop: string;
  direction: "BOTH" | "PICKUP" | "DROP";
  amountPaise: number;
  raised: boolean;
};
type Bill = { period: string; lines: Line[]; pendingPaise: number; pending: number };

export function Billing({ routes }: { routes: { id: string; code: string; name: string }[] }) {
  const [heads, setHeads] = useState<{ id: string; name: string }[]>([]);
  const [f, setF] = useState({ period: "", headId: "", dueDate: todayIst(), routeId: "" });
  const [bill, setBill] = useState<Bill | null>(null);
  const [failed, setFailed] = useState<string[]>([]);
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("heads", () => sb<{ id: string; name: string }[]>("transport/billing/heads")).then(
          (r) => {
            setHeads(r ?? []);
            const transport = r?.find((h) => /transport/i.test(h.name));
            if (transport) setF((x) => ({ ...x, headId: transport.id }));
          },
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);

  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <p className="text-sm">
          Name the period you are charging for, check the list, then raise the charges. Each child
          is charged only once for a period name, so it is safe to run again after adding children.
        </p>
        <div className="grid gap-3 sm:grid-cols-4">
          <Field label="Period">
            <input
              className={inputCls}
              maxLength={40}
              placeholder="Term 3 2026-27"
              value={f.period}
              onChange={(e) => {
                setF({ ...f, period: e.target.value });
                setBill(null);
              }}
            />
          </Field>
          <Field label="Fee head">
            <select
              className={inputCls}
              value={f.headId}
              onChange={(e) => setF({ ...f, headId: e.target.value })}
            >
              <option value="">Choose…</option>
              {heads.map((h) => (
                <option key={h.id} value={h.id}>
                  {h.name}
                </option>
              ))}
            </select>
          </Field>
          {routes.length > 0 && (
            <Field label="Route">
              <select
                className={inputCls}
                value={f.routeId}
                onChange={(e) => {
                  setF({ ...f, routeId: e.target.value });
                  setBill(null);
                }}
              >
                <option value="">All routes</option>
                {routes.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.code} · {r.name}
                  </option>
                ))}
              </select>
            </Field>
          )}
          <Field label="Due date">
            <input
              className={inputCls}
              type="date"
              value={f.dueDate}
              onChange={(e) => setF({ ...f, dueDate: e.target.value })}
            />
          </Field>
        </div>
        <Btn
          busy={busy === "preview"}
          disabled={!f.period.trim()}
          onClick={async () => {
            setFailed([]);
            const query = new URLSearchParams({ period: f.period.trim() });
            if (f.routeId) query.set("routeId", f.routeId);
            const r = await run("preview", () => sb<Bill>(`transport/billing?${query}`));
            if (r) setBill(r);
          }}
        >
          Show the list
        </Btn>
      </Card>
      {failed.length > 0 && (
        <ul className="rounded-xl bg-red-50 p-3 text-sm text-red-800">
          {failed.map((x) => (
            <li key={x}>{x}</li>
          ))}
        </ul>
      )}
      {bill &&
        (bill.lines.length === 0 ? (
          <Empty>No children have a seat.</Empty>
        ) : (
          <>
            <Card className="flex flex-wrap items-center justify-between gap-3">
              <p className="text-sm">
                <strong>{bill.pending}</strong> to be raised, {money(bill.pendingPaise)} in all.
              </p>
              <Btn
                variant="primary"
                busy={busy === "raise"}
                disabled={!bill.pending || !f.headId || !f.dueDate}
                onClick={async () => {
                  const r = await run(
                    "raise",
                    () =>
                      sb<{ charges: number; failed: string[]; billing: Bill }>(
                        "transport/billing",
                        { body: { ...f, routeId: f.routeId || null, period: bill.period } },
                      ),
                    "Charges raised in Fees",
                  );
                  if (r) {
                    setBill(r.billing);
                    setFailed(r.failed);
                  }
                }}
              >
                Raise {bill.pending} charge(s)
              </Btn>
            </Card>
            <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
              {bill.lines.map((l) => (
                <li
                  key={l.studentId}
                  className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 text-sm"
                >
                  <span className="min-w-44 flex-1">
                    <span className="font-medium">{l.studentName}</span>
                    <span className="text-ink-muted block text-xs">
                      {l.classLabel} · route {l.route} · {l.stop} · {DIRECTION_LABEL[l.direction]}
                    </span>
                  </span>
                  <span className="tabular-nums">{money(l.amountPaise)}</span>
                  {l.raised && <Badge tone="green">Raised</Badge>}
                </li>
              ))}
            </ul>
          </>
        ))}
    </div>
  );
}
