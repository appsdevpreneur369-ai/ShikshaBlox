"use client";

import { useState } from "react";
import { Btn, Card, Empty } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import type { Home, Send } from "./types";

export function Approvals({ home, send }: { home: Home; send: Send }) {
  const [returning, setReturning] = useState<string | null>(null);
  if (home.waiting.length === 0) return <Empty>Nothing is waiting for approval.</Empty>;
  return (
    <div className="space-y-3">
      {home.waiting.map((w) => {
        const prediction = w.kind === "prediction";
        const path = `programmes/${prediction ? "predictions" : "results"}/${w.id}/decide`;
        return (
          <Card key={w.id} className="space-y-2 p-3 text-sm">
            <p className="font-medium">
              {w.student} · {w.course} ·{" "}
              {prediction ? `predicted ${w.grade}` : `${w.term}: ${w.grade ?? "report"}`}
            </p>
            <p className="text-ink-muted text-xs">
              {w.by ?? "Staff"}
              {w.detail ? `: ${w.detail}` : ""}
            </p>
            <div className="flex gap-2">
              <Btn
                size="sm"
                variant="success"
                aria-label={`Approve ${w.kind} for ${w.student}, ${w.course}`}
                onClick={() => void send(path, "POST", { approve: true }, "Approved")}
              >
                Approve
              </Btn>
              {prediction && (
                <Btn size="sm" onClick={() => setReturning(w.id)}>
                  Return
                </Btn>
              )}
            </div>
            {returning === w.id && (
              <RecordForm
                submit="Return to teacher"
                fields={[{ name: "note", label: "Why?", required: true, maxLength: 500 }]}
                onSubmit={async (v) => {
                  if (await send(path, "POST", { ...v, approve: false }, "Returned"))
                    setReturning(null);
                }}
                onCancel={() => setReturning(null)}
              />
            )}
          </Card>
        );
      })}
    </div>
  );
}
