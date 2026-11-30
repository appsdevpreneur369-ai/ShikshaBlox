"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { sb } from "@/lib/studio";
import { day, money, monthName, type Payslip } from "../../(studio)/payroll/types";

function Sheet() {
  const params = useSearchParams();
  const id = params.get("id") ?? "";
  const mine = params.get("mine") === "1";
  const [p, setP] = useState<Payslip | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setP(await sb<Payslip>(`${mine ? "my-pay" : "payroll"}/payslips/${id}`));
      } catch (e) {
        setErr((e as Error).message);
      }
    }, 0);
    return () => clearTimeout(t);
  }, [id, mine]);
  if (err)
    return (
      <p role="alert" className="p-8 text-red-700">
        {err}
      </p>
    );
  if (!p) return <p className="p-8 text-gray-600">Preparing the payslip…</p>;
  const earnings = p.lines.filter((l) => l.earning);
  const deductions = p.lines.filter((l) => !l.earning);
  const employer = [
    p.employerPf > 0 ? `provident fund ${money(p.employerPf)}` : "",
    p.employerEsi > 0 ? `ESI ${money(p.employerEsi)}` : "",
  ].filter(Boolean);
  const facts: [string, string | null | undefined][] = [
    ["Name", p.name],
    ["Employee code", p.employeeCode],
    ["Designation", p.designation],
    ["Days paid", `${p.basisDays - p.unpaidDays} of ${p.basisDays}`],
    ["PAN", p.pan],
    ["UAN", p.uan],
    ["ESI number", p.esiNumber],
    ["Bank account", p.accountEnding ? `${p.bankName ?? "Bank"} ending ${p.accountEnding}` : null],
  ];
  const table = (title: string, lines: Payslip["lines"], total: number) => (
    <table className="w-full border-collapse self-start">
      <thead>
        <tr className="border-y border-gray-400 text-left">
          <th scope="col" className="py-1">
            {title}
          </th>
          <th scope="col" className="py-1 text-right">
            Amount
          </th>
        </tr>
      </thead>
      <tbody>
        {lines.map((l, i) => (
          <tr key={i} className="border-b border-gray-200">
            <td className="py-1">{l.label}</td>
            <td className="py-1 text-right tabular-nums">{money(l.amount)}</td>
          </tr>
        ))}
      </tbody>
      <tfoot>
        <tr className="border-t border-gray-400 font-bold">
          <td className="py-1">Total {title.toLowerCase()}</td>
          <td className="py-1 text-right tabular-nums">{money(total)}</td>
        </tr>
      </tfoot>
    </table>
  );
  return (
    <>
      <div className="mx-auto flex max-w-[720px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Payslip for {monthName(p.month)}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="mx-auto max-w-[720px] rounded-lg border border-gray-400 bg-white p-6 text-[13px] leading-relaxed text-gray-900 print:max-w-none print:rounded-none print:border-0">
        {p.status === "DRAFT" && (
          <p className="mb-3 border-2 border-amber-700 p-2 text-center font-bold text-amber-800">
            DRAFT: not approved
          </p>
        )}
        <header className="border-b border-gray-400 pb-2 text-center">
          <h1 className="text-xl font-bold tracking-tight">{p.school}</h1>
          <p className="text-sm font-semibold">Payslip for {monthName(p.month)}</p>
        </header>
        <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-1">
          {facts
            .filter(([, v]) => v)
            .map(([k, v]) => (
              <div key={k}>
                <dt className="inline text-gray-600">{k}: </dt>
                <dd className="inline font-semibold">{v}</dd>
              </div>
            ))}
        </dl>
        <div className="mt-3 grid gap-4 sm:grid-cols-2 print:grid-cols-2">
          {table("Earnings", earnings, p.earnings)}
          {table("Deductions", deductions, p.deductions)}
        </div>
        <p className="mt-4 text-base font-bold">Net pay: {money(p.net)}</p>
        <p>{p.netInWords}</p>
        {employer.length > 0 && (
          <p className="mt-2 text-gray-600">
            Paid by the school in addition: {employer.join(", ")}.
          </p>
        )}
        {p.paidOn && <p className="mt-1">Paid on {day(p.paidOn)}.</p>}
        <p className="mt-6 text-xs text-gray-600">This payslip is computer generated.</p>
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
