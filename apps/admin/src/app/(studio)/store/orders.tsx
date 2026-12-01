"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { Problem, rupees, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { cash, Payment } from "./payment";
import { ORDER_STATUS, type Order, type Sale } from "./types";

export function Orders({ fees }: { fees: boolean }) {
  const { data, error, setData, reload } = useLoad<Order[]>("store/orders");
  const [collecting, setCollecting] = useState<{ id: string; requestId: string } | null>(null);
  const [pay, setPay] = useState(cash);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const mark = async (id: string, what: "ready" | "cancel") => {
    const r = await run(id, () => sb<Order[]>(`store/orders/${id}/${what}`, { body: {} }));
    if (r) setData(r);
  };
  if (data.length === 0) return <Empty>No pre-orders.</Empty>;
  return (
    <div className="space-y-2">
      {data.map((o) => {
        const open = o.status === "PLACED" || o.status === "READY";
        return (
          <Card key={o.id} className="space-y-2 p-3 text-sm">
            <p className="flex flex-wrap items-center gap-2">
              <span className="font-medium">
                {o.number} · {o.studentName} {o.classLabel}
              </span>
              <Badge
                tone={o.status === "PLACED" ? "amber" : o.status === "READY" ? "blue" : "gray"}
              >
                {ORDER_STATUS[o.status]}
              </Badge>
              <span>{rupees(o.totalPaise)}</span>
            </p>
            <p className="text-ink-muted text-xs">{timeText(o.placedAt)}</p>
            <ul>
              {o.lines.map((l) => (
                <li key={l.variantId}>
                  {l.quantity} × {l.label}
                </li>
              ))}
            </ul>
            {open && (
              <div className="flex flex-wrap gap-2">
                {o.status === "PLACED" && (
                  <Btn
                    size="sm"
                    aria-label={`${o.number} is ready`}
                    onClick={() => void mark(o.id, "ready")}
                  >
                    Ready to collect
                  </Btn>
                )}
                <Btn
                  size="sm"
                  variant="primary"
                  aria-label={`Hand over ${o.number}`}
                  onClick={() => {
                    setPay(cash);
                    setCollecting({ id: o.id, requestId: crypto.randomUUID() });
                  }}
                >
                  Hand over
                </Btn>
                <Btn size="sm" onClick={() => void mark(o.id, "cancel")}>
                  Cancel
                </Btn>
              </div>
            )}
            {collecting?.id === o.id && open && (
              <form
                className="space-y-2"
                aria-label={`Payment for ${o.number}`}
                onSubmit={async (e) => {
                  e.preventDefault();
                  const r = await run(
                    "collect",
                    () =>
                      sb<Sale>(`store/orders/${o.id}/collect`, {
                        body: {
                          requestId: collecting.requestId,
                          payment: pay.payment,
                          reference: pay.reference || null,
                          headId: pay.headId || null,
                        },
                      }),
                    "Handed over",
                  );
                  if (r) {
                    setCollecting(null);
                    reload();
                  }
                }}
              >
                <Payment value={pay} onChange={setPay} fees={fees} />
                <Btn type="submit" variant="success">
                  Take payment and hand over
                </Btn>
              </form>
            )}
          </Card>
        );
      })}
    </div>
  );
}
