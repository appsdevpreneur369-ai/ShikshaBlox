"use client";

import { useState, type FormEvent } from "react";
import { ArrowLeft, Printer } from "lucide-react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { Problem, rupees, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import {
  AccountFields,
  TermFields,
  emptyAccount,
  emptyTerm,
  termBody,
  useStates,
  type AccountValues,
  type TermValues,
} from "./fields";
import { InvoiceForm } from "./invoice-form";
import {
  METHOD_LABEL,
  STATE_LABEL,
  STATE_TONE,
  day,
  newRequestId,
  toPaise,
  todayIso,
  type Invoice,
  type SchoolDetail,
  type Seller,
  type Subscription,
} from "./types";

type Panel =
  | { kind: "none" }
  | { kind: "account" }
  | { kind: "term" }
  | { kind: "change"; sub: Subscription }
  | { kind: "cancelTerm"; sub: Subscription }
  | { kind: "invoice"; sub: Subscription | null }
  | { kind: "pay"; inv: Invoice }
  | { kind: "cancelInvoice"; inv: Invoice }
  | { kind: "voidPayment"; inv: Invoice; paymentId: string };

export function SchoolView({
  id,
  plans,
  seller,
  onBack,
}: {
  id: string;
  plans: { code: string; name: string }[];
  seller: Seller | null;
  onBack: () => void;
}) {
  const { data, error, reload } = useLoad<SchoolDetail>(`platform/billing/schools/${id}`);
  const [panel, setPanel] = useState<Panel>({ kind: "none" });
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const { school, account, subscriptions, invoices } = data;
  const done = () => {
    setPanel({ kind: "none" });
    reload();
  };
  const latest = subscriptions.find((s) => s.status === "ACTIVE");

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <button
            type="button"
            onClick={onBack}
            className="text-ink-muted hover:text-ink mb-2 inline-flex items-center gap-1 text-sm"
          >
            <ArrowLeft className="size-4" aria-hidden /> All schools
          </button>
          <h1 className="text-2xl font-bold tracking-tight">{school.name}</h1>
          <p className="text-ink-muted text-sm">
            {school.slug} · on{" "}
            {plans.find((p) => p.code === school.plan)?.name ?? school.plan ?? "no plan"}
            {school.outstandingPaise > 0 ? ` · ${rupees(school.outstandingPaise)} unpaid` : ""}
          </p>
        </div>
      </div>

      {/* ---------------------------------------------------------------- billing details */}
      <Card>
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg font-semibold">Billing details</h2>
          {panel.kind !== "account" && (
            <Btn size="sm" onClick={() => setPanel({ kind: "account" })}>
              {account ? "Edit" : "Add billing details"}
            </Btn>
          )}
        </div>
        {panel.kind === "account" ? (
          <AccountEditor
            id={id}
            initial={emptyAccount(account)}
            onDone={done}
            onCancel={() => setPanel({ kind: "none" })}
          />
        ) : account ? (
          <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-2">
            <div>
              <dt className="text-ink-muted inline">Bill to: </dt>
              <dd className="inline font-medium">{account.legalName}</dd>
            </div>
            <div>
              <dt className="text-ink-muted inline">GSTIN: </dt>
              <dd className="inline">{account.gstin ?? "Not registered"}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-ink-muted inline">Address: </dt>
              <dd className="inline">
                {account.address}
                {account.pincode ? ` ${account.pincode}` : ""}, {account.stateName}
              </dd>
            </div>
            <div>
              <dt className="text-ink-muted inline">Contact: </dt>
              <dd className="inline">
                {account.contactName}
                {account.contactPhone ? ` · ${account.contactPhone}` : ""}
                {account.contactEmail ? ` · ${account.contactEmail}` : ""}
              </dd>
            </div>
          </dl>
        ) : (
          <p className="text-ink-muted text-sm">None yet. Invoices need them.</p>
        )}
      </Card>

      {/* ---------------------------------------------------------------- terms */}
      <Card>
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg font-semibold">Plan terms</h2>
          <Btn size="sm" onClick={() => setPanel({ kind: "term" })}>
            {subscriptions.length ? "Add renewal" : "Add term"}
          </Btn>
        </div>
        {panel.kind === "term" && (
          <TermEditor
            id={id}
            plans={plans}
            initial={emptyTerm(latest ? nextDay(latest.endsOn) : todayIso(), latest)}
            onDone={done}
            onCancel={() => setPanel({ kind: "none" })}
          />
        )}
        {subscriptions.length === 0 ? (
          <Empty>No terms yet.</Empty>
        ) : (
          <ul className="divide-y divide-black/5">
            {subscriptions.map((s) => (
              <li key={s.id} className="py-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <p className="font-medium">
                      {s.planName} · {day(s.startsOn)} to {day(s.endsOn)}{" "}
                      <Badge tone={STATE_TONE[s.state]}>{STATE_LABEL[s.state]}</Badge>
                    </p>
                    <p className="text-ink-muted text-sm">
                      {rupees(s.pricePaise)} per {s.billingCycle === "MONTHLY" ? "month" : "year"}{" "}
                      excl. GST
                      {s.listPricePaise !== s.pricePaise
                        ? ` (list ${rupees(s.listPricePaise)})`
                        : ""}
                      {s.onboardingFeePaise ? ` · onboarding ${rupees(s.onboardingFeePaise)}` : ""}
                      {s.discountNote ? ` · ${s.discountNote}` : ""}
                      {s.state === "ACTIVE" || s.state === "ENDING_SOON"
                        ? ` · ${s.daysLeft} days left`
                        : ""}
                      {s.cancelReason ? ` · cancelled: ${s.cancelReason}` : ""}
                    </p>
                  </div>
                  {s.status === "ACTIVE" && (
                    <div className="flex flex-wrap gap-2">
                      <Btn
                        size="sm"
                        variant="primary"
                        onClick={() => setPanel({ kind: "invoice", sub: s })}
                      >
                        Invoice
                      </Btn>
                      <Btn size="sm" onClick={() => setPanel({ kind: "change", sub: s })}>
                        Change end date
                      </Btn>
                      <Btn
                        size="sm"
                        variant="danger"
                        onClick={() => setPanel({ kind: "cancelTerm", sub: s })}
                      >
                        Cancel term
                      </Btn>
                    </div>
                  )}
                </div>
                {panel.kind === "change" && panel.sub.id === s.id && (
                  <ChangeEnd sub={s} onDone={done} onCancel={() => setPanel({ kind: "none" })} />
                )}
                {panel.kind === "cancelTerm" && panel.sub.id === s.id && (
                  <ReasonForm
                    label="Why is this term cancelled?"
                    action="Cancel term"
                    path={`platform/billing/subscriptions/${s.id}/cancel`}
                    onDone={done}
                    onCancel={() => setPanel({ kind: "none" })}
                  />
                )}
                {panel.kind === "invoice" && panel.sub?.id === s.id && (
                  <div className="mt-3">
                    <InvoiceForm
                      organizationId={id}
                      subscription={s}
                      account={account}
                      seller={seller}
                      onDone={done}
                      onCancel={() => setPanel({ kind: "none" })}
                    />
                  </div>
                )}
              </li>
            ))}
          </ul>
        )}
      </Card>

      {/* ---------------------------------------------------------------- invoices */}
      <Card>
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg font-semibold">Tax invoices</h2>
          <Btn size="sm" onClick={() => setPanel({ kind: "invoice", sub: null })}>
            Other invoice
          </Btn>
        </div>
        {panel.kind === "invoice" && panel.sub === null && (
          <div className="mb-3">
            <InvoiceForm
              organizationId={id}
              account={account}
              seller={seller}
              onDone={done}
              onCancel={() => setPanel({ kind: "none" })}
            />
          </div>
        )}
        {invoices.length === 0 ? (
          <Empty>No invoices yet.</Empty>
        ) : (
          <ul className="divide-y divide-black/5">
            {invoices.map((inv) => (
              <li key={inv.id} className="py-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <p className="font-medium">
                      {inv.invoiceNo} · {day(inv.issuedOn)} · {rupees(inv.totalPaise)}{" "}
                      {inv.status === "CANCELLED" ? (
                        <Badge tone="gray">Cancelled</Badge>
                      ) : inv.balancePaise === 0 ? (
                        <Badge tone="green">Paid</Badge>
                      ) : inv.receivedPaise > 0 ? (
                        <Badge tone="amber">Part paid</Badge>
                      ) : (
                        <Badge tone="red">Unpaid</Badge>
                      )}
                    </p>
                    <p className="text-ink-muted text-sm">
                      {inv.lines.map((l) => l.description).join("; ")}
                      {inv.cancelReason ? ` · cancelled: ${inv.cancelReason}` : ""}
                    </p>
                    {inv.payments.length > 0 && (
                      <ul className="mt-1 text-sm">
                        {inv.payments.map((p) => (
                          <li
                            key={p.id}
                            className={p.status === "VOID" ? "text-ink-muted line-through" : ""}
                          >
                            {day(p.receivedOn)} · {rupees(p.amountPaise)}
                            {p.tdsPaise ? ` + TDS ${rupees(p.tdsPaise)}` : ""} ·{" "}
                            {METHOD_LABEL[p.method] ?? p.method}
                            {p.reference ? ` · ${p.reference}` : ""}
                            {p.status === "RECEIVED" && (
                              <button
                                type="button"
                                className="text-ink-muted ml-2 underline"
                                onClick={() =>
                                  setPanel({ kind: "voidPayment", inv, paymentId: p.id })
                                }
                              >
                                void
                              </button>
                            )}
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                  <div className="flex flex-wrap gap-2">
                    <a
                      href={`/print/tax-invoice?id=${inv.id}&scope=platform`}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex h-8 items-center gap-1 rounded-full px-3 text-xs font-medium ring-1 ring-black/10 hover:bg-black/5"
                    >
                      <Printer className="size-3.5" aria-hidden /> Print / PDF
                    </a>
                    {inv.status === "ISSUED" && inv.balancePaise > 0 && (
                      <Btn
                        size="sm"
                        variant="primary"
                        onClick={() => setPanel({ kind: "pay", inv })}
                      >
                        Record payment
                      </Btn>
                    )}
                    {inv.status === "ISSUED" && inv.receivedPaise === 0 && (
                      <Btn
                        size="sm"
                        variant="danger"
                        onClick={() => setPanel({ kind: "cancelInvoice", inv })}
                      >
                        Cancel
                      </Btn>
                    )}
                  </div>
                </div>
                {panel.kind === "pay" && panel.inv.id === inv.id && (
                  <PaymentForm
                    inv={inv}
                    onDone={done}
                    onCancel={() => setPanel({ kind: "none" })}
                  />
                )}
                {panel.kind === "cancelInvoice" && panel.inv.id === inv.id && (
                  <ReasonForm
                    label="Why is this invoice cancelled? (The number stays used.)"
                    action="Cancel invoice"
                    path={`platform/billing/invoices/${inv.id}/cancel`}
                    onDone={done}
                    onCancel={() => setPanel({ kind: "none" })}
                  />
                )}
                {panel.kind === "voidPayment" && panel.inv.id === inv.id && (
                  <ReasonForm
                    label="Why is this payment void?"
                    action="Void payment"
                    path={`platform/billing/payments/${panel.paymentId}/void`}
                    onDone={done}
                    onCancel={() => setPanel({ kind: "none" })}
                  />
                )}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}

const nextDay = (iso: string) => {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + 1);
  return d.toISOString().slice(0, 10);
};

function AccountEditor({
  id,
  initial,
  onDone,
  onCancel,
}: {
  id: string;
  initial: AccountValues;
  onDone: () => void;
  onCancel: () => void;
}) {
  const states = useStates();
  const { busy, run } = useAction();
  const [v, setV] = useState(initial);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ok = await run(
      "save",
      () => sb(`platform/billing/schools/${id}/account`, { method: "PUT", body: v }),
      "Billing details saved.",
    );
    if (ok !== undefined) onDone();
  };
  return (
    <form onSubmit={submit} className="space-y-4" aria-label="Billing details">
      <AccountFields v={v} set={(p) => setV({ ...v, ...p })} states={states} />
      <div className="flex gap-2">
        <Btn type="submit" variant="primary" busy={busy === "save"}>
          Save
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}

function TermEditor({
  id,
  plans,
  initial,
  onDone,
  onCancel,
}: {
  id: string;
  plans: { code: string; name: string }[];
  initial: TermValues;
  onDone: () => void;
  onCancel: () => void;
}) {
  const { busy, run } = useAction();
  const [v, setV] = useState(initial);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ok = await run(
      "save",
      () => sb(`platform/billing/schools/${id}/subscriptions`, { body: termBody(v) }),
      "Term added.",
    );
    if (ok !== undefined) onDone();
  };
  return (
    <form
      onSubmit={submit}
      className="mb-4 space-y-4 rounded-xl bg-black/[0.02] p-4"
      aria-label="New term"
    >
      <TermFields v={v} set={(p) => setV({ ...v, ...p })} plans={plans} />
      <div className="flex gap-2">
        <Btn type="submit" variant="primary" busy={busy === "save"}>
          Add term
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}

function ChangeEnd({
  sub,
  onDone,
  onCancel,
}: {
  sub: Subscription;
  onDone: () => void;
  onCancel: () => void;
}) {
  const { busy, run } = useAction();
  const [endsOn, setEndsOn] = useState(sub.endsOn);
  const [notes, setNotes] = useState(sub.notes ?? "");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ok = await run(
      "save",
      () => sb(`platform/billing/subscriptions/${sub.id}/change`, { body: { endsOn, notes } }),
      "Term changed.",
    );
    if (ok !== undefined) onDone();
  };
  return (
    <form
      onSubmit={submit}
      className="mt-3 grid gap-3 rounded-xl bg-black/[0.02] p-3 sm:grid-cols-3"
    >
      <Field label="New end date">
        <input
          type="date"
          className={inputCls}
          value={endsOn}
          min={sub.startsOn}
          onChange={(e) => setEndsOn(e.target.value)}
          required
        />
      </Field>
      <Field label="Notes">
        <input className={inputCls} value={notes} onChange={(e) => setNotes(e.target.value)} />
      </Field>
      <div className="flex items-end gap-2">
        <Btn type="submit" variant="primary" busy={busy === "save"}>
          Save
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}

function ReasonForm({
  label,
  action,
  path,
  onDone,
  onCancel,
}: {
  label: string;
  action: string;
  path: string;
  onDone: () => void;
  onCancel: () => void;
}) {
  const { busy, run } = useAction();
  const [reason, setReason] = useState("");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ok = await run("go", () => sb(path, { body: { reason } }), "Done.");
    if (ok !== undefined) onDone();
  };
  return (
    <form
      onSubmit={submit}
      className="mt-3 flex flex-wrap items-end gap-2 rounded-xl bg-red-50/50 p-3"
    >
      <div className="min-w-64 flex-1">
        <Field label={label}>
          <input
            className={inputCls}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            required
            maxLength={300}
          />
        </Field>
      </div>
      <Btn type="submit" variant="danger" busy={busy === "go"}>
        {action}
      </Btn>
      <Btn onClick={onCancel}>Back</Btn>
    </form>
  );
}

function PaymentForm({
  inv,
  onDone,
  onCancel,
}: {
  inv: Invoice;
  onDone: () => void;
  onCancel: () => void;
}) {
  const { busy, run } = useAction();
  const [requestId] = useState(newRequestId);
  const [receivedOn, setReceivedOn] = useState(todayIso());
  const [amount, setAmount] = useState(String(inv.balancePaise / 100));
  const [tds, setTds] = useState("0");
  const [method, setMethod] = useState("BANK_TRANSFER");
  const [reference, setReference] = useState("");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ok = await run(
      "pay",
      () =>
        sb(`platform/billing/invoices/${inv.id}/payments`, {
          body: {
            requestId,
            receivedOn,
            amountPaise: toPaise(amount),
            tdsPaise: toPaise(tds),
            method,
            reference,
          },
        }),
      "Payment recorded.",
    );
    if (ok !== undefined) onDone();
  };
  return (
    <form
      onSubmit={submit}
      className="mt-3 grid gap-3 rounded-xl bg-emerald-50/50 p-3 sm:grid-cols-3"
    >
      <Field label="Date received">
        <input
          type="date"
          className={inputCls}
          value={receivedOn}
          max={todayIso()}
          onChange={(e) => setReceivedOn(e.target.value)}
          required
        />
      </Field>
      <Field label="Amount received (₹)">
        <input
          type="number"
          min={0.01}
          step="0.01"
          className={inputCls}
          value={amount}
          onChange={(e) => setAmount(e.target.value)}
          required
        />
      </Field>
      <Field
        label="TDS deducted by the school (₹)"
        hint="Counts towards the invoice; claim it in 26AS."
      >
        <input
          type="number"
          min={0}
          step="0.01"
          className={inputCls}
          value={tds}
          onChange={(e) => setTds(e.target.value)}
        />
      </Field>
      <Field label="Method">
        <select className={inputCls} value={method} onChange={(e) => setMethod(e.target.value)}>
          {Object.entries(METHOD_LABEL).map(([k, l]) => (
            <option key={k} value={k}>
              {l}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Reference (UTR, cheque no.)">
        <input
          className={inputCls}
          value={reference}
          onChange={(e) => setReference(e.target.value)}
          maxLength={100}
        />
      </Field>
      <div className="flex items-end gap-2">
        <Btn type="submit" variant="primary" busy={busy === "pay"}>
          Record
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}
