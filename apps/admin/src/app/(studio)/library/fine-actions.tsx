"use client";

import { useEffect, useState } from "react";
import { Btn, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import type { Loan } from "./types";

/** Settles a fine: paid at the library, waived with a reason, or added to the fee account. */
export function FineActions({
  loan,
  billing,
  onDone,
}: {
  loan: Loan;
  billing: boolean;
  onDone: (loan: Loan) => Promise<void>;
}) {
  const [note, setNote] = useState("");
  const [heads, setHeads] = useState<{ id: string; name: string }[]>([]);
  const [head, setHead] = useState("");
  const { busy, run } = useAction();
  const canBill = billing && loan.borrowerType === "STUDENT";
  useEffect(() => {
    if (!canBill) return;
    const t = setTimeout(
      () =>
        void sb<{ id: string; name: string }[]>("library/fine-heads")
          .then(setHeads)
          .catch(() => setHeads([])),
      0,
    );
    return () => clearTimeout(t);
  }, [canBill]);
  const act = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Loan>(path, { body }), ok);
    if (r) await onDone(r);
  };
  return (
    <div className="mt-2 flex flex-wrap items-center gap-2">
      <input
        aria-label={`Note on the fine for ${loan.accessionNo}`}
        placeholder="Receipt note or reason to waive"
        maxLength={300}
        className={`${inputCls} max-w-xs`}
        value={note}
        onChange={(e) => setNote(e.target.value)}
      />
      <Btn
        size="sm"
        variant="success"
        busy={busy === `library/loans/${loan.id}/fine`}
        aria-label={`Fine paid for ${loan.accessionNo}`}
        onClick={() =>
          void act(`library/loans/${loan.id}/fine`, { action: "PAID", note }, "Marked paid")
        }
      >
        Paid here
      </Btn>
      <Btn
        size="sm"
        variant="ghost"
        disabled={!note.trim()}
        aria-label={`Waive fine for ${loan.accessionNo}`}
        onClick={() =>
          void act(`library/loans/${loan.id}/fine`, { action: "WAIVED", note }, "Waived")
        }
      >
        Waive
      </Btn>
      {canBill && heads.length > 0 && (
        <>
          <select
            aria-label={`Fee head for ${loan.accessionNo}`}
            className={`${inputCls} max-w-48`}
            value={head}
            onChange={(e) => setHead(e.target.value)}
          >
            <option value="">Fee head…</option>
            {heads.map((h) => (
              <option key={h.id} value={h.id}>
                {h.name}
              </option>
            ))}
          </select>
          <Btn
            size="sm"
            disabled={!head}
            aria-label={`Add fine for ${loan.accessionNo} to fees`}
            onClick={() =>
              void act(`library/loans/${loan.id}/bill`, { headId: head }, "Added to fees")
            }
          >
            Add to fees
          </Btn>
        </>
      )}
    </div>
  );
}
