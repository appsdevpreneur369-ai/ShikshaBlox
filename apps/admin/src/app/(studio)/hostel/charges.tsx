"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { rupees, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";

type Due = { studentId: string; name: string; amountPaise: number; billed: boolean };

export function Charges() {
  const [period, setPeriod] = useState(() => new Date().toISOString().slice(0, 7));
  const [head, setHead] = useState("");
  const { data, setData } = useLoad<Due[]>(period ? `hostel/dues?period=${period}` : null);
  const { data: fees } = useLoad<{ heads: { id: string; name: string; active: boolean }[] }>(
    "fees/overview",
  );
  const { busy, run } = useAction();
  return (
    <Card className="space-y-3 text-sm">
      <Field label="Month">
        <input
          className={inputCls}
          type="month"
          value={period}
          onChange={(e) => setPeriod(e.target.value)}
        />
      </Field>
      {data && data.length === 0 && <Empty>No boarding charges for this month.</Empty>}
      {(data ?? []).map((d) => (
        <p key={d.studentId} className="flex justify-between gap-2">
          <span>{d.name}</span>
          <span>
            {rupees(d.amountPaise)}
            {d.billed ? " · charged" : ""}
          </span>
        </p>
      ))}
      <Field label="Add to fees under">
        <select className={inputCls} value={head} onChange={(e) => setHead(e.target.value)}>
          <option value="">Choose a fee head…</option>
          {(fees?.heads ?? [])
            .filter((h) => h.active)
            .map((h) => (
              <option key={h.id} value={h.id}>
                {h.name}
              </option>
            ))}
        </select>
      </Field>
      <Btn
        variant="primary"
        busy={busy === "bill"}
        disabled={!head || !(data ?? []).some((d) => !d.billed)}
        onClick={async () => {
          const r = await run(
            "bill",
            () => sb<Due[]>("hostel/bill", { body: { period, headId: head } }),
            "Charges added",
          );
          if (r) setData(r);
        }}
      >
        Add this month&apos;s charges
      </Btn>
    </Card>
  );
}
