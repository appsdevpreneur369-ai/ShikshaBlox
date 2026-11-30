"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Printer } from "lucide-react";
import { sb } from "@/lib/studio";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import {
  MODE_LABEL,
  day,
  money,
  toPaise,
  todayIst,
  type Can,
  type Ledger,
  type Mode,
  type Overview,
  type Receipt,
  type Student,
} from "./types";

export function Collect({
  ov,
  can,
  studentId,
  onStudent,
}: {
  ov: Overview;
  can: Can;
  studentId: string | null;
  onStudent: (id: string | null) => void;
}) {
  return studentId ? (
    <StudentFees key={studentId} id={studentId} ov={ov} can={can} onBack={() => onStudent(null)} />
  ) : (
    <Search onPick={onStudent} />
  );
}

function Search({ onPick }: { onPick: (id: string) => void }) {
  const [q, setQ] = useState("");
  const [rows, setRows] = useState<Student[] | null>(null);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("search", () => sb<Student[]>(`fees/students?q=${encodeURIComponent(q)}`)).then(
          (r) => setRows(r ?? []),
        ),
      250,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  return (
    <div className="space-y-4">
      <Field label="Find a student">
        <input
          className={inputCls}
          placeholder="Name or admission number"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
      </Field>
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>No student found.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((s) => (
            <li key={s.id}>
              <button
                type="button"
                onClick={() => onPick(s.id)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left hover:bg-black/[0.02]"
              >
                <span>
                  <span className="block font-medium">{s.name}</span>
                  <span className="text-ink-muted text-xs">
                    {s.admissionNo}
                    {s.classLabel ? ` · ${s.classLabel}` : ""}
                  </span>
                </span>
                <span className="text-sm tabular-nums">
                  {s.duePaise > 0 ? `${money(s.duePaise)} due` : "Nothing due"}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function StudentFees({
  id,
  ov,
  can,
  onBack,
}: {
  id: string;
  ov: Overview;
  can: Can;
  onBack: () => void;
}) {
  const [ledger, setLedger] = useState<Ledger | null>(null);
  const [receipts, setReceipts] = useState<Receipt[]>([]);
  const [done, setDone] = useState<Receipt | null>(null);
  const [version, setVersion] = useState(0);
  const { run } = useAction();
  const load = useCallback(async () => {
    const r = await run("load", async () => ({
      l: await sb<Ledger>(`fees/students/${id}`),
      r: await sb<Receipt[]>(`fees/students/${id}/receipts`),
    }));
    if (r) {
      setLedger(r.l);
      setReceipts(r.r);
      setVersion((v) => v + 1);
    }
  }, [id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  return (
    <div className="space-y-4">
      <Btn variant="ghost" size="sm" onClick={onBack}>
        <ArrowLeft className="size-4" aria-hidden /> All students
      </Btn>
      {!ledger ? (
        <Loading />
      ) : (
        <>
          <Card className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="text-lg font-bold">{ledger.name}</h2>
              <p className="text-ink-muted text-sm">
                {ledger.admissionNo}
                {ledger.classLabel ? ` · ${ledger.classLabel}` : ""}
              </p>
            </div>
            <dl className="flex flex-wrap gap-6 text-sm">
              {(
                [
                  ["Due", ledger.duePaise],
                  ["Overdue", ledger.overduePaise],
                  ["Paid", ledger.paidPaise],
                ] as const
              ).map(([k, v]) => (
                <div key={k}>
                  <dt className="text-ink-muted text-xs">{k}</dt>
                  <dd className="font-semibold tabular-nums">{money(v)}</dd>
                </div>
              ))}
            </dl>
          </Card>
          {done && (
            <Card className="flex flex-wrap items-center justify-between gap-3 ring-emerald-600/30">
              <p role="status" className="text-sm font-medium">
                Receipt {done.receiptNo} issued for {money(done.amountPaise)}.
              </p>
              <PrintLink id={done.id} label="Print receipt" />
            </Card>
          )}
          <Charges
            key={version}
            ov={ov}
            can={can}
            ledger={ledger}
            onCollected={async (r) => {
              setDone(r);
              await load();
            }}
            onChanged={load}
          />
          {can.manage && <Extras ov={ov} ledger={ledger} onChanged={load} />}
          <Receipts ov={ov} can={can} receipts={receipts} onChanged={load} />
        </>
      )}
    </div>
  );
}

function PrintLink({ id, label }: { id: string; label: string }) {
  return (
    <a
      href={`/print/fee-receipt?id=${id}`}
      target="_blank"
      rel="noreferrer"
      className="text-ink inline-flex h-8 items-center gap-1.5 rounded-full bg-white px-3 text-xs font-medium ring-1 ring-black/10 hover:bg-black/[0.03]"
    >
      <Printer className="size-4" aria-hidden /> {label}
    </a>
  );
}

function Charges({
  ov,
  can,
  ledger,
  onCollected,
  onChanged,
}: {
  ov: Overview;
  can: Can;
  ledger: Ledger;
  onCollected: (r: Receipt) => Promise<void>;
  onChanged: () => Promise<void>;
}) {
  const open = ledger.charges.filter((c) => c.balancePaise > 0);
  const [picked, setPicked] = useState<string[]>(open.filter((c) => c.overdue).map((c) => c.id));
  const [amount, setAmount] = useState<string | null>(null);
  const [pay, setPay] = useState({
    mode: "CASH" as Mode,
    reference: "",
    paidOn: todayIst(),
    note: "",
    waive: false,
  });
  // One id per form: a repeated submit returns the same receipt instead of taking money twice.
  const [requestId] = useState(() => crypto.randomUUID());
  const [cancelling, setCancelling] = useState<{ id: string; reason: string } | null>(null);
  const { busy, run } = useAction();

  const chosen = open.filter((c) => picked.includes(c.id));
  const late = pay.waive ? 0 : chosen.reduce((s, c) => s + c.lateFeeNowPaise, 0);
  // Unpaid late fees of a chosen fee are collected with it.
  const lateRows = open.filter(
    (c) => c.lateOf && !picked.includes(c.id) && picked.includes(c.lateOf),
  );
  const total =
    chosen.reduce((s, c) => s + c.balancePaise, 0) +
    lateRows.reduce((s, c) => s + c.balancePaise, 0) +
    late;
  const value = amount ?? (total ? String(total / 100) : "");
  const paise = toPaise(value);
  const rows = ledger.charges.filter((c) => !c.cancelled);

  async function collect() {
    const r = await run(
      "collect",
      () =>
        sb<Receipt>("fees/payments", {
          body: {
            studentId: ledger.studentId,
            chargeIds: picked,
            amountPaise: paise,
            mode: pay.mode,
            reference: pay.reference || null,
            paidOn: pay.paidOn,
            note: pay.note || null,
            waiveLateFee: pay.waive,
            requestId,
          },
        }),
      "Receipt issued",
    );
    if (r) await onCollected(r);
  }

  if (rows.length === 0)
    return <Empty>No fees yet. Apply the class fee plan under Fee setup.</Empty>;

  return (
    <>
      <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
        {rows.map((c) => (
          <li key={c.id} className="space-y-2 px-4 py-3">
            <div className="flex items-start gap-3">
              {can.collect && c.balancePaise > 0 ? (
                <input
                  type="checkbox"
                  className="mt-1"
                  aria-label={`Pay ${c.label}`}
                  checked={picked.includes(c.id)}
                  onChange={(e) => {
                    setAmount(null);
                    setPicked(
                      e.target.checked ? [...picked, c.id] : picked.filter((x) => x !== c.id),
                    );
                  }}
                />
              ) : (
                <span className="w-[13px] shrink-0" aria-hidden />
              )}
              <span className="min-w-0 flex-1">
                <span className="block text-sm font-medium break-words">{c.label}</span>
                <span className="text-ink-muted block text-xs">
                  {c.head} · due {day(c.dueDate)} · {money(c.amountPaise)}
                  {c.concessionPaise > 0 ? ` · concession ${money(c.concessionPaise)}` : ""}
                  {c.paidPaise > 0 ? ` · paid ${money(c.paidPaise)}` : ""}
                  {c.lateFeeNowPaise > 0 ? ` · late fee ${money(c.lateFeeNowPaise)}` : ""}
                </span>
              </span>
              <span className="flex shrink-0 flex-col items-end gap-1">
                <span className="text-sm font-semibold tabular-nums">{money(c.balancePaise)}</span>
                {c.balancePaise === 0 ? (
                  <Badge tone="green">Settled</Badge>
                ) : c.overdue ? (
                  <Badge tone="amber">Overdue</Badge>
                ) : (
                  <Badge>Upcoming</Badge>
                )}
                {can.manage && c.paidPaise === 0 && (
                  <Btn
                    size="sm"
                    variant="ghost"
                    aria-label={`Remove ${c.label}`}
                    onClick={() => setCancelling({ id: c.id, reason: "" })}
                  >
                    Remove
                  </Btn>
                )}
              </span>
            </div>
            {cancelling?.id === c.id && (
              <div className="flex flex-wrap items-end gap-2">
                <Field label="Why is this fee removed?">
                  <input
                    className={inputCls}
                    maxLength={200}
                    value={cancelling.reason}
                    onChange={(e) => setCancelling({ id: c.id, reason: e.target.value })}
                  />
                </Field>
                <Btn
                  size="sm"
                  variant="danger"
                  busy={busy === "cancel"}
                  disabled={!cancelling.reason.trim()}
                  onClick={async () => {
                    const r = await run(
                      "cancel",
                      () =>
                        sb(`fees/charges/${c.id}/cancel`, {
                          body: { reason: cancelling.reason },
                        }),
                      "Fee removed",
                    );
                    if (r !== undefined) await onChanged();
                  }}
                >
                  Remove fee
                </Btn>
                <Btn size="sm" variant="ghost" onClick={() => setCancelling(null)}>
                  Keep it
                </Btn>
              </div>
            )}
          </li>
        ))}
      </ul>

      {can.collect && open.length > 0 && (
        <Card className="space-y-3">
          <h3 className="font-semibold">Collect payment</h3>
          {chosen.length === 0 ? (
            <p className="text-ink-muted text-sm">Tick the fees being paid.</p>
          ) : (
            <p className="text-sm">
              {chosen.length} fee(s) selected: <strong>{money(total)}</strong>
              {late > 0 ? ` including late fee ${money(late)}` : ""}
            </p>
          )}
          <div className="grid gap-3 sm:grid-cols-3">
            <Field label="Amount received (₹)" hint="A smaller amount pays the oldest fee first">
              <input
                className={inputCls}
                inputMode="decimal"
                value={value}
                onChange={(e) => setAmount(e.target.value)}
              />
            </Field>
            <Field label="Paid by">
              <select
                className={inputCls}
                value={pay.mode}
                onChange={(e) => setPay({ ...pay, mode: e.target.value as Mode })}
              >
                {Object.entries(MODE_LABEL).map(([k, v]) => (
                  <option key={k} value={k}>
                    {v}
                  </option>
                ))}
              </select>
            </Field>
            <Field label={pay.mode === "CASH" ? "Reference (optional)" : "Cheque / transaction no"}>
              <input
                className={inputCls}
                maxLength={80}
                value={pay.reference}
                onChange={(e) => setPay({ ...pay, reference: e.target.value })}
              />
            </Field>
            <Field label="Date received">
              <input
                className={inputCls}
                type="date"
                max={todayIst()}
                value={pay.paidOn}
                onChange={(e) => setPay({ ...pay, paidOn: e.target.value })}
              />
            </Field>
            <Field label="Note">
              <input
                className={inputCls}
                maxLength={200}
                value={pay.note}
                onChange={(e) => setPay({ ...pay, note: e.target.value })}
              />
            </Field>
          </div>
          {can.manage && ov.features.includes("late_fees") && (
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={pay.waive}
                onChange={(e) => {
                  setAmount(null);
                  setPay({ ...pay, waive: e.target.checked });
                }}
              />
              Do not charge a new late fee this time
            </label>
          )}
          {ledger.upiLink && pay.mode === "UPI" && <UpiQr link={ledger.upiLink} />}
          <Btn
            variant="primary"
            busy={busy === "collect"}
            disabled={
              chosen.length === 0 ||
              !paise ||
              paise > total ||
              (pay.mode !== "CASH" && !pay.reference.trim())
            }
            onClick={() => void collect()}
          >
            Issue receipt{paise ? ` for ${money(paise)}` : ""}
          </Btn>
          {paise !== null && paise > total && chosen.length > 0 && (
            <p role="alert" className="text-sm text-red-700">
              That is more than is due on the selected fees.
            </p>
          )}
        </Card>
      )}
    </>
  );
}

/** The school's UPI QR for the amount now due, for a parent at the counter. */
function UpiQr({ link }: { link: string }) {
  const [src, setSrc] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    void import("qrcode").then(async (q) => {
      const url = await q.toDataURL(link, { margin: 1, width: 200 });
      if (live) setSrc(url);
    });
    return () => {
      live = false;
    };
  }, [link]);
  const amount = new URLSearchParams(link.split("?")[1]).get("am");
  return (
    <div className="flex flex-wrap items-center gap-3">
      {src && (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={src} alt="UPI QR code for the school" className="size-40 rounded-xl" />
      )}
      <p className="text-ink-muted max-w-xs text-xs">
        Scan to pay ₹{amount} to the school&apos;s UPI ID. Issue the receipt only after you see the
        money arrive, and enter the transaction number.
      </p>
    </div>
  );
}

function Extras({
  ov,
  ledger,
  onChanged,
}: {
  ov: Overview;
  ledger: Ledger;
  onChanged: () => Promise<void>;
}) {
  const [adhoc, setAdhoc] = useState({ headId: "", label: "", amount: "", due: todayIst() });
  const [con, setCon] = useState({
    kind: "SIBLING",
    headId: "",
    type: "percent",
    value: "",
    reason: "",
  });
  const { busy, run } = useAction();
  const post = async (key: string, path: string, body: unknown, ok: string) => {
    const r = await run(key, () => sb(path, { body }), ok);
    if (r !== undefined) await onChanged();
    return r !== undefined;
  };
  const heads = ov.heads.filter((h) => h.active);
  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Card className="space-y-3">
        <h3 className="font-semibold">Add a fee</h3>
        {ledger.optionalItems.map((i) => (
          <div key={i.id} className="flex flex-wrap items-center justify-between gap-2 text-sm">
            <span>
              {i.label} · {money(i.amountPaise)}
            </span>
            <Btn
              size="sm"
              onClick={() =>
                void post(
                  "opt",
                  `fees/students/${ledger.studentId}/charges`,
                  { planItemId: i.id },
                  "Fee added",
                )
              }
            >
              Add {i.label}
            </Btn>
          </div>
        ))}
        <div className="grid gap-2 sm:grid-cols-2">
          <Field label="Fee head">
            <select
              className={inputCls}
              value={adhoc.headId}
              onChange={(e) => setAdhoc({ ...adhoc, headId: e.target.value })}
            >
              <option value="">Choose…</option>
              {heads.map((h) => (
                <option key={h.id} value={h.id}>
                  {h.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Description">
            <input
              className={inputCls}
              maxLength={120}
              value={adhoc.label}
              onChange={(e) => setAdhoc({ ...adhoc, label: e.target.value })}
            />
          </Field>
          <Field label="Amount (₹)">
            <input
              className={inputCls}
              inputMode="decimal"
              value={adhoc.amount}
              onChange={(e) => setAdhoc({ ...adhoc, amount: e.target.value })}
            />
          </Field>
          <Field label="Due date">
            <input
              className={inputCls}
              type="date"
              value={adhoc.due}
              onChange={(e) => setAdhoc({ ...adhoc, due: e.target.value })}
            />
          </Field>
        </div>
        <Btn
          busy={busy === "adhoc"}
          disabled={!adhoc.headId || !adhoc.label.trim() || !toPaise(adhoc.amount)}
          onClick={async () => {
            const ok = await post(
              "adhoc",
              `fees/students/${ledger.studentId}/charges`,
              {
                headId: adhoc.headId,
                label: adhoc.label,
                amountPaise: toPaise(adhoc.amount),
                dueDate: adhoc.due,
              },
              "Fee added",
            );
            if (ok) setAdhoc({ ...adhoc, label: "", amount: "" });
          }}
        >
          Add one-off fee
        </Btn>
      </Card>
      {ov.features.includes("concessions") && (
        <Card className="space-y-3">
          <h3 className="font-semibold">Concessions</h3>
          {ledger.concessions.length > 0 && (
            <ul className="space-y-1 text-sm">
              {ledger.concessions.map((c) => (
                <li key={c.id} className="flex flex-wrap items-center gap-2">
                  <span>
                    {c.percent ? `${c.percent}%` : money(c.amountPaise ?? 0)} ·{" "}
                    {c.head ?? "All fees"} · {c.reason}
                  </span>
                  <Badge
                    tone={
                      c.status === "APPROVED" ? "green" : c.status === "PENDING" ? "amber" : "gray"
                    }
                  >
                    {c.status.toLowerCase()}
                  </Badge>
                </li>
              ))}
            </ul>
          )}
          <div className="grid gap-2 sm:grid-cols-2">
            <Field label="Type">
              <select
                className={inputCls}
                value={con.kind}
                onChange={(e) => setCon({ ...con, kind: e.target.value })}
              >
                <option value="SIBLING">Sibling</option>
                <option value="STAFF">Staff child</option>
                <option value="SCHOLARSHIP">Scholarship</option>
                <option value="OTHER">Other</option>
              </select>
            </Field>
            <Field label="On">
              <select
                className={inputCls}
                value={con.headId}
                onChange={(e) => setCon({ ...con, headId: e.target.value })}
              >
                <option value="">All fees</option>
                {heads.map((h) => (
                  <option key={h.id} value={h.id}>
                    {h.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field label="As">
              <select
                className={inputCls}
                value={con.type}
                onChange={(e) => setCon({ ...con, type: e.target.value })}
              >
                <option value="percent">Percentage</option>
                <option value="amount">Fixed amount</option>
              </select>
            </Field>
            <Field label={con.type === "percent" ? "Percent" : "Amount (₹)"}>
              <input
                className={inputCls}
                inputMode="decimal"
                value={con.value}
                onChange={(e) => setCon({ ...con, value: e.target.value })}
              />
            </Field>
          </div>
          <Field label="Reason">
            <input
              className={inputCls}
              maxLength={200}
              value={con.reason}
              onChange={(e) => setCon({ ...con, reason: e.target.value })}
            />
          </Field>
          <Btn
            busy={busy === "con"}
            disabled={!con.reason.trim() || !toPaise(con.value)}
            onClick={async () => {
              const ok = await post(
                "con",
                "fees/concessions",
                {
                  studentId: ledger.studentId,
                  headId: con.headId || null,
                  kind: con.kind,
                  percent: con.type === "percent" ? Number(con.value) : null,
                  amountPaise: con.type === "amount" ? toPaise(con.value) : null,
                  reason: con.reason,
                },
                "Sent for approval",
              );
              if (ok) setCon({ ...con, value: "", reason: "" });
            }}
          >
            Ask for approval
          </Btn>
        </Card>
      )}
    </div>
  );
}

function Receipts({
  ov,
  can,
  receipts,
  onChanged,
}: {
  ov: Overview;
  can: Can;
  receipts: Receipt[];
  onChanged: () => Promise<void>;
}) {
  const [act, setAct] = useState<{ id: string; kind: "cancel" | "refund" } | null>(null);
  const [reason, setReason] = useState("");
  const [amount, setAmount] = useState("");
  const { busy, run } = useAction();
  if (receipts.length === 0) return null;
  const start = (id: string, kind: "cancel" | "refund") => {
    setAct({ id, kind });
    setReason("");
    setAmount("");
  };
  return (
    <Card className="space-y-3">
      <h3 className="font-semibold">Receipts</h3>
      <ul className="divide-y divide-black/5">
        {receipts.map((r) => (
          <li key={r.id} className="space-y-2 py-2.5">
            <div className="flex flex-wrap items-center gap-2">
              <span className="min-w-[12rem] flex-1 text-sm">
                <span className="font-medium">{r.receiptNo}</span> · {money(r.amountPaise)}
                <span className="text-ink-muted block text-xs">
                  {day(r.paidOn)} · {MODE_LABEL[r.mode]}
                  {r.reference ? ` ${r.reference}` : ""}
                  {r.refundedPaise > 0 ? ` · refunded ${money(r.refundedPaise)}` : ""}
                  {r.cancelReason ? ` · ${r.cancelReason}` : ""}
                </span>
              </span>
              {r.status === "CANCELLED" && <Badge tone="red">Cancelled</Badge>}
              <PrintLink id={r.id} label="Print" />
              {r.status === "VALID" && can.manage && (
                <>
                  {ov.features.includes("refunds") && (
                    <Btn size="sm" variant="ghost" onClick={() => start(r.id, "refund")}>
                      Refund
                    </Btn>
                  )}
                  <Btn
                    size="sm"
                    variant="ghost"
                    aria-label={`Cancel receipt ${r.receiptNo}`}
                    onClick={() => start(r.id, "cancel")}
                  >
                    Cancel receipt
                  </Btn>
                </>
              )}
            </div>
            {act?.id === r.id && (
              <div className="flex flex-wrap items-end gap-2">
                {act.kind === "refund" && (
                  <Field label="Refund amount (₹)">
                    <input
                      className={inputCls}
                      inputMode="decimal"
                      value={amount}
                      onChange={(e) => setAmount(e.target.value)}
                    />
                  </Field>
                )}
                <Field label="Reason">
                  <input
                    className={inputCls}
                    maxLength={200}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                  />
                </Field>
                <Btn
                  size="sm"
                  variant={act.kind === "cancel" ? "danger" : "primary"}
                  busy={busy === "act"}
                  disabled={!reason.trim() || (act.kind === "refund" && !toPaise(amount))}
                  onClick={async () => {
                    const done = await run(
                      "act",
                      () =>
                        act.kind === "cancel"
                          ? sb(`fees/payments/${r.id}/cancel`, { body: { reason } })
                          : sb("fees/refunds", {
                              body: { paymentId: r.id, amountPaise: toPaise(amount), reason },
                            }),
                      act.kind === "cancel" ? "Receipt cancelled" : "Refund sent for approval",
                    );
                    if (done !== undefined) {
                      setAct(null);
                      await onChanged();
                    }
                  }}
                >
                  {act.kind === "cancel" ? "Yes, cancel this receipt" : "Ask for refund"}
                </Btn>
                <Btn size="sm" variant="ghost" onClick={() => setAct(null)}>
                  Close
                </Btn>
              </div>
            )}
          </li>
        ))}
      </ul>
    </Card>
  );
}
