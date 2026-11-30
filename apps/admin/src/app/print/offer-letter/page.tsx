"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { sb } from "@/lib/studio";
import type { Offer } from "../../(studio)/recruitment/types";

function Sheet() {
  const id = useSearchParams().get("id") ?? "";
  const [o, setO] = useState<Offer | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setO(await sb<Offer>(`recruitment/offers/${id}`));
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
  if (!o) return <p className="p-8 text-gray-600">Preparing the letter…</p>;
  const unapproved = o.status === "DRAFT";
  return (
    <>
      <div className="mx-auto flex max-w-[720px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Offer {o.reference}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="mx-auto max-w-[720px] rounded-lg border border-gray-400 bg-white p-8 text-[14px] leading-relaxed text-gray-900 print:max-w-none print:rounded-none print:border-0">
        {(unapproved || o.status === "WITHDRAWN") && (
          <p className="mb-4 border-2 border-red-700 p-2 text-center font-bold text-red-700">
            {unapproved ? "DRAFT: not approved" : "WITHDRAWN"}
          </p>
        )}
        <p className="text-right text-xs text-gray-600">{o.reference}</p>
        <div className="whitespace-pre-wrap">{o.letter}</div>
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
