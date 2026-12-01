"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { PupilPicker, rupees, type Pupil } from "@/components/forms";
import { sb } from "@/lib/studio";
import { cash, Payment } from "./payment";
import type { Catalogue, Sale } from "./types";

export function Counter({ c, onSold }: { c: Catalogue; onSold: () => void }) {
  const [basket, setBasket] = useState<Record<string, number>>({});
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [customer, setCustomer] = useState("");
  const [pay, setPay] = useState(cash);
  const [last, setLast] = useState<Sale | null>(null);
  // One id for one sale, so a double tap cannot charge twice.
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const { busy, run } = useAction();
  const sizes = c.products
    .filter((p) => p.active)
    .flatMap((p) =>
      p.variants.filter((v) => v.active).map((v) => ({ ...v, name: `${p.name} · ${v.label}` })),
    );
  const chosen = sizes.filter((s) => (basket[s.id] ?? 0) > 0);
  const total = chosen.reduce((n, s) => n + s.pricePaise * basket[s.id]!, 0);
  const set = (id: string, n: number) => setBasket({ ...basket, [id]: Math.max(0, n) });
  if (sizes.length === 0) return <Empty>Add products first.</Empty>;
  return (
    <div className="space-y-4">
      {last && (
        <Card className="flex flex-wrap items-center gap-3 p-3 text-sm">
          <span role="status" className="font-semibold">
            Sold {last.number}: {rupees(last.totalPaise)}
          </span>
          <a
            href={`/print/store-receipt?id=${last.id}`}
            target="_blank"
            rel="noreferrer"
            className="text-primary font-semibold underline"
          >
            Print receipt
          </a>
        </Card>
      )}
      <ul className="grid gap-2 sm:grid-cols-2">
        {sizes.map((s) => (
          <li key={s.id}>
            <Card className="flex items-center gap-2 p-3 text-sm">
              <span className="flex-1">
                <span className="font-medium">{s.name}</span>
                <span className="text-ink-muted block text-xs">
                  {rupees(s.pricePaise)} · {s.available} in stock
                </span>
              </span>
              <Btn
                size="sm"
                aria-label={`One less ${s.name}`}
                disabled={!basket[s.id]}
                onClick={() => set(s.id, (basket[s.id] ?? 0) - 1)}
              >
                −
              </Btn>
              <span className="w-6 text-center font-semibold">{basket[s.id] ?? 0}</span>
              <Btn
                size="sm"
                aria-label={`Add ${s.name}`}
                disabled={(basket[s.id] ?? 0) >= s.available}
                onClick={() => set(s.id, (basket[s.id] ?? 0) + 1)}
              >
                +
              </Btn>
            </Card>
          </li>
        ))}
      </ul>
      {chosen.length > 0 && (
        <Card>
          <form
            className="space-y-3"
            aria-label="Complete the sale"
            onSubmit={async (e) => {
              e.preventDefault();
              const r = await run("sell", () =>
                sb<Sale>("store/sales", {
                  body: {
                    requestId,
                    studentId: pupil?.id ?? null,
                    customer: pupil ? null : customer,
                    payment: pay.payment,
                    reference: pay.reference || null,
                    headId: pay.headId || null,
                    lines: chosen.map((s) => ({ variantId: s.id, quantity: basket[s.id] })),
                  },
                }),
              );
              if (r) {
                setLast(r);
                setBasket({});
                setPupil(null);
                setCustomer("");
                setPay(cash);
                setRequestId(crypto.randomUUID());
                onSold();
              }
            }}
          >
            <p className="text-lg font-bold">Total {rupees(total)}</p>
            {pupil ? (
              <p className="text-sm font-medium">
                For {pupil.name}{" "}
                <button
                  type="button"
                  className="text-primary underline"
                  onClick={() => setPupil(null)}
                >
                  change
                </button>
              </p>
            ) : (
              <>
                <PupilPicker label="Student" onPick={setPupil} />
                <Field label="Or the buyer's name">
                  <input
                    className={inputCls}
                    required
                    maxLength={120}
                    value={customer}
                    onChange={(e) => setCustomer(e.target.value)}
                  />
                </Field>
              </>
            )}
            <Payment value={pay} onChange={setPay} fees={c.fees && !!pupil} />
            <Btn type="submit" variant="primary" busy={busy === "sell"}>
              Complete sale
            </Btn>
          </form>
        </Card>
      )}
    </div>
  );
}
