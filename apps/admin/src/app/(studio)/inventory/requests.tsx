"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import { dayText, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { REQUEST_STATUS, type Mine, type Request } from "./types";

function RequestCard({ r, children }: { r: Request; children?: React.ReactNode }) {
  return (
    <Card className="space-y-2 p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">
          {r.number} · {r.reason}
        </span>
        <Badge
          tone={r.status === "SUBMITTED" ? "amber" : r.status === "APPROVED" ? "blue" : "gray"}
        >
          {REQUEST_STATUS[r.status]}
        </Badge>
      </p>
      <p className="text-ink-muted text-xs">
        {r.requestedBy}
        {r.neededBy ? ` · needed by ${dayText(r.neededBy)}` : ""}
      </p>
      <ul>
        {r.lines.map((l) => (
          <li key={l.id}>
            {l.quantity} × {l.description}
            {l.issued ? ` · ${l.issued} handed out` : ""}
            {l.inStock != null && r.status !== "DONE" ? ` · ${l.inStock} in stock` : ""}
          </li>
        ))}
      </ul>
      {r.decisionNote && <p>Note: {r.decisionNote}</p>}
      {children}
    </Card>
  );
}

type Line = { itemId: string; description: string; quantity: string };
const blank: Line = { itemId: "", description: "", quantity: "1" };

export function MyRequests() {
  const { data, error, setData } = useLoad<Mine>("inventory/my-requests");
  const [lines, setLines] = useState<Line[]>([blank]);
  const [reason, setReason] = useState("");
  const [needed, setNeeded] = useState("");
  const { busy, run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const change = (i: number, part: Partial<Line>) =>
    setLines(lines.map((l, n) => (n === i ? { ...l, ...part } : l)));
  return (
    <div className="space-y-4">
      <Card>
        <form
          className="space-y-3"
          aria-label="Ask for things"
          onSubmit={async (e) => {
            e.preventDefault();
            const r = await run(
              "ask",
              () =>
                sb<Mine>("inventory/my-requests", {
                  body: {
                    reason,
                    neededBy: needed || null,
                    lines: lines.map((l) => ({
                      itemId: l.itemId || null,
                      description: l.description || null,
                      quantity: Number(l.quantity),
                    })),
                  },
                }),
              "Request sent",
            );
            if (r) {
              setData(r);
              setLines([blank]);
              setReason("");
              setNeeded("");
            }
          }}
        >
          <Field label="What is it for?">
            <input
              className={inputCls}
              required
              maxLength={500}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </Field>
          {lines.map((l, i) => (
            <div key={i} className="grid gap-2 sm:grid-cols-[2fr_2fr_1fr]">
              <Field label={`Item ${i + 1}`}>
                <select
                  className={inputCls}
                  value={l.itemId}
                  onChange={(e) => change(i, { itemId: e.target.value })}
                >
                  <option value="">Something not on the list</option>
                  {data.items.map((x) => (
                    <option key={x.id} value={x.id}>
                      {x.name} ({x.unit})
                    </option>
                  ))}
                </select>
              </Field>
              {l.itemId ? (
                <span />
              ) : (
                <Field label="Describe it">
                  <input
                    className={inputCls}
                    required
                    maxLength={200}
                    value={l.description}
                    onChange={(e) => change(i, { description: e.target.value })}
                  />
                </Field>
              )}
              <Field label="How many">
                <input
                  className={inputCls}
                  type="number"
                  min={1}
                  required
                  value={l.quantity}
                  onChange={(e) => change(i, { quantity: e.target.value })}
                />
              </Field>
            </div>
          ))}
          <Field label="Needed by (optional)">
            <input
              className={inputCls}
              type="date"
              value={needed}
              onChange={(e) => setNeeded(e.target.value)}
            />
          </Field>
          <div className="flex flex-wrap gap-2">
            <Btn onClick={() => setLines([...lines, blank])}>Add another item</Btn>
            <Btn type="submit" variant="primary" busy={busy === "ask"}>
              Send request
            </Btn>
          </div>
        </form>
      </Card>
      {data.requests.map((r) => (
        <RequestCard key={r.id} r={r} />
      ))}
    </div>
  );
}

export function Requests({ manage, approve }: { manage: boolean; approve: boolean }) {
  const { data, error, setData } = useLoad<Request[]>("inventory/requests");
  const [refusing, setRefusing] = useState<string | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const send = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Request[]>(path, { body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  if (data.length === 0) return <Empty>No requests.</Empty>;
  return (
    <div className="space-y-2">
      {data.map((r) => (
        <RequestCard key={r.id} r={r}>
          <div className="flex flex-wrap gap-2">
            {r.status === "SUBMITTED" && approve && (
              <>
                <Btn
                  size="sm"
                  variant="success"
                  aria-label={`Approve ${r.number}`}
                  onClick={() =>
                    void send(`inventory/requests/${r.id}/decide`, { approve: true }, "Approved")
                  }
                >
                  Approve
                </Btn>
                <Btn size="sm" onClick={() => setRefusing(r.id)}>
                  Refuse
                </Btn>
              </>
            )}
            {r.status === "APPROVED" && manage && (
              <>
                <Btn
                  size="sm"
                  variant="primary"
                  aria-label={`Hand out ${r.number}`}
                  onClick={() =>
                    void send(`inventory/requests/${r.id}/issue`, {}, "Handed out from stock")
                  }
                >
                  Hand out from stock
                </Btn>
                <Btn
                  size="sm"
                  onClick={() => void send(`inventory/requests/${r.id}/done`, {}, "Closed")}
                >
                  Close
                </Btn>
              </>
            )}
          </div>
          {refusing === r.id && (
            <RecordForm
              submit="Refuse request"
              fields={[{ name: "note", label: "Why?", required: true, wide: true }]}
              onSubmit={async (v) => {
                if (
                  await send(
                    `inventory/requests/${r.id}/decide`,
                    { approve: false, ...v },
                    "Refused",
                  )
                )
                  setRefusing(null);
              }}
              onCancel={() => setRefusing(null)}
            />
          )}
        </RequestCard>
      ))}
    </div>
  );
}
