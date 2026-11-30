"use client";

import { useEffect, useState } from "react";
import QRCode from "qrcode";
import { Card } from "@/components/kit";
import { sb } from "@/lib/studio";
import { CardFace } from "../id-cards/card-face";
import type { Digital } from "../id-cards/types";

/** The signed-in person's digital ID. Hidden when they hold no card. */
export function MyIdCard() {
  const [data, setData] = useState<{ id: Digital; qr: string } | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        const r = await sb<{ id?: Digital | null }>("my-id");
        if (r.id)
          setData({
            id: r.id,
            qr: await QRCode.toDataURL(r.id.card.verifyUrl, { margin: 0, width: 220 }),
          });
      } catch {
        setData(null);
      }
    }, 0);
    return () => clearTimeout(t);
  }, []);
  if (!data) return null;
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">My ID card</h2>
      {data.id.card.problem && (
        <p role="alert" className="text-sm font-semibold text-red-700">
          {data.id.card.problem}
        </p>
      )}
      <div className="flex justify-center overflow-x-auto">
        <CardFace
          card={data.id.card}
          design={data.id.design}
          school={data.id.school}
          qr={data.qr}
        />
      </div>
    </Card>
  );
}
