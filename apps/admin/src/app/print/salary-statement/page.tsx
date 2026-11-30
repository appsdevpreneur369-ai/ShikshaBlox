"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { sb } from "@/lib/studio";
import { money, monthName, type Statement } from "../../(studio)/payroll/types";

function Sheet() {
  const params = useSearchParams();
  const year = params.get("year") ?? "";
  const staff = params.get("staff");
  const [s, setS] = useState<Statement | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setS(
          await sb<Statement>(
            staff ? `payroll/years/${year}/staff/${staff}` : `my-pay/years/${year}`,
          ),
        );
      } catch (e) {
        setErr((e as Error).message);
      }
    }, 0);
    return () => clearTimeout(t);
  }, [year, staff]);
  if (err)
    return (
      <p role="alert" className="p-8 text-red-700">
        {err}
      </p>
    );
  if (!s) return <p className="p-8 text-gray-600">Preparing the statement…</p>;
  const t = s.total;
  const columns = ["Gross", "Taxable", "PF", "Prof. tax", "TDS", "Net"];
  const e = s.estimate;
  return (
    <>
      <div className="mx-auto flex max-w-[760px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Financial year {s.financialYear}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="mx-auto max-w-[760px] rounded-lg border border-gray-400 bg-white p-6 text-[13px] leading-relaxed text-gray-900 print:max-w-none print:rounded-none print:border-0">
        <header className="border-b border-gray-400 pb-2 text-center">
          <h1 className="text-xl font-bold tracking-tight">{s.school}</h1>
          <p className="text-sm font-semibold">
            Salary and tax statement, financial year {s.financialYear}
          </p>
          {(s.employerPan || s.employerTan) && (
            <p className="text-xs">
              {s.employerPan ? `PAN ${s.employerPan} ` : ""}
              {s.employerTan ? `TAN ${s.employerTan}` : ""}
            </p>
          )}
        </header>
        <p className="mt-3">
          <strong>{s.name}</strong> · {s.employeeCode}
          {s.pan ? ` · PAN ${s.pan}` : ""}
        </p>
        <p className="mt-2 text-xs text-gray-600 sm:hidden print:hidden">
          Swipe the table to see every column.
        </p>
        <div className="mt-3 overflow-x-auto">
          <table className="w-full min-w-[34rem] border-collapse">
            <thead>
              <tr className="border-y border-gray-400">
                <th scope="col" className="py-1 text-left">
                  Month
                </th>
                {columns.map((c) => (
                  <th key={c} scope="col" className="py-1 text-right">
                    {c}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {s.months.map((m) => (
                <tr key={m.month} className="border-b border-gray-200">
                  <th scope="row" className="py-1 text-left font-normal">
                    {monthName(m.month)}
                  </th>
                  {[m.earnings, m.taxable, m.pf, m.professionalTax, m.tds, m.net].map((v, i) => (
                    <td key={i} className="py-1 text-right tabular-nums">
                      {money(v)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr className="border-t border-gray-400 font-bold">
                <th scope="row" className="py-1 text-left">
                  Total
                </th>
                {[t.earnings, t.taxable, t.pf, t.professionalTax, t.tds, t.net].map((v, i) => (
                  <td key={i} className="py-1 text-right tabular-nums">
                    {money(v)}
                  </td>
                ))}
              </tr>
            </tfoot>
          </table>
        </div>
        <p className="mt-3">
          Tax on the taxable salary recorded above, at the school&apos;s current rates:{" "}
          {money(e.annualTax)} (after a standard deduction of {money(e.standardDeduction)}, tax{" "}
          {money(e.slabTax)} less rebate {money(e.rebate)}, plus cess {money(e.cess)}). Tax deducted
          so far: {money(t.tds)}.
        </p>
        <p className="mt-4 text-xs text-gray-600">
          Figures from approved payroll months, for preparing the annual tax certificate. This is
          not the certificate issued through the tax department&apos;s portal.
        </p>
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
