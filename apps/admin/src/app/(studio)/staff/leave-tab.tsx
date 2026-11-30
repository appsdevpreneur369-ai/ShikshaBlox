"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { range, type Application } from "./types";

export function LeaveTab() {
  const [status, setStatus] = useState("PENDING");
  const [rows, setRows] = useState<Application[] | null>(null);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("list", () => sb<Application[]>(`hr/leave?status=${status}`))) ?? []);
  }, [status, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  const act = async (key: string, path: string, body: unknown, ok: string) => {
    const r = await run(key, () => sb(path, { method: "POST", body }), ok);
    if (r !== undefined) await load();
  };
  return (
    <div className="space-y-4">
      <select
        aria-label="Show"
        className={`${inputCls} w-auto!`}
        value={status}
        onChange={(e) => setStatus(e.target.value)}
      >
        <option value="PENDING">Waiting for approval</option>
        <option value="APPROVED">Approved</option>
        <option value="REJECTED">Not approved</option>
        <option value="CANCELLED">Withdrawn</option>
      </select>
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>Nothing here.</Empty>
      ) : (
        <ul className="space-y-3">
          {rows.map((a) => (
            <li key={a.id}>
              <Card className="space-y-2">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="text-sm">
                    <p className="font-semibold">{a.staffName}</p>
                    <p>
                      {a.type} · {range(a.from, a.to)} · {a.days} day(s)
                      {a.halfDay ? " (half day)" : ""}
                    </p>
                    <p className="text-ink-muted text-xs">
                      {a.reason}
                      {a.decidedBy ? ` · decided by ${a.decidedBy}` : ""}
                      {a.decisionNote ? ` · ${a.decisionNote}` : ""}
                    </p>
                  </div>
                  {!a.paid && <Badge tone="amber">Unpaid</Badge>}
                </div>
                {a.status === "PENDING" && (
                  <div className="flex flex-wrap items-center gap-2">
                    <input
                      aria-label={`Note for ${a.staffName}`}
                      placeholder="Note (optional)"
                      maxLength={200}
                      className={`${inputCls} max-w-xs`}
                      value={notes[a.id] ?? ""}
                      onChange={(e) => setNotes({ ...notes, [a.id]: e.target.value })}
                    />
                    <Btn
                      size="sm"
                      variant="success"
                      busy={busy === a.id}
                      aria-label={`Approve leave of ${a.staffName}`}
                      onClick={() =>
                        void act(
                          a.id,
                          `hr/leave/${a.id}/decision`,
                          { decision: "APPROVED", note: notes[a.id] || null },
                          "Leave approved",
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
                          a.id,
                          `hr/leave/${a.id}/decision`,
                          { decision: "REJECTED", note: notes[a.id] || null },
                          "Leave not approved",
                        )
                      }
                    >
                      Reject
                    </Btn>
                  </div>
                )}
                {a.status === "APPROVED" && (
                  <Btn
                    size="sm"
                    variant="ghost"
                    aria-label={`Withdraw leave of ${a.staffName}`}
                    onClick={() =>
                      void act(a.id, `hr/leave/${a.id}/withdraw`, {}, "Leave withdrawn")
                    }
                  >
                    Withdraw this leave
                  </Btn>
                )}
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
