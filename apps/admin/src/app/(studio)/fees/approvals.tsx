"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  MODE_LABEL,
  money,
  type Can,
  type Concession,
  type Mode,
  type Overview,
  type Refund,
} from "./types";

export function Approvals({ ov, can }: { ov: Overview; can: Can }) {
  const [concessions, setConcessions] = useState<Concession[] | null>(null);
  const [approved, setApproved] = useState<Concession[]>([]);
  const [refunds, setRefunds] = useState<Refund[] | null>(null);
  const [paying, setPaying] = useState<{ id: string; mode: Mode; reference: string } | null>(null);
  const { busy, run } = useAction();
  const hasC = ov.features.includes("concessions");
  const hasR = ov.features.includes("refunds");

  const load = useCallback(async () => {
    if (hasC) {
      setConcessions(
        (await run("c", () => sb<Concession[]>("fees/concessions?status=PENDING"))) ?? [],
      );
      setApproved(
        (await run("a", () => sb<Concession[]>("fees/concessions?status=APPROVED"))) ?? [],
      );
    }
    if (hasR) setRefunds((await run("r", () => sb<Refund[]>("fees/refunds"))) ?? []);
  }, [hasC, hasR, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  const act = async (key: string, path: string, body: unknown, ok: string) => {
    const r = await run(key, () => sb(path, { body }), ok);
    if (r !== undefined) {
      setPaying(null);
      await load();
    }
  };
  const describe = (c: Concession) =>
    `${c.percent ? `${c.percent}%` : money(c.amountPaise ?? 0)} on ${c.head ?? "all fees"} · ${c.kind.toLowerCase()}`;

  return (
    <div className="space-y-6">
      {hasC && (
        <section aria-labelledby="con-h" className="space-y-3">
          <h2 id="con-h" className="text-lg font-semibold">
            Concessions waiting for approval
          </h2>
          {!concessions ? (
            <Loading />
          ) : concessions.length === 0 ? (
            <Empty>Nothing is waiting.</Empty>
          ) : (
            concessions.map((c) => (
              <Card key={c.id} className="flex flex-wrap items-center justify-between gap-3">
                <span className="text-sm">
                  <span className="block font-semibold">{c.studentName}</span>
                  {describe(c)}
                  <span className="text-ink-muted block text-xs">
                    {c.reason}
                    {c.requestedBy ? ` · asked by ${c.requestedBy}` : ""}
                  </span>
                </span>
                {can.approve ? (
                  <span className="flex gap-2">
                    <Btn
                      size="sm"
                      variant="success"
                      busy={busy === c.id}
                      aria-label={`Approve concession for ${c.studentName}`}
                      onClick={() =>
                        void act(
                          c.id,
                          `fees/concessions/${c.id}/decision`,
                          { decision: "APPROVED" },
                          "Concession approved",
                        )
                      }
                    >
                      Approve
                    </Btn>
                    <Btn
                      size="sm"
                      variant="danger"
                      onClick={() =>
                        void act(
                          c.id,
                          `fees/concessions/${c.id}/decision`,
                          { decision: "REJECTED" },
                          "Concession rejected",
                        )
                      }
                    >
                      Reject
                    </Btn>
                  </span>
                ) : (
                  <Badge tone="amber">Waiting for the school admin</Badge>
                )}
              </Card>
            ))
          )}
          {approved.length > 0 && (
            <details>
              <summary className="cursor-pointer text-sm font-semibold">
                Approved concessions ({approved.length})
              </summary>
              <ul className="mt-2 divide-y divide-black/5 rounded-2xl bg-white ring-1 ring-black/5">
                {approved.map((c) => (
                  <li key={c.id} className="flex flex-wrap items-center gap-3 px-4 py-2 text-sm">
                    <span className="min-w-[12rem] flex-1">
                      {c.studentName} · {describe(c)}
                      {c.decidedBy ? ` · by ${c.decidedBy}` : ""}
                    </span>
                    {can.approve && (
                      <Btn
                        size="sm"
                        variant="ghost"
                        aria-label={`Withdraw concession for ${c.studentName}`}
                        onClick={() =>
                          void act(
                            c.id,
                            `fees/concessions/${c.id}/decision`,
                            { decision: "REVOKED" },
                            "Concession withdrawn",
                          )
                        }
                      >
                        Withdraw
                      </Btn>
                    )}
                  </li>
                ))}
              </ul>
            </details>
          )}
        </section>
      )}
      {hasR && (
        <section aria-labelledby="ref-h" className="space-y-3">
          <h2 id="ref-h" className="text-lg font-semibold">
            Refunds
          </h2>
          {!refunds ? (
            <Loading />
          ) : refunds.length === 0 ? (
            <Empty>No refunds. Start one from a student&apos;s receipt.</Empty>
          ) : (
            refunds.map((r) => (
              <Card key={r.id} className="space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <span className="text-sm">
                    <span className="block font-semibold">
                      {r.studentName} · {money(r.amountPaise)}
                    </span>
                    Receipt {r.receiptNo} · {r.reason}
                    <span className="text-ink-muted block text-xs">
                      {r.requestedBy ? `asked by ${r.requestedBy}` : ""}
                      {r.creditNoteNo ? ` · credit note ${r.creditNoteNo}` : ""}
                    </span>
                  </span>
                  <span className="flex flex-wrap items-center gap-2">
                    <Badge
                      tone={
                        r.status === "PAID"
                          ? "green"
                          : r.status === "REJECTED"
                            ? "gray"
                            : r.status === "APPROVED"
                              ? "blue"
                              : "amber"
                      }
                    >
                      {r.status.toLowerCase()}
                    </Badge>
                    {r.status === "REQUESTED" && can.approve && (
                      <>
                        <Btn
                          size="sm"
                          variant="success"
                          aria-label={`Approve refund for ${r.studentName}`}
                          onClick={() =>
                            void act(
                              r.id,
                              `fees/refunds/${r.id}/decision`,
                              { decision: "APPROVED" },
                              "Refund approved",
                            )
                          }
                        >
                          Approve
                        </Btn>
                        <Btn
                          size="sm"
                          variant="danger"
                          onClick={() =>
                            void act(
                              r.id,
                              `fees/refunds/${r.id}/decision`,
                              { decision: "REJECTED" },
                              "Refund rejected",
                            )
                          }
                        >
                          Reject
                        </Btn>
                      </>
                    )}
                    {r.status === "APPROVED" && can.manage && (
                      <Btn
                        size="sm"
                        onClick={() => setPaying({ id: r.id, mode: "CASH", reference: "" })}
                      >
                        Record payout
                      </Btn>
                    )}
                  </span>
                </div>
                {paying?.id === r.id && (
                  <div className="flex flex-wrap items-end gap-2">
                    <Field label="Paid by">
                      <select
                        className={inputCls}
                        value={paying.mode}
                        onChange={(e) => setPaying({ ...paying, mode: e.target.value as Mode })}
                      >
                        {Object.entries(MODE_LABEL).map(([k, v]) => (
                          <option key={k} value={k}>
                            {v}
                          </option>
                        ))}
                      </select>
                    </Field>
                    <Field label="Reference">
                      <input
                        className={inputCls}
                        maxLength={80}
                        value={paying.reference}
                        onChange={(e) => setPaying({ ...paying, reference: e.target.value })}
                      />
                    </Field>
                    <Btn
                      variant="primary"
                      size="sm"
                      disabled={paying.mode !== "CASH" && !paying.reference.trim()}
                      onClick={() =>
                        void act(
                          r.id,
                          `fees/refunds/${r.id}/pay`,
                          { mode: paying.mode, reference: paying.reference || null },
                          "Refund recorded as paid",
                        )
                      }
                    >
                      Confirm payout
                    </Btn>
                  </div>
                )}
              </Card>
            ))
          )}
        </section>
      )}
    </div>
  );
}
