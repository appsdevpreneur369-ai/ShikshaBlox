"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { RunView } from "./run-view";
import {
  RUN_LABEL,
  RUN_TONE,
  money,
  monthName,
  todayIst,
  type Overview,
  type Run,
  type RunRow,
} from "./types";

export function Runs({ ov, canApprove }: { ov: Overview; canApprove: boolean }) {
  const [rows, setRows] = useState<RunRow[] | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const [month, setMonth] = useState(todayIst().slice(0, 7));
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("list", () => sb<RunRow[]>("payroll/runs"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (open)
    return (
      <RunView
        key={open}
        id={open}
        ov={ov}
        canApprove={canApprove}
        onBack={() => {
          setOpen(null);
          void load();
        }}
      />
    );
  if (!rows) return <Loading />;
  return (
    <div className="space-y-4">
      <Card className="flex flex-wrap items-end gap-3">
        <Field label="Month to pay">
          <input
            className={inputCls}
            type="month"
            max={todayIst().slice(0, 7)}
            value={month}
            onChange={(e) => setMonth(e.target.value)}
          />
        </Field>
        <Btn
          variant="primary"
          busy={busy === "create"}
          disabled={!month}
          onClick={async () => {
            const r = await run(
              "create",
              () => sb<Run>("payroll/runs", { body: { month } }),
              "Pay run calculated",
            );
            if (r) setOpen(r.id);
          }}
        >
          Start pay run
        </Btn>
      </Card>
      {rows.length === 0 ? (
        <Empty>No pay runs yet. Set salaries first, then start a month.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((r) => (
            <li key={r.id}>
              <button
                type="button"
                onClick={() => setOpen(r.id)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left text-sm hover:bg-black/[0.02]"
              >
                <span>
                  <span className="font-semibold">{monthName(r.month)}</span>
                  <span className="text-ink-muted block text-xs">
                    {r.people} people · gross {money(r.earnings)}
                  </span>
                </span>
                <span className="flex items-center gap-2">
                  <span className="font-medium tabular-nums">{money(r.net)}</span>
                  <Badge tone={RUN_TONE[r.status]}>{RUN_LABEL[r.status]}</Badge>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
