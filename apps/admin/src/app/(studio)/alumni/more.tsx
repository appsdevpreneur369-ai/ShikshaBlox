"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import { dayText, PupilPicker, RecordForm, rupees, type Pupil } from "@/components/forms";
import type { Home, Send } from "./types";

export function Mentoring({ h, send }: { h: Home; send: Send }) {
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const mentors = h.alumni.filter((a) => a.status === "VERIFIED");
  return (
    <div className="space-y-3">
      <Card className="space-y-3">
        <h2 className="font-semibold">Pair a student with a mentor</h2>
        <PupilPicker onPick={setPupil} />
        {pupil && (
          <RecordForm
            key={pupil.id}
            title={pupil.name}
            submit="Start pairing"
            fields={[
              {
                name: "alumId",
                label: "Mentor",
                type: "select",
                required: true,
                options: mentors.map((a) => [
                  a.id,
                  `${a.name} (${a.batchYear})${a.mentoringAreas ? ` · ${a.mentoringAreas}` : ""}`,
                ]),
              },
              { name: "topic", label: "About", required: true, maxLength: 200 },
            ]}
            onSubmit={async (v) => {
              if (await send("alumni/mentoring", { ...v, studentId: pupil.id }, "Paired"))
                setPupil(null);
            }}
            onCancel={() => setPupil(null)}
          />
        )}
        <p className="text-ink-muted text-xs">
          Arrange meetings through the school. Do not give a child&apos;s contact details to a
          mentor, and follow the safeguarding rules.
        </p>
      </Card>
      {h.mentoring.length === 0 && <Empty>No pairings yet.</Empty>}
      {h.mentoring.map((m) => (
        <Card key={m.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">
              {m.student} with {m.alumnus}
            </span>
            <span className="text-ink-muted block text-xs">
              {m.topic} · from {dayText(m.startedOn)}
              {m.endedOn ? ` to ${dayText(m.endedOn)}` : ""}
            </span>
          </span>
          {!m.endedOn && (
            <Btn
              size="sm"
              aria-label={`End pairing of ${m.student}`}
              onClick={() => void send(`alumni/mentoring/${m.id}/end`, {}, "Ended")}
            >
              End
            </Btn>
          )}
        </Card>
      ))}
    </div>
  );
}

export function Gifts({ h, send }: { h: Home; send: Send }) {
  return (
    <div className="space-y-3">
      <Card className="p-3 text-sm">
        <p className="text-2xl font-bold">{rupees(h.receivedPaise)}</p>
        <p className="text-ink-muted">
          Received. This is a record only: money is collected and receipted outside ShikshaBlox.
          Check tax and foreign-contribution rules with your accountant.
        </p>
      </Card>
      <RecordForm
        title="Record a gift or pledge"
        submit="Save"
        initial={{ status: "PLEDGED" }}
        fields={[
          { name: "donor", label: "From", required: true, maxLength: 120 },
          { name: "amountPaise", label: "Amount (₹)", type: "money", required: true },
          { name: "purpose", label: "For", required: true, maxLength: 200 },
          {
            name: "status",
            label: "Status",
            type: "select",
            required: true,
            options: [
              ["PLEDGED", "Promised"],
              ["RECEIVED", "Received"],
            ],
          },
          { name: "reference", label: "Receipt or transaction reference", maxLength: 120 },
        ]}
        onSubmit={(v) => send("alumni/gifts", v, "Saved")}
      />
      {h.gifts.map((g) => (
        <Card key={g.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className={`font-medium ${g.status === "CANCELLED" ? "line-through" : ""}`}>
              {g.donor} · {rupees(g.amountPaise)}
            </span>
            <span className="text-ink-muted block text-xs">
              {g.purpose}
              {g.receivedOn ? ` · received ${dayText(g.receivedOn)}` : ""}
              {g.reference ? ` · ${g.reference}` : ""}
            </span>
          </span>
          <Badge
            tone={g.status === "RECEIVED" ? "green" : g.status === "PLEDGED" ? "amber" : "gray"}
          >
            {g.status === "RECEIVED"
              ? "Received"
              : g.status === "PLEDGED"
                ? "Promised"
                : "Cancelled"}
          </Badge>
          {g.status === "PLEDGED" && (
            <Btn
              size="sm"
              aria-label={`Mark gift of ${g.donor} received`}
              onClick={() => void send(`alumni/gifts/${g.id}/received`, {}, "Saved")}
            >
              Received
            </Btn>
          )}
          {g.status !== "CANCELLED" && (
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Cancel gift of ${g.donor}`}
              onClick={() => void send(`alumni/gifts/${g.id}/cancel`, {}, "Cancelled")}
            >
              Cancel
            </Btn>
          )}
        </Card>
      ))}
    </div>
  );
}
