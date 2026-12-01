"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import { RecordForm, timeText, type FieldDef } from "@/components/forms";
import type { Send } from "./hostel-page";
import { OUTING, type Home } from "./types";

export function Outings({ h, send }: { h: Home; send: Send }) {
  const [form, setForm] = useState<"outing" | "visitor" | null>(null);
  const [refusing, setRefusing] = useState<string | null>(null);
  const boarder: FieldDef = {
    name: "studentId",
    label: "Boarder",
    type: "select",
    required: true,
    options: h.boarders.map((b) => [b.studentId, `${b.name} (${b.room})`]),
  };
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-2">
        <Btn onClick={() => setForm("outing")}>New outing</Btn>
        <Btn onClick={() => setForm("visitor")}>A visitor has arrived</Btn>
      </div>
      {form === "outing" && (
        <RecordForm
          submit="Save outing"
          fields={[
            boarder,
            { name: "leavesAt", label: "Leaves", type: "datetime", required: true },
            { name: "returnsAt", label: "Returns", type: "datetime", required: true },
            { name: "goingWith", label: "Going with", required: true, maxLength: 120 },
            { name: "reason", label: "Reason", required: true, maxLength: 300, wide: true },
          ]}
          onSubmit={async (v) => {
            if (await send("hostel/outings", v, "Outing saved")) setForm(null);
          }}
          onCancel={() => setForm(null)}
        />
      )}
      {form === "visitor" && (
        <RecordForm
          submit="Record visitor"
          fields={[
            boarder,
            { name: "visitor", label: "Visitor's name", required: true, maxLength: 120 },
            { name: "relation", label: "Relation", required: true, maxLength: 60 },
            { name: "note", label: "Note", maxLength: 300 },
          ]}
          onSubmit={async (v) => {
            if (await send("hostel/visitors", v, "Recorded")) setForm(null);
          }}
          onCancel={() => setForm(null)}
        />
      )}
      <h2 className="text-lg font-semibold">Outings</h2>
      {h.outings.length === 0 && <Empty>No outings waiting or in progress.</Empty>}
      {h.outings.map((o) => (
        <Card key={o.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">{o.studentName}</span>
            <Badge tone={o.overdue ? "red" : o.status === "REQUESTED" ? "amber" : "blue"}>
              {o.overdue ? "Overdue" : OUTING[o.status]}
            </Badge>
          </p>
          <p>
            {timeText(o.leavesAt)} to {timeText(o.returnsAt)} · with {o.goingWith}
          </p>
          <p className="text-ink-muted">{o.reason}</p>
          <div className="flex flex-wrap gap-2">
            {o.status === "REQUESTED" && (
              <>
                <Btn
                  size="sm"
                  variant="success"
                  aria-label={`Approve outing of ${o.studentName}`}
                  onClick={() => void send(`hostel/outings/${o.id}/approve`, {}, "Approved")}
                >
                  Approve
                </Btn>
                <Btn size="sm" onClick={() => setRefusing(o.id)}>
                  Refuse
                </Btn>
              </>
            )}
            {o.status === "APPROVED" && (
              <Btn
                size="sm"
                variant="primary"
                aria-label={`${o.studentName} is leaving`}
                onClick={() => void send(`hostel/outings/${o.id}/out`, {}, "Signed out")}
              >
                Leaving now
              </Btn>
            )}
            {o.status === "OUT" && (
              <Btn
                size="sm"
                variant="success"
                aria-label={`${o.studentName} is back`}
                onClick={() => void send(`hostel/outings/${o.id}/back`, {}, "Signed in")}
              >
                Back now
              </Btn>
            )}
          </div>
          {refusing === o.id && (
            <RecordForm
              submit="Refuse outing"
              fields={[{ name: "reply", label: "Why?", required: true, wide: true }]}
              onSubmit={async (v) => {
                if (await send(`hostel/outings/${o.id}/reject`, v, "Refused")) setRefusing(null);
              }}
              onCancel={() => setRefusing(null)}
            />
          )}
        </Card>
      ))}
      <h2 className="text-lg font-semibold">Visitors</h2>
      {h.visitors.length === 0 && <Empty>No recent visitors.</Empty>}
      {h.visitors.map((v) => (
        <Card key={v.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">
              {v.visitor} ({v.relation})
            </span>
            <span className="text-ink-muted block text-xs">
              for {v.studentName} · {timeText(v.arrivedAt)}
              {v.leftAt ? ` to ${timeText(v.leftAt)}` : ""}
            </span>
          </span>
          {!v.leftAt && (
            <Btn
              size="sm"
              aria-label={`${v.visitor} has left`}
              onClick={() => void send(`hostel/visitors/${v.id}/left`, {}, "Recorded")}
            >
              Has left
            </Btn>
          )}
        </Card>
      ))}
    </div>
  );
}
