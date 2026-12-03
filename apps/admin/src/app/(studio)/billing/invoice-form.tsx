"use client";

import { useEffect, useState, type FormEvent } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { rupees } from "@/components/forms";
import { sb } from "@/lib/studio";
import {
  fromPaise,
  newRequestId,
  toPaise,
  todayIso,
  type Account,
  type DraftLine,
  type Invoice,
  type Seller,
  type Subscription,
} from "./types";

type Row = {
  description: string;
  sacCode: string;
  periodFrom: string;
  periodTo: string;
  amount: string;
  planPeriod: boolean;
};

const toRow = (l: DraftLine): Row => ({
  description: l.description,
  sacCode: l.sacCode ?? "",
  periodFrom: l.periodFrom ?? "",
  periodTo: l.periodTo ?? "",
  amount: fromPaise(l.taxablePaise),
  planPeriod: Boolean(l.planPeriod),
});

/** Issues a GST tax invoice, proposed from the next unbilled period of a term. */
export function InvoiceForm({
  organizationId,
  subscription,
  account,
  seller,
  onDone,
  onCancel,
}: {
  organizationId: string;
  subscription?: Subscription | null;
  account?: Account | null;
  seller: Seller | null;
  onDone: (inv: Invoice) => void;
  onCancel: () => void;
}) {
  const { busy, run } = useAction();
  const [rows, setRows] = useState<Row[]>([]);
  const [message, setMessage] = useState<string | null>(null);
  const [issuedOn, setIssuedOn] = useState(todayIso());
  const [dueOn, setDueOn] = useState("");
  const [notes, setNotes] = useState("");
  const [requestId] = useState(newRequestId);

  useEffect(() => {
    if (!subscription) {
      const t = setTimeout(
        () =>
          setRows([
            {
              description: "",
              sacCode: "",
              periodFrom: "",
              periodTo: "",
              amount: "",
              planPeriod: false,
            },
          ]),
        0,
      );
      return () => clearTimeout(t);
    }
    let live = true;
    sb<{ lines: DraftLine[]; message?: string | null }>(
      `platform/billing/subscriptions/${subscription.id}/draft-invoice`,
    ).then(
      (d) => {
        if (!live) return;
        setRows(d.lines.map(toRow));
        setMessage(d.message ?? null);
      },
      (e: Error) => live && setMessage(e.message),
    );
    return () => {
      live = false;
    };
  }, [subscription]);

  const taxable = rows.reduce((s, r) => s + toPaise(r.amount), 0);
  const rate = seller?.gstRateBp ?? 1800;
  const intra = Boolean(seller?.stateCode && account?.stateCode === seller.stateCode);
  const tax = intra
    ? 2 * Math.round((taxable * rate) / 20000)
    : Math.round((taxable * rate) / 10000);
  const set = (i: number, patch: Partial<Row>) =>
    setRows(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const inv = await run(
      "issue",
      () =>
        sb<Invoice>("platform/billing/invoices", {
          body: {
            requestId,
            organizationId,
            subscriptionId: subscription?.id ?? null,
            issuedOn,
            dueOn: dueOn || null,
            notes,
            lines: rows.map((r) => ({
              description: r.description,
              sacCode: r.sacCode || null,
              periodFrom: r.periodFrom || null,
              periodTo: r.periodTo || null,
              taxablePaise: toPaise(r.amount),
              planPeriod: r.planPeriod,
            })),
          },
        }),
      "Invoice issued.",
    );
    if (inv) onDone(inv);
  };

  const blockers = [
    ...(seller?.missing.length
      ? [`Our billing settings are missing: ${seller.missing.join(", ")}.`]
      : []),
    ...(account ? [] : ["The school has no billing details yet."]),
  ];

  return (
    <Card className="ring-primary/30 ring-2">
      <form onSubmit={submit} className="space-y-4" aria-label="New tax invoice">
        <h3 className="text-lg font-semibold">
          New tax invoice{subscription ? ` for the ${subscription.planName} term` : ""}
        </h3>
        {blockers.length > 0 && (
          <div role="alert" className="rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
            {blockers.map((b) => (
              <p key={b}>{b}</p>
            ))}
          </div>
        )}
        {message && <p className="text-ink-muted text-sm">{message}</p>}
        {rows.map((r, i) => (
          <div key={i} className="grid gap-3 rounded-xl bg-black/[0.02] p-3 sm:grid-cols-6">
            <div className="sm:col-span-6">
              <Field label={`Line ${i + 1}`}>
                <input
                  className={inputCls}
                  value={r.description}
                  onChange={(e) => set(i, { description: e.target.value })}
                  required
                  maxLength={300}
                />
              </Field>
            </div>
            <Field label="SAC">
              <input
                className={inputCls}
                value={r.sacCode}
                placeholder={seller?.sacCode ?? ""}
                onChange={(e) => set(i, { sacCode: e.target.value })}
                inputMode="numeric"
                maxLength={8}
              />
            </Field>
            <Field label="From">
              <input
                type="date"
                className={inputCls}
                value={r.periodFrom}
                onChange={(e) => set(i, { periodFrom: e.target.value })}
              />
            </Field>
            <Field label="To">
              <input
                type="date"
                className={inputCls}
                value={r.periodTo}
                onChange={(e) => set(i, { periodTo: e.target.value })}
              />
            </Field>
            <div className="sm:col-span-2">
              <Field label="Amount (₹, excl. GST)">
                <input
                  type="number"
                  min={0.01}
                  step="0.01"
                  className={inputCls}
                  value={r.amount}
                  onChange={(e) => set(i, { amount: e.target.value })}
                  required
                />
              </Field>
            </div>
            <div className="flex items-end">
              <Btn
                size="sm"
                variant="ghost"
                onClick={() => setRows(rows.filter((_, j) => j !== i))}
                disabled={rows.length === 1}
              >
                Remove
              </Btn>
            </div>
          </div>
        ))}
        <Btn
          size="sm"
          onClick={() =>
            setRows([
              ...rows,
              {
                description: "",
                sacCode: "",
                periodFrom: "",
                periodTo: "",
                amount: "",
                planPeriod: false,
              },
            ])
          }
          disabled={rows.length >= 20}
        >
          Add a line
        </Btn>
        <div className="grid gap-4 sm:grid-cols-3">
          <Field label="Invoice date">
            <input
              type="date"
              className={inputCls}
              value={issuedOn}
              max={todayIso()}
              onChange={(e) => setIssuedOn(e.target.value)}
              required
            />
          </Field>
          <Field label="Due date (optional)">
            <input
              type="date"
              className={inputCls}
              value={dueOn}
              min={issuedOn}
              onChange={(e) => setDueOn(e.target.value)}
            />
          </Field>
          <Field label="Note on the invoice (optional)">
            <input
              className={inputCls}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
              maxLength={500}
            />
          </Field>
        </div>
        <dl className="grid max-w-sm grid-cols-2 gap-1 text-sm">
          <dt>Taxable value</dt>
          <dd className="text-right tabular-nums">{rupees(taxable)}</dd>
          <dt>{intra ? `CGST + SGST (${rate / 200}% each)` : `IGST (${rate / 100}%)`}</dt>
          <dd className="text-right tabular-nums">{rupees(tax)}</dd>
          <dt className="font-semibold">Total</dt>
          <dd className="text-right font-semibold tabular-nums">{rupees(taxable + tax)}</dd>
        </dl>
        <p className="text-ink-muted text-xs">
          An issued invoice cannot be edited or deleted, only cancelled with a reason. Its number is
          the next one in this financial year.
        </p>
        <div className="flex flex-wrap gap-2">
          <Btn
            type="submit"
            variant="primary"
            busy={busy === "issue"}
            disabled={rows.length === 0 || blockers.length > 0}
          >
            Issue invoice
          </Btn>
          <Btn onClick={onCancel}>Cancel</Btn>
        </div>
      </form>
    </Card>
  );
}
