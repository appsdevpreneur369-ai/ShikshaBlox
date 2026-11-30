"use client";

import { useEffect, useState } from "react";
import { Btn, Card, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, type Visit } from "../gate/types";
import { VisitorForm } from "../gate/visitor-form";

/** Visitors the signed-in person expects. Hidden when the school has no gate module. */
export function MyVisitors() {
  const [rows, setRows] = useState<Visit[] | null>(null);
  const [adding, setAdding] = useState(false);
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void sb<Visit[]>("my-visitors")
          .then(setRows)
          .catch(() => setRows(null)),
      0,
    );
    return () => clearTimeout(t);
  }, []);
  if (!rows) return null;
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">Visitors I&apos;m expecting</h2>
      <ul className="divide-y divide-black/5 text-sm">
        {rows.map((v) => (
          <li key={v.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <span>
              {v.visitorName}
              <span className="text-ink-muted block text-xs">
                {day(v.expectedOn)} · {v.purpose} · pass code <strong>{v.passCode}</strong>
                {v.status === "INSIDE" ? " · now inside" : ""}
              </span>
            </span>
            {v.status === "EXPECTED" && (
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Cancel pass of ${v.visitorName}`}
                onClick={async () => {
                  const r = await run(
                    "cancel",
                    () => sb<Visit[]>(`my-visitors/${v.id}`, { method: "DELETE" }),
                    "Cancelled",
                  );
                  if (r) setRows(r);
                }}
              >
                Cancel
              </Btn>
            )}
          </li>
        ))}
      </ul>
      {adding ? (
        <VisitorForm
          busy={busy === "expect"}
          saveLabel="Make pass"
          onCancel={() => setAdding(false)}
          onSave={async (body) => {
            const r = await run(
              "expect",
              () => sb<Visit[]>("my-visitors", { body }),
              "Pass made: give your visitor the code",
            );
            if (r) {
              setRows(r);
              setAdding(false);
            }
          }}
        />
      ) : (
        <Btn size="sm" onClick={() => setAdding(true)}>
          Expect a visitor
        </Btn>
      )}
    </Card>
  );
}
