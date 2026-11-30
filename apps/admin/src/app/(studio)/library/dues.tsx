"use client";

import { useCallback, useEffect, useState } from "react";
import { Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { FineActions } from "./fine-actions";
import { LoanRow } from "./loan-row";
import { rupees, type Loan } from "./types";

export function Dues({
  billing,
  messaging,
  onChanged,
}: {
  billing: boolean;
  messaging: boolean;
  onChanged: () => Promise<void>;
}) {
  const [overdue, setOverdue] = useState<Loan[] | null>(null);
  const [fines, setFines] = useState<Loan[]>([]);
  const [result, setResult] = useState<string | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const [a, b] = await Promise.all([
      run("overdue", () => sb<Loan[]>("library/loans?filter=OVERDUE")),
      run("fines", () => sb<Loan[]>("library/loans?filter=FINES")),
    ]);
    setOverdue(a ?? []);
    setFines(b ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  const refresh = async () => {
    await load();
    await onChanged();
  };
  if (!overdue) return <Loading />;
  return (
    <div className="space-y-5">
      <section aria-labelledby="od" className="space-y-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="od" className="text-lg font-semibold">
            Overdue books ({overdue.length})
          </h2>
          {messaging && overdue.length > 0 && (
            <Btn
              size="sm"
              busy={busy === "remind"}
              onClick={async () => {
                const r = await run("remind", () =>
                  sb<{ sent: number; skipped: number; reason?: string }>("library/reminders", {
                    method: "POST",
                  }),
                );
                if (r)
                  setResult(
                    `Reminders sent: ${r.sent}. Not sent: ${r.skipped}${r.reason ? ` (${r.reason})` : ""}.`,
                  );
              }}
            >
              Remind families
            </Btn>
          )}
        </div>
        {result && (
          <p role="status" className="text-sm font-medium">
            {result}
          </p>
        )}
        {overdue.length === 0 ? (
          <Empty>Nothing is overdue.</Empty>
        ) : (
          <ul className="space-y-2">
            {overdue.map((l) => (
              <LoanRow key={l.id} l={l} showBorrower onChanged={refresh} />
            ))}
          </ul>
        )}
      </section>
      <section aria-labelledby="fn" className="space-y-2">
        <h2 id="fn" className="text-lg font-semibold">
          Fines to settle ({fines.length})
        </h2>
        {fines.length === 0 ? (
          <Empty>No fines are waiting.</Empty>
        ) : (
          fines.map((l) => (
            <Card key={l.id} className="p-4 text-sm">
              <p className="font-medium">
                {l.borrower} · {rupees(l.finePaise)}
              </p>
              <p className="text-ink-muted text-xs">
                {l.title} ({l.accessionNo}){l.fineNote ? ` · ${l.fineNote}` : ""}
              </p>
              <FineActions loan={l} billing={billing} onDone={refresh} />
            </Card>
          ))
        )}
      </section>
    </div>
  );
}
