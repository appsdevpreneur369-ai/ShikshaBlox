"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, useAction } from "@/components/kit";
import {
  options,
  PupilPicker,
  RecordForm,
  rupees,
  timeText,
  useLoad,
  type Pupil,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import type { Send } from "./hostel-page";
import { MESS, type Home, type Message } from "./types";

export function Boarders({ h, send }: { h: Home; send: Send }) {
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [talking, setTalking] = useState<string | null>(null);
  const rooms = h.houses.flatMap((x) =>
    x.rooms
      .filter((r) => r.taken < r.beds)
      .map((r) => [r.id, `${x.name} ${r.name} (${r.beds - r.taken} free)`] as const),
  );
  return (
    <div className="space-y-3">
      {h.manager && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Give a bed</h2>
          <PupilPicker onPick={setPupil} />
          {pupil && (
            <RecordForm
              key={pupil.id}
              title={pupil.name}
              submit="Admit to the hostel"
              initial={{ mess: "VEGETARIAN", bed: 1 }}
              fields={[
                { name: "roomId", label: "Room", type: "select", required: true, options: rooms },
                { name: "bed", label: "Bed number", type: "number", required: true },
                { name: "monthlyPaise", label: "Monthly charge (₹)", type: "money" },
                { name: "mess", label: "Mess", type: "select", options: options(MESS) },
              ]}
              onSubmit={async (v) => {
                if (await send("hostel/boarders", { ...v, studentId: pupil.id }, "Admitted"))
                  setPupil(null);
              }}
              onCancel={() => setPupil(null)}
            />
          )}
        </Card>
      )}
      {h.boarders.length === 0 && <Empty>No boarders yet.</Empty>}
      {h.boarders.map((b) => (
        <Card key={b.studentId} className="space-y-2 p-3 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-40 flex-1">
              <span className="font-medium">
                {b.name} {b.classLabel ? `· ${b.classLabel}` : ""}
              </span>
              <span className="text-ink-muted block text-xs">
                {b.hostel} {b.room}, bed {b.bed} · {MESS[b.mess]}
                {b.monthlyPaise ? ` · ${rupees(b.monthlyPaise)} a month` : ""}
              </span>
            </span>
            {b.away && <Badge tone="amber">Out</Badge>}
            <Btn
              size="sm"
              aria-label={`Messages of ${b.name}`}
              onClick={() => setTalking(talking === b.studentId ? null : b.studentId)}
            >
              Messages
            </Btn>
            {h.manager && !b.away && (
              <Btn
                size="sm"
                aria-label={`${b.name} leaves the hostel`}
                onClick={() =>
                  void send(`hostel/boarders/${b.studentId}/leave`, {}, "Boarding ended")
                }
              >
                Leaves hostel
              </Btn>
            )}
          </div>
          {talking === b.studentId && <Thread studentId={b.studentId} />}
        </Card>
      ))}
    </div>
  );
}

function Thread({ studentId }: { studentId: string }) {
  const path = `hostel/boarders/${studentId}/messages`;
  const { data, setData } = useLoad<Message[]>(path);
  const { run } = useAction();
  return (
    <div className="space-y-2">
      <RecordForm
        submit="Send to the family"
        fields={[
          { name: "body", label: "Message", type: "textarea", required: true, maxLength: 1000 },
        ]}
        onSubmit={async (v) => {
          const r = await run("send", () => sb<Message[]>(path, { body: v }), "Sent");
          if (r) setData(r);
          return r !== undefined;
        }}
      />
      {(data ?? []).map((m) => (
        <p key={m.id} className={m.fromSchool ? "" : "font-medium"}>
          <span className="text-ink-muted block text-xs">
            {m.fromSchool ? m.author : `${m.author} (family)`} · {timeText(m.sentAt)}
          </span>
          {m.body}
        </p>
      ))}
    </div>
  );
}
