"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import { dayText, Problem, rupees, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { ORDER_STATUS, type Item, type Order, type Vendor } from "./types";

export function Orders({
  manage,
  approve,
  exports,
}: {
  manage: boolean;
  approve: boolean;
  exports: boolean;
}) {
  const { data: orders, error, reload } = useLoad<Order[]>("inventory/orders");
  const [adding, setAdding] = useState(false);
  const { run } = useAction();
  if (!orders) return error ? <Problem text={error} /> : <Loading />;
  const download = async () => {
    const r = await run("csv", () => sb<{ csv: string }>("inventory/purchases.csv"));
    if (!r) return;
    const url = URL.createObjectURL(new Blob(["﻿", r.csv], { type: "text/csv;charset=utf-8" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "purchases.csv";
    a.click();
    URL.revokeObjectURL(url);
  };
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-2">
        {manage && !adding && (
          <Btn variant="primary" onClick={() => setAdding(true)}>
            New purchase order
          </Btn>
        )}
        {exports && manage && (
          <Btn onClick={() => void download()}>This month&apos;s purchases (CSV)</Btn>
        )}
      </div>
      {adding && (
        <NewOrder
          onDone={() => {
            setAdding(false);
            reload();
          }}
        />
      )}
      {orders.length === 0 && <Empty>No purchase orders.</Empty>}
      {orders.map((o) => (
        <OrderCard key={o.id} o={o} manage={manage} approve={approve} onChange={reload} />
      ))}
    </div>
  );
}

type Line = { itemId: string; quantity: string; price: string; tax: string };
const blank: Line = { itemId: "", quantity: "1", price: "", tax: "0" };

function NewOrder({ onDone }: { onDone: () => void }) {
  const { data: vendors } = useLoad<Vendor[]>("inventory/vendors");
  const { data: items } = useLoad<Item[]>("inventory/items");
  const [vendor, setVendor] = useState("");
  const [expected, setExpected] = useState("");
  const [lines, setLines] = useState<Line[]>([blank]);
  const { busy, run } = useAction();
  const change = (i: number, part: Partial<Line>) =>
    setLines(lines.map((l, n) => (n === i ? { ...l, ...part } : l)));
  return (
    <Card>
      <form
        className="space-y-3"
        aria-label="New purchase order"
        onSubmit={async (e) => {
          e.preventDefault();
          const r = await run(
            "order",
            () =>
              sb<Order>("inventory/orders", {
                body: {
                  vendorId: vendor,
                  expectedOn: expected || null,
                  lines: lines.map((l) => ({
                    itemId: l.itemId,
                    quantity: Number(l.quantity),
                    unitPricePaise: Math.round(Number(l.price) * 100),
                    taxPercent: Number(l.tax),
                  })),
                },
              }),
            "Order drafted",
          );
          if (r) onDone();
        }}
      >
        <Field label="Vendor">
          <select
            className={inputCls}
            required
            value={vendor}
            onChange={(e) => setVendor(e.target.value)}
          >
            <option value="">Choose…</option>
            {(vendors ?? [])
              .filter((v) => v.active)
              .map((v) => (
                <option key={v.id} value={v.id}>
                  {v.name}
                </option>
              ))}
          </select>
        </Field>
        {lines.map((l, i) => (
          <div key={i} className="grid gap-2 sm:grid-cols-[3fr_1fr_1fr_1fr]">
            <Field label={`Item ${i + 1}`}>
              <select
                className={inputCls}
                required
                value={l.itemId}
                onChange={(e) => change(i, { itemId: e.target.value })}
              >
                <option value="">Choose…</option>
                {(items ?? [])
                  .filter((x) => x.active)
                  .map((x) => (
                    <option key={x.id} value={x.id}>
                      {x.name}
                    </option>
                  ))}
              </select>
            </Field>
            <Field label="Quantity">
              <input
                className={inputCls}
                type="number"
                min={1}
                required
                value={l.quantity}
                onChange={(e) => change(i, { quantity: e.target.value })}
              />
            </Field>
            <Field label="Unit price (₹)">
              <input
                className={inputCls}
                type="number"
                min={0}
                step="0.01"
                required
                value={l.price}
                onChange={(e) => change(i, { price: e.target.value })}
              />
            </Field>
            <Field label="Tax %">
              <input
                className={inputCls}
                type="number"
                min={0}
                max={50}
                step="0.1"
                value={l.tax}
                onChange={(e) => change(i, { tax: e.target.value })}
              />
            </Field>
          </div>
        ))}
        <Field label="Expected on (optional)">
          <input
            className={inputCls}
            type="date"
            value={expected}
            onChange={(e) => setExpected(e.target.value)}
          />
        </Field>
        <div className="flex flex-wrap gap-2">
          <Btn onClick={() => setLines([...lines, blank])}>Add another item</Btn>
          <Btn type="submit" variant="primary" busy={busy === "order"}>
            Save order
          </Btn>
          <Btn onClick={onDone}>Cancel</Btn>
        </div>
      </form>
    </Card>
  );
}

function OrderCard({
  o,
  manage,
  approve,
  onChange,
}: {
  o: Order;
  manage: boolean;
  approve: boolean;
  onChange: () => void;
}) {
  const [receiving, setReceiving] = useState(false);
  const [invoice, setInvoice] = useState("");
  const [arrived, setArrived] = useState<Record<string, string>>({});
  const { run } = useAction();
  const act = async (what: string, body: unknown, ok: string) => {
    const r = await run(what, () => sb<Order>(`inventory/orders/${o.id}/${what}`, { body }), ok);
    if (r) onChange();
    return r !== undefined;
  };
  return (
    <Card className="space-y-2 p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">
          {o.number} · {o.vendor}
        </span>
        <Badge tone={o.status === "DRAFT" ? "amber" : o.status === "APPROVED" ? "blue" : "gray"}>
          {ORDER_STATUS[o.status]}
        </Badge>
        <span>
          {rupees(o.beforeTaxPaise + o.taxPaise)} (tax {rupees(o.taxPaise)})
        </span>
      </p>
      <p className="text-ink-muted text-xs">
        By {o.createdBy ?? "the school"}
        {o.approvedBy ? ` · approved by ${o.approvedBy}` : ""}
        {o.expectedOn ? ` · expected ${dayText(o.expectedOn)}` : ""}
      </p>
      <ul>
        {o.lines.map((l) => (
          <li key={l.id}>
            {l.quantity} {l.unit} {l.item} at {rupees(l.unitPricePaise)}
            {l.received ? ` · ${l.received} received` : ""}
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        {o.status === "DRAFT" && approve && (
          <Btn
            size="sm"
            variant="success"
            aria-label={`Approve ${o.number}`}
            onClick={() => void act("approve", {}, "Approved")}
          >
            Approve
          </Btn>
        )}
        {o.status === "APPROVED" && manage && (
          <Btn
            size="sm"
            variant="primary"
            aria-label={`Receive ${o.number}`}
            onClick={() => setReceiving(!receiving)}
          >
            Goods received
          </Btn>
        )}
        {(o.status === "DRAFT" || o.status === "APPROVED") && manage && (
          <Btn
            size="sm"
            onClick={() =>
              void act(o.lines.some((l) => l.received) ? "close" : "cancel", {}, "Order closed")
            }
          >
            {o.lines.some((l) => l.received) ? "Close" : "Cancel order"}
          </Btn>
        )}
      </div>
      {receiving && o.status === "APPROVED" && (
        <form
          className="space-y-2"
          aria-label={`Goods received for ${o.number}`}
          onSubmit={async (e) => {
            e.preventDefault();
            const ok = await act(
              "receive",
              {
                invoiceNo: invoice,
                lines: o.lines.map((l) => ({
                  lineId: l.id,
                  quantity: Number(arrived[l.id] || 0),
                })),
              },
              "Added to stock",
            );
            if (ok) {
              setReceiving(false);
              setArrived({});
              setInvoice("");
            }
          }}
        >
          <Field label="Invoice or challan number">
            <input
              className={inputCls}
              required
              maxLength={60}
              value={invoice}
              onChange={(e) => setInvoice(e.target.value)}
            />
          </Field>
          {o.lines
            .filter((l) => l.received < l.quantity)
            .map((l) => (
              <Field key={l.id} label={`${l.item}: arrived (of ${l.quantity - l.received})`}>
                <input
                  className={inputCls}
                  type="number"
                  min={0}
                  max={l.quantity - l.received}
                  value={arrived[l.id] ?? ""}
                  onChange={(e) => setArrived({ ...arrived, [l.id]: e.target.value })}
                />
              </Field>
            ))}
          <Btn type="submit" variant="primary">
            Add to stock
          </Btn>
        </form>
      )}
    </Card>
  );
}
