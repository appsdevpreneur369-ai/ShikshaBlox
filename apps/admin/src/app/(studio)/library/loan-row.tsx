"use client";

import { useState } from "react";
import { Badge, Btn, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, rupees, toPaise, type Loan } from "./types";

/** An open loan with renewal and "lost". */
export function LoanRow({
  l,
  showBorrower,
  onChanged,
}: {
  l: Loan;
  showBorrower?: boolean;
  onChanged: () => Promise<void>;
}) {
  const [losing, setLosing] = useState(false);
  const [amount, setAmount] = useState("");
  const { busy, run } = useAction();
  const act = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb(path, { method: "POST", body }), ok);
    if (r !== undefined) {
      setLosing(false);
      await onChanged();
    }
  };
  return (
    <li className="space-y-2 rounded-xl bg-black/[0.03] p-3 text-sm">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-44 flex-1">
          <p className="font-medium">
            {l.title} <span className="text-ink-muted">({l.accessionNo})</span>
          </p>
          <p className="text-ink-muted text-xs">
            {showBorrower ? `${l.borrower} · ` : ""}
            lent {day(l.issuedOn)} · due {day(l.dueOn)}
            {l.renewals ? ` · renewed ${l.renewals}` : ""}
          </p>
        </div>
        {l.daysLate > 0 && (
          <Badge tone="red">
            {l.daysLate} {l.daysLate === 1 ? "day" : "days"} late
            {l.finePaise ? ` · ${rupees(l.finePaise)}` : ""}
          </Badge>
        )}
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <Btn
          size="sm"
          busy={busy === `library/loans/${l.id}/renew`}
          aria-label={`Renew ${l.accessionNo}`}
          onClick={() => void act(`library/loans/${l.id}/renew`, {}, "Renewed")}
        >
          Renew
        </Btn>
        {!losing ? (
          <Btn
            size="sm"
            variant="ghost"
            aria-label={`Record ${l.accessionNo} as lost`}
            onClick={() => setLosing(true)}
          >
            Lost
          </Btn>
        ) : (
          <>
            <input
              aria-label={`Amount to pay for ${l.accessionNo} in rupees`}
              placeholder="Amount to pay (₹)"
              type="number"
              min={0}
              className={`${inputCls} max-w-44`}
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
            />
            <Btn
              size="sm"
              variant="danger"
              onClick={() =>
                void act(
                  `library/loans/${l.id}/lost`,
                  { amountPaise: toPaise(amount) },
                  "Recorded as lost",
                )
              }
            >
              Confirm lost
            </Btn>
            <Btn size="sm" variant="ghost" onClick={() => setLosing(false)}>
              Cancel
            </Btn>
          </>
        )}
      </div>
    </li>
  );
}
