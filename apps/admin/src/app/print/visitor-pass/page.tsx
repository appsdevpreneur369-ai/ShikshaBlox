"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import QRCode from "qrcode";
import { sb } from "@/lib/studio";
import { day, type Visit } from "../../(studio)/gate/types";

function Sheet() {
  const id = useSearchParams().get("id") ?? "";
  const [v, setV] = useState<Visit | null>(null);
  const [qr, setQr] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        const x = await sb<Visit>(`gate/visitors/${id}`);
        setV(x);
        // The code itself, so that any scanner types it into the gate's box.
        setQr(await QRCode.toDataURL(x.passCode, { margin: 1, width: 220 }));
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
  if (!v) return <p className="p-8 text-gray-600">Preparing the pass…</p>;
  return (
    <>
      <div className="mx-auto flex max-w-[360px] items-center justify-between px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">Visitor pass</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <article className="mx-auto max-w-[360px] rounded-lg border-2 border-gray-800 bg-white p-5 text-center text-gray-900">
        <p className="text-lg font-bold">VISITOR</p>
        <p className="mt-1 text-xl font-semibold">{v.visitorName}</p>
        {v.people > 1 && <p>and {v.people - 1} more</p>}
        <p className="text-sm">
          {v.purpose}
          {v.host ? ` · to meet ${v.host}` : ""}
        </p>
        <p className="mt-1 text-sm">{day(v.expectedOn)}</p>
        {qr && (
          // eslint-disable-next-line @next/next/no-img-element
          <img src={qr} alt={`Code ${v.passCode}`} className="mx-auto mt-3 w-40" />
        )}
        <p className="mt-1 font-mono text-3xl font-bold tracking-widest">{v.passCode}</p>
        <p className="mt-3 text-xs text-gray-600">
          Wear this pass while on the premises and return it at the gate.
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
