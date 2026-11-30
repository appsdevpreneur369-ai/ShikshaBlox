"use client";

import { useCallback, useEffect, useState } from "react";
import { Btn, Card, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, rupees, type IdCard } from "./types";

export function Charges({ billing }: { billing: boolean }) {
  const [rows, setRows] = useState<IdCard[] | null>(null);
  const [heads, setHeads] = useState<{ id: string; name: string }[]>([]);
  const [head, setHead] = useState("");
  const { run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("fees", () => sb<IdCard[]>("id-cards/fees"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => {
      void load();
      if (billing)
        void sb<{ id: string; name: string }[]>("id-cards/fee-heads")
          .then(setHeads)
          .catch(() => setHeads([]));
    }, 0);
    return () => clearTimeout(t);
  }, [load, billing]);
  const act = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb(path, { body }), ok);
    if (r !== undefined) await load();
  };
  if (!rows) return <Loading />;
  if (rows.length === 0) return <Empty>No replacement charges are waiting.</Empty>;
  return (
    <div className="space-y-3">
      {heads.length > 0 && (
        <label className="block max-w-xs text-sm font-medium">
          Fee head for “Add to fees”
          <select
            className={`${inputCls} mt-1`}
            value={head}
            onChange={(e) => setHead(e.target.value)}
          >
            <option value="">Choose…</option>
            {heads.map((h) => (
              <option key={h.id} value={h.id}>
                {h.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <ul className="space-y-2">
        {rows.map((c) => (
          <li key={c.id}>
            <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {c.name} · {rupees(c.feePaise)}
                </span>
                <span className="text-ink-muted block text-xs">
                  {c.serial} · issued {day(c.issuedOn)}
                </span>
              </span>
              <Btn
                size="sm"
                variant="success"
                aria-label={`Charge paid by ${c.name}`}
                onClick={() =>
                  void act(`id-cards/cards/${c.id}/fee`, { action: "PAID" }, "Marked paid")
                }
              >
                Paid here
              </Btn>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Waive charge of ${c.name}`}
                onClick={() =>
                  void act(`id-cards/cards/${c.id}/fee`, { action: "WAIVED" }, "Waived")
                }
              >
                Waive
              </Btn>
              {c.holderType === "STUDENT" && heads.length > 0 && (
                <Btn
                  size="sm"
                  disabled={!head}
                  aria-label={`Add charge of ${c.name} to fees`}
                  onClick={() =>
                    void act(`id-cards/cards/${c.id}/bill`, { headId: head }, "Added to fees")
                  }
                >
                  Add to fees
                </Btn>
              )}
            </Card>
          </li>
        ))}
      </ul>
    </div>
  );
}
