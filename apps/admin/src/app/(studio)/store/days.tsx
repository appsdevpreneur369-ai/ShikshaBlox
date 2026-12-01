"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import { Problem, RecordForm, rupees, timeText, Tiles, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { PAYMENT, type Day, type Sale } from "./types";

export function Days() {
  const [date, setDate] = useState("");
  const { data, error, reload } = useLoad<Day>(`store/day${date ? `?date=${date}` : ""}`);
  const [returning, setReturning] = useState<{ sale: Sale; lineId: string } | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-3">
      <Field label="Date">
        <input
          className={inputCls}
          type="date"
          value={date || data.date}
          onChange={(e) => setDate(e.target.value)}
        />
      </Field>
      <Tiles
        items={data.takings.map((t) => [
          `${PAYMENT[t.payment]}${t.refundsPaise ? ` (refunds ${rupees(t.refundsPaise)})` : ""}`,
          rupees(t.salesPaise - t.refundsPaise),
        ])}
      />
      {data.sales.length === 0 && <Empty>No sales on this day.</Empty>}
      {data.sales.map((s) => (
        <Card key={s.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">
              {s.number} · {s.customer}
            </span>
            <span>
              {rupees(s.totalPaise)} · {PAYMENT[s.payment]}
              {s.returnedPaise ? ` · returned ${rupees(s.returnedPaise)}` : ""}
            </span>
            <a
              href={`/print/store-receipt?id=${s.id}`}
              target="_blank"
              rel="noreferrer"
              className="text-primary font-semibold underline"
              aria-label={`Receipt ${s.number}`}
            >
              Receipt
            </a>
          </p>
          <p className="text-ink-muted text-xs">
            {timeText(s.soldAt)} · {s.soldBy}
          </p>
          {s.lines.map((l) => (
            <p key={l.id} className="flex flex-wrap items-center gap-2">
              <span className="flex-1">
                {l.quantity} × {l.label}
                {l.returned ? ` · ${l.returned} returned` : ""}
              </span>
              {l.returned < l.quantity && (
                <Btn
                  size="sm"
                  aria-label={`Return ${l.label} on ${s.number}`}
                  onClick={() => setReturning({ sale: s, lineId: l.id })}
                >
                  Return
                </Btn>
              )}
            </p>
          ))}
          {returning?.sale.id === s.id && (
            <RecordForm
              submit="Record return"
              initial={{
                quantity: 1,
                refund: s.payment === "FEES" ? "FEES" : "CASH",
                restock: true,
              }}
              fields={[
                { name: "quantity", label: "How many", type: "number", required: true },
                {
                  name: "refund",
                  label: "Refund by",
                  type: "select",
                  required: true,
                  options: Object.entries(PAYMENT).filter(([k]) =>
                    s.payment === "FEES" ? k === "FEES" : k !== "FEES",
                  ),
                  hint:
                    s.payment === "FEES" ? "Then adjust the charge on the fee account." : undefined,
                },
                { name: "reason", label: "Reason", required: true, maxLength: 200, wide: true },
                { name: "restock", label: "Fit to sell again", type: "checkbox" },
              ]}
              onSubmit={async (v) => {
                const r = await run(
                  "return",
                  () =>
                    sb<Sale>(`store/sales/${s.id}/returns`, {
                      body: { ...v, lineId: returning.lineId },
                    }),
                  "Return recorded",
                );
                if (r) {
                  setReturning(null);
                  reload();
                }
              }}
              onCancel={() => setReturning(null)}
            />
          )}
        </Card>
      ))}
    </div>
  );
}
