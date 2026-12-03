"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { sb } from "@/lib/studio";
import { day, type Invoice } from "../../(studio)/billing/types";

const money = (paise: number) =>
  (paise / 100).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });

function Sheet() {
  const params = useSearchParams();
  const id = params.get("id") ?? "";
  const platform = params.get("scope") === "platform";
  const [inv, setInv] = useState<Invoice | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setInv(
          await sb<Invoice>(
            platform ? `platform/billing/invoices/${id}` : `billing/invoices/${id}`,
          ),
        );
      } catch (e) {
        setErr((e as Error).message);
      }
    }, 0);
    return () => clearTimeout(t);
  }, [id, platform]);
  if (err)
    return (
      <p role="alert" className="p-8 text-red-700">
        {err}
      </p>
    );
  if (!inv) return <p className="p-8 text-gray-600">Preparing the invoice…</p>;
  const s = inv.seller;
  const b = inv.buyer;
  const rate = inv.gstRateBp / 100;
  return (
    <>
      <div className="mx-auto flex max-w-[800px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Tax invoice {inv.invoiceNo}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="mx-auto max-w-[800px] border border-gray-500 bg-white p-6 text-[12.5px] leading-relaxed text-gray-900 print:max-w-none print:border-0 print:p-0">
        {inv.status === "CANCELLED" && (
          <p className="mb-3 border-2 border-red-700 p-2 text-center text-lg font-bold text-red-700">
            CANCELLED{inv.cancelReason ? `: ${inv.cancelReason}` : ""}
          </p>
        )}
        <header className="flex flex-wrap items-start justify-between gap-4 border-b border-gray-500 pb-3">
          <div>
            <h1 className="text-lg font-bold">{s.legalName}</h1>
            {s.tradeName && <p>{s.tradeName}</p>}
            <p className="whitespace-pre-line">{s.address}</p>
            <p>
              State: {s.stateName} ({s.stateCode})
            </p>
            <p>
              GSTIN: <strong>{s.gstin}</strong>
              {s.pan ? ` · PAN: ${s.pan}` : ""}
            </p>
            {(s.email || s.phone) && <p>{[s.email, s.phone].filter(Boolean).join(" · ")}</p>}
          </div>
          <div className="text-right">
            <p className="text-xl font-bold tracking-wide">TAX INVOICE</p>
            <p className="text-xs text-gray-600">Original for recipient</p>
            <p className="mt-2">
              Invoice no. <strong>{inv.invoiceNo}</strong>
            </p>
            <p>
              Date <strong>{day(inv.issuedOn)}</strong>
            </p>
            {inv.dueOn && <p>Due by {day(inv.dueOn)}</p>}
          </div>
        </header>
        <section className="grid grid-cols-2 gap-4 border-b border-gray-500 py-3">
          <div>
            <p className="text-xs font-semibold text-gray-600 uppercase">Bill to</p>
            <p className="font-semibold">{b.legalName}</p>
            <p className="whitespace-pre-line">
              {b.address}
              {b.pincode ? ` ${b.pincode}` : ""}
            </p>
            <p>
              State: {b.stateName} ({b.stateCode})
            </p>
            <p>GSTIN: {b.gstin ?? "Unregistered"}</p>
          </div>
          <div className="text-right">
            <p>
              Place of supply: {inv.placeOfSupplyName} ({inv.placeOfSupply})
            </p>
            <p>Reverse charge: No</p>
            {b.contactName && <p>Attention: {b.contactName}</p>}
          </div>
        </section>
        <table className="mt-3 w-full border-collapse">
          <thead>
            <tr className="border-y border-gray-500 text-left">
              <th scope="col" className="w-8 py-1">
                #
              </th>
              <th scope="col" className="py-1">
                Description of service
              </th>
              <th scope="col" className="py-1">
                SAC
              </th>
              <th scope="col" className="py-1 text-right">
                Taxable value (₹)
              </th>
            </tr>
          </thead>
          <tbody>
            {inv.lines.map((l) => (
              <tr key={l.lineNo} className="border-b border-gray-200 align-top">
                <td className="py-1">{l.lineNo}</td>
                <td className="py-1">{l.description}</td>
                <td className="py-1">{l.sacCode}</td>
                <td className="py-1 text-right tabular-nums">{money(l.taxablePaise)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot className="tabular-nums">
            <tr className="border-t border-gray-500">
              <td colSpan={3} className="py-1 text-right">
                Total taxable value
              </td>
              <td className="py-1 text-right">{money(inv.taxablePaise)}</td>
            </tr>
            {inv.intraState ? (
              <>
                <tr>
                  <td colSpan={3} className="py-0.5 text-right">
                    CGST @ {rate / 2}%
                  </td>
                  <td className="py-0.5 text-right">{money(inv.cgstPaise)}</td>
                </tr>
                <tr>
                  <td colSpan={3} className="py-0.5 text-right">
                    SGST @ {rate / 2}%
                  </td>
                  <td className="py-0.5 text-right">{money(inv.sgstPaise)}</td>
                </tr>
              </>
            ) : (
              <tr>
                <td colSpan={3} className="py-0.5 text-right">
                  IGST @ {rate}%
                </td>
                <td className="py-0.5 text-right">{money(inv.igstPaise)}</td>
              </tr>
            )}
            <tr className="border-y border-gray-500 text-[14px] font-bold">
              <td colSpan={3} className="py-1 text-right">
                Invoice total (₹)
              </td>
              <td className="py-1 text-right">{money(inv.totalPaise)}</td>
            </tr>
          </tfoot>
        </table>
        <p className="mt-2">
          Amount in words: <strong>{inv.totalInWords}</strong>
        </p>
        {inv.notes && <p className="mt-1">Note: {inv.notes}</p>}
        {(s.bankDetails || s.paymentTerms) && (
          <section className="mt-3 border-t border-gray-300 pt-2">
            {s.bankDetails && (
              <p className="whitespace-pre-line">
                <strong>Payment to:</strong> {s.bankDetails}
              </p>
            )}
            {s.paymentTerms && <p>{s.paymentTerms}</p>}
          </section>
        )}
        <div className="mt-10 flex items-end justify-between">
          <p className="text-xs text-gray-600">This is a computer-generated invoice.</p>
          <p className="text-center">
            For {s.legalName}
            <span className="mt-10 block border-t border-gray-500 px-6 pt-1">
              Authorised signatory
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
