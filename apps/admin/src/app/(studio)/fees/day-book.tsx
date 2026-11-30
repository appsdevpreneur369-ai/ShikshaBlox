"use client";

import { useEffect, useState } from "react";
import { Download, Printer } from "lucide-react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  MODE_LABEL,
  day,
  money,
  todayIst,
  toPaise,
  type Can,
  type Closing,
  type DayBook,
  type Mode,
  type Overview,
} from "./types";

export function DayBookView({ ov, can }: { ov: Overview; can: Can }) {
  const [from, setFrom] = useState(todayIst());
  const [to, setTo] = useState(todayIst());
  const [book, setBook] = useState<DayBook | null>(null);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("book", () => sb<DayBook>(`fees/day-book?from=${from}&to=${to}`)).then((r) =>
          setBook(r ?? null),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [from, to, run]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <Field label="From">
          <input
            className={inputCls}
            type="date"
            value={from}
            max={to}
            onChange={(e) => e.target.value && setFrom(e.target.value)}
          />
        </Field>
        <Field label="To">
          <input
            className={inputCls}
            type="date"
            value={to}
            min={from}
            max={todayIst()}
            onChange={(e) => e.target.value && setTo(e.target.value)}
          />
        </Field>
        {can.manage && ov.features.includes("accounting_export") && (
          <a
            href={`/api/backend/fees/export.csv?from=${from}&to=${to}`}
            download
            className="text-ink inline-flex h-10 items-center gap-1.5 rounded-full bg-white px-4 text-sm font-medium ring-1 ring-black/10 hover:bg-black/[0.03]"
          >
            <Download className="size-4" aria-hidden /> Accounting export (CSV)
          </a>
        )}
      </div>
      {can.collect && ov.features.includes("cashier_closing") && <CashClosing />}
      {!book ? (
        <Loading />
      ) : (
        <>
          <div className="grid gap-3 sm:grid-cols-3">
            {(
              [
                ["Received", book.collectedPaise],
                ["Refunded", book.refundedPaise],
                ["Net", book.netPaise],
              ] as const
            ).map(([k, v]) => (
              <Card key={k} className="p-4">
                <p className="text-ink-muted text-xs">{k}</p>
                <p className="text-lg font-bold tabular-nums">{money(v)}</p>
              </Card>
            ))}
          </div>
          {book.byMode.length > 0 && (
            <div className="grid gap-4 sm:grid-cols-2">
              {(
                [
                  ["By how it was paid", book.byMode],
                  ["By fee head", book.byHead],
                ] as const
              ).map(([title, list]) => (
                <Card key={title}>
                  <h3 className="mb-2 text-sm font-semibold">{title}</h3>
                  <ul className="space-y-1 text-sm">
                    {list.map((x) => (
                      <li key={x.name} className="flex justify-between gap-3">
                        <span>{MODE_LABEL[x.name as Mode] ?? x.name}</span>
                        <span className="tabular-nums">{money(x.amountPaise)}</span>
                      </li>
                    ))}
                  </ul>
                </Card>
              ))}
            </div>
          )}
          {book.receipts.length === 0 ? (
            <Empty>No receipts in this period.</Empty>
          ) : (
            <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
              {book.receipts.map((r) => (
                <li key={r.id} className="flex flex-wrap items-center gap-3 px-4 py-2.5">
                  <span className="min-w-[12rem] flex-1 text-sm">
                    <span className="font-medium">{r.receiptNo}</span> · {r.studentName}
                    <span className="text-ink-muted block text-xs">
                      {day(r.paidOn)} · {MODE_LABEL[r.mode]}
                      {r.collectedBy ? ` · by ${r.collectedBy}` : ""}
                    </span>
                  </span>
                  {r.status === "CANCELLED" && <Badge tone="red">Cancelled</Badge>}
                  <span
                    className={`text-sm font-semibold tabular-nums ${r.status === "CANCELLED" ? "line-through opacity-60" : ""}`}
                  >
                    {money(r.amountPaise)}
                  </span>
                  <a
                    href={`/print/fee-receipt?id=${r.id}`}
                    target="_blank"
                    rel="noreferrer"
                    aria-label={`Print ${r.receiptNo}`}
                    className="text-ink-muted hover:text-ink"
                  >
                    <Printer className="size-4" aria-hidden />
                  </a>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  );
}

function CashClosing() {
  const [c, setC] = useState<Closing | null>(null);
  const [counted, setCounted] = useState("");
  const [note, setNote] = useState("");
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () => void run("closing", () => sb<Closing>("fees/closing")).then((r) => setC(r ?? null)),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  if (!c) return null;
  const paise = counted.trim() === "0" ? 0 : toPaise(counted);
  return (
    <Card className="space-y-2">
      <h3 className="font-semibold">My cash today</h3>
      <p className="text-sm">
        Received {money(c.cashReceivedPaise)} · refunded {money(c.cashRefundedPaise)} · should be in
        hand <strong>{money(c.expectedPaise)}</strong>
      </p>
      {c.closed ? (
        <p role="status" className="text-sm text-emerald-800">
          Day closed: counted {money(c.countedPaise ?? 0)}
          {c.note ? ` (${c.note})` : ""}.
        </p>
      ) : (
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Cash counted (₹)">
            <input
              className={inputCls}
              inputMode="decimal"
              value={counted}
              onChange={(e) => setCounted(e.target.value)}
            />
          </Field>
          <Field label="Note (needed if it differs)">
            <input
              className={inputCls}
              maxLength={300}
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </Field>
          <Btn
            busy={busy === "close"}
            disabled={paise === null || (paise !== c.expectedPaise && !note.trim())}
            onClick={async () => {
              const r = await run(
                "close",
                () =>
                  sb<Closing>("fees/closing", {
                    body: { date: c.date, countedPaise: paise, note: note || null },
                  }),
                "Day closed",
              );
              if (r) setC(r);
            }}
          >
            Close my day
          </Btn>
        </div>
      )}
    </Card>
  );
}
