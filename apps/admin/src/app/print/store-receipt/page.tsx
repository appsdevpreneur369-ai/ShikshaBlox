"use client";

import { rupees, timeText } from "@/components/forms";
import { PrintSheet } from "@/components/print-sheet";
import { PAYMENT, type Sale } from "../../(studio)/store/types";

export default function Page() {
  return (
    <PrintSheet<{ school: string; sale: Sale }>
      title="Store receipt"
      path={(id) => `store/sales/${id}`}
    >
      {({ school, sale }) => (
        <article className="mx-auto max-w-[360px] border border-gray-800 bg-white p-4 text-sm text-gray-900">
          <p className="text-center text-lg font-bold">{school}</p>
          <p className="text-center">School store receipt</p>
          <p className="mt-2">
            {sale.number} · {timeText(sale.soldAt)}
          </p>
          <p>{sale.customer}</p>
          <table className="mt-2 w-full">
            <tbody>
              {sale.lines.map((l) => (
                <tr key={l.id} className="border-t border-gray-300">
                  <td className="py-1">
                    {l.quantity} × {l.label}
                    {l.returned ? ` (${l.returned} returned)` : ""}
                  </td>
                  <td className="py-1 text-right">{rupees(l.pricePaise * l.quantity)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-2 flex justify-between border-t-2 border-gray-800 pt-1 font-bold">
            <span>Total</span>
            <span>{rupees(sale.totalPaise)}</span>
          </p>
          {sale.returnedPaise > 0 && <p>Returned: {rupees(sale.returnedPaise)}</p>}
          <p>
            {PAYMENT[sale.payment]}
            {sale.reference ? ` · ${sale.reference}` : ""}
          </p>
        </article>
      )}
    </PrintSheet>
  );
}
