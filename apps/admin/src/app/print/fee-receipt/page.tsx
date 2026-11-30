"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { sb } from "@/lib/studio";
import { MODE_LABEL, day, money, type Receipt } from "../../(studio)/fees/types";

function Sheet() {
  const id = useSearchParams().get("id") ?? "";
  const [r, setR] = useState<Receipt | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setR(await sb<Receipt>(`fees/payments/${id}`));
      } catch (e) {
        setErr((e as Error).message);
      }
    }, 0);
    return () => clearTimeout(t);
  }, [id]);
  if (err)
    return (
      <p role="alert" className="p-8 text-red-700">
        {err}
      </p>
    );
  if (!r) return <p className="p-8 text-gray-600">Preparing the receipt…</p>;
  return (
    <>
      <div className="mx-auto flex max-w-[640px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Receipt {r.receiptNo}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="relative mx-auto max-w-[640px] rounded-lg border border-gray-400 bg-white p-6 text-[13px] leading-relaxed text-gray-900 print:max-w-none print:rounded-none print:border-0">
        {r.status === "CANCELLED" && (
          <p className="mb-3 border-2 border-red-700 p-2 text-center text-lg font-bold text-red-700">
            CANCELLED{r.cancelReason ? `: ${r.cancelReason}` : ""}
          </p>
        )}
        <header className="border-b border-gray-400 pb-2 text-center">
          <h1 className="text-xl font-bold tracking-tight">{r.school}</h1>
          <p className="text-sm font-semibold">Fee receipt</p>
        </header>
        <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-1">
          <div>
            Receipt no. <strong>{r.receiptNo}</strong>
          </div>
          <div className="text-right">
            Date <strong>{day(r.paidOn)}</strong>
          </div>
          <div>
            Student <strong>{r.studentName}</strong>
          </div>
          <div className="text-right">
            {r.admissionNo}
            {r.classLabel ? ` · ${r.classLabel}` : ""}
          </div>
        </dl>
        <table className="mt-3 w-full border-collapse">
          <thead>
            <tr className="border-y border-gray-400 text-left">
              <th scope="col" className="py-1">
                Fee
              </th>
              <th scope="col" className="py-1 text-right">
                Amount
              </th>
            </tr>
          </thead>
          <tbody>
            {r.lines.map((l, i) => (
              <tr key={i} className="border-b border-gray-200">
                <td className="py-1">
                  {l.label} <span className="text-gray-600">({l.head})</span>
                </td>
                <td className="py-1 text-right tabular-nums">{money(l.amountPaise)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr className="border-t border-gray-400 font-bold">
              <td className="py-1">Total received</td>
              <td className="py-1 text-right tabular-nums">{money(r.amountPaise)}</td>
            </tr>
          </tfoot>
        </table>
        <p className="mt-2">
          Paid by {MODE_LABEL[r.mode]}
          {r.reference ? `, reference ${r.reference}` : ""}
          {r.mode === "CHEQUE" ? " (subject to clearance)" : ""}.
          {r.refundedPaise > 0 ? ` Refunded since: ${money(r.refundedPaise)}.` : ""}
        </p>
        {r.note && <p>Note: {r.note}</p>}
        <p>Balance on the account today: {money(r.balanceNowPaise)}</p>
        <div className="mt-8 flex items-end justify-between">
          <p className="text-xs text-gray-600">{r.footer}</p>
          <p className="text-center">
            <span className="block border-t border-gray-500 px-6 pt-1">
              {r.collectedBy ?? "Authorised signatory"}
            </span>
          </p>
        </div>
      </article>
    </>
  );
}

export default function Page() {
  return (
    <Suspense>
      <Sheet />
    </Suspense>
  );
}
