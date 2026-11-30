"use client";

import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import QRCode from "qrcode";
import { sb } from "@/lib/studio";
import type { Detail } from "../../(studio)/library/types";

type Label = { accessionNo: string; qr: string };

function Sheet() {
  const id = useSearchParams().get("title") ?? "";
  const [data, setData] = useState<{ detail: Detail; labels: Label[] } | null>(null);
  const [err, setErr] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        const detail = await sb<Detail>(`library/titles/${id}`);
        const labels = await Promise.all(
          detail.copies
            .filter((c) => c.condition !== "WITHDRAWN")
            .map(async (c) => ({
              accessionNo: c.accessionNo,
              // The accession number itself, so that any scanner types it at the desk.
              qr: await QRCode.toDataURL(c.accessionNo, { margin: 0, width: 160 }),
            })),
        );
        setData({ detail, labels });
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
  if (!data) return <p className="p-8 text-gray-600">Preparing the labels…</p>;
  const t = data.detail.title;
  return (
    <>
      <div className="mx-auto flex max-w-[720px] items-center justify-between gap-3 px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">{data.labels.length} labels</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      <ul className="mx-auto grid max-w-[720px] grid-cols-2 gap-2 bg-white p-3 text-gray-900 sm:grid-cols-3 print:grid-cols-3">
        {data.labels.map((l) => (
          <li
            key={l.accessionNo}
            className="flex break-inside-avoid items-center gap-2 border border-gray-400 p-2"
          >
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img src={l.qr} alt="" className="size-16 shrink-0" />
            <span className="min-w-0">
              <span className="block font-mono text-sm font-bold">{l.accessionNo}</span>
              <span className="line-clamp-2 block text-xs">{t.title}</span>
              {t.shelf && <span className="block text-xs">Shelf {t.shelf}</span>}
            </span>
          </li>
        ))}
      </ul>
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
