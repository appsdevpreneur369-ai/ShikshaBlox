"use client";

import { useState } from "react";
import { money, Section, useFeature } from "./shared";

type View = {
  products: {
    id: string;
    name: string;
    description?: string | null;
    sizes: { id: string; label: string; pricePaise: number; inStock: boolean }[];
  }[];
  children: {
    studentId: string;
    name: string;
    orders: {
      id: string;
      number: string;
      status: string;
      totalPaise: number;
      lines: { variantId: string; label: string; quantity: number }[];
    }[];
  }[];
};

const STATUS: Record<string, string> = {
  PLACED: "Received",
  READY: "Ready to collect",
  COLLECTED: "Collected",
  CANCELLED: "Cancelled",
};

export function StoreFeature() {
  const { data, error, busy, act } = useFeature<View>("store");
  const [child, setChild] = useState("");
  const [basket, setBasket] = useState<Record<string, number>>({});
  if (!data) return null;
  const studentId = child || data.children[0]!.studentId;
  const sizes = data.products.flatMap((p) =>
    p.sizes.map((s) => ({ ...s, name: `${p.name} · ${s.label}` })),
  );
  const lines = sizes
    .filter((s) => (basket[s.id] ?? 0) > 0)
    .map((s) => ({ variantId: s.id, quantity: basket[s.id]! }));
  const total = sizes.reduce((n, s) => n + s.pricePaise * (basket[s.id] ?? 0), 0);
  return (
    <Section id="store" title="School store" error={error}>
      {data.children.flatMap((c) =>
        c.orders.map((o) => (
          <div key={o.id} className="sb-card grid gap-1 p-5 text-sm">
            <p className="font-bold">
              {o.number} · {c.name} · {STATUS[o.status]}
            </p>
            <p>{o.lines.map((l) => `${l.quantity} × ${l.label}`).join(", ")}</p>
            <p>{money(o.totalPaise)}</p>
            {o.status === "PLACED" && (
              <button
                type="button"
                disabled={busy}
                className="text-primary justify-self-start font-semibold underline"
                aria-label={`Cancel order ${o.number}`}
                onClick={() => void act("cancel", { studentId: c.studentId, orderId: o.id })}
              >
                Cancel order
              </button>
            )}
          </div>
        )),
      )}
      {sizes.length > 0 && (
        <details className="sb-card p-5 text-sm">
          <summary className="cursor-pointer font-semibold">Order for collection</summary>
          <div className="mt-3 grid gap-3">
            {data.children.length > 1 && (
              <label className="block font-semibold">
                For
                <select
                  className="sb-input mt-1"
                  value={studentId}
                  onChange={(e) => setChild(e.target.value)}
                >
                  {data.children.map((c) => (
                    <option key={c.studentId} value={c.studentId}>
                      {c.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {sizes.map((s) => (
              <label key={s.id} className="flex items-center justify-between gap-3">
                <span>
                  {s.name} · {money(s.pricePaise)}
                  {!s.inStock && <span className="sb-muted"> · not in stock now</span>}
                </span>
                <input
                  className="sb-input w-20!"
                  type="number"
                  min={0}
                  max={20}
                  aria-label={`How many: ${s.name}`}
                  value={basket[s.id] ?? ""}
                  onChange={(e) => setBasket({ ...basket, [s.id]: Number(e.target.value) })}
                />
              </label>
            ))}
            <p className="font-semibold">
              Total {money(total)}. Pay at the school store when you collect.
            </p>
            <button
              type="button"
              disabled={busy || lines.length === 0}
              className="sb-btn sb-btn-primary justify-self-start disabled:opacity-60"
              onClick={async () => {
                if (await act("order", { studentId, lines })) setBasket({});
              }}
            >
              Place order
            </button>
          </div>
        </details>
      )}
    </Section>
  );
}
