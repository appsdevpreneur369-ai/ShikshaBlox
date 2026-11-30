"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import QRCode from "qrcode";
import { sb } from "@/lib/studio";
import { CardFace } from "../../(studio)/id-cards/card-face";
import type { Sheet as Data } from "../../(studio)/id-cards/types";

function Sheet() {
  const params = useSearchParams();
  const batch = params.get("batch");
  const card = params.get("card");
  const [data, setData] = useState<{ sheet: Data; qr: Record<string, string> } | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        const sheet = await sb<Data>(
          batch ? `id-cards/batches/${batch}` : `id-cards/cards/${card}`,
        );
        const codes = await Promise.all(
          sheet.cards.map(async (c) => [
            c.id,
            await QRCode.toDataURL(c.verifyUrl, { margin: 0, width: 220 }),
          ]),
        );
        setData({ sheet, qr: Object.fromEntries(codes) });
      } catch (e) {
        setErr((e as Error).message);
      }
    }, 0);
    return () => clearTimeout(t);
  }, [batch, card]);
  if (err)
    return (
      <p role="alert" className="p-8 text-red-700">
        {err}
      </p>
    );
  if (!data) return <p className="p-8 text-gray-600">Preparing the cards…</p>;
  return (
    <>
      <div className="mx-auto flex max-w-[720px] flex-wrap items-center justify-between gap-3 px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">
          {data.sheet.cards.length} {data.sheet.cards.length === 1 ? "card" : "cards"} · print at
          100% size
        </p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <div className="mx-auto flex max-w-[200mm] flex-wrap justify-center gap-[4mm] p-3 print:p-0">
        {data.sheet.cards.map((c) => (
          <CardFace
            key={c.id}
            card={c}
            design={data.sheet.design}
            school={data.sheet.school}
            qr={data.qr[c.id]}
          />
        ))}
      </div>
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
