"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import {
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
  type Option,
  type Pupil,
} from "@/components/forms";
import type { Home, Send } from "./types";

const STATUS: Record<string, string> = {
  OFFERED: "Waiting",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
  WITHDRAWN: "Withdrawn",
};

export function Transfers({ h, send }: { h: Home; send: Send }) {
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [answering, setAnswering] = useState<{ id: string; accept: boolean } | null>(null);
  const { data: sections } = useLoad<Option[]>(answering?.accept ? "lookup/sections" : null);
  return (
    <div className="space-y-3">
      {h.campuses.length > 0 && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Offer a student to another campus</h2>
          <p className="text-ink-muted text-sm">
            The other school receives the name, class, date of birth and parents&apos; contacts.
            Health, fee and behaviour records are not sent.
          </p>
          <PupilPicker onPick={setPupil} />
          {pupil && (
            <RecordForm
              key={pupil.id}
              title={pupil.name}
              submit="Send offer"
              fields={[
                {
                  name: "toOrganization",
                  label: "To campus",
                  type: "select",
                  required: true,
                  options: h.campuses.map((c) => [c.organizationId, c.name]),
                },
              ]}
              onSubmit={async (v) => {
                if (
                  await send("group/transfers", "POST", { ...v, studentId: pupil.id }, "Offer sent")
                )
                  setPupil(null);
              }}
              onCancel={() => setPupil(null)}
            />
          )}
        </Card>
      )}
      {h.transfers.length === 0 && <Empty>No transfers.</Empty>}
      {h.transfers.map((x) => (
        <Card key={x.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">
              {x.studentName}: {x.from} → {x.to}
            </span>
            <Badge tone={x.status === "OFFERED" ? "amber" : "gray"}>{STATUS[x.status]}</Badge>
          </p>
          <p className="text-ink-muted text-xs">{timeText(x.offeredAt)}</p>
          {x.details && (
            <p>
              {x.details.grade} ·{" "}
              {x.details.guardians.map((g) => `${g.name} ${g.phone}`).join(", ")}
            </p>
          )}
          {x.reply && <p>Reply: {x.reply}</p>}
          {x.status === "OFFERED" && !x.incoming && (
            <Btn
              size="sm"
              aria-label={`Withdraw offer of ${x.studentName}`}
              onClick={() => void send(`group/transfers/${x.id}/withdraw`, "POST", {}, "Withdrawn")}
            >
              Withdraw
            </Btn>
          )}
          {x.status === "OFFERED" && x.incoming && answering?.id !== x.id && (
            <div className="flex gap-2">
              <Btn
                size="sm"
                variant="success"
                aria-label={`Accept ${x.studentName}`}
                onClick={() => setAnswering({ id: x.id, accept: true })}
              >
                Accept
              </Btn>
              <Btn size="sm" onClick={() => setAnswering({ id: x.id, accept: false })}>
                Decline
              </Btn>
            </div>
          )}
          {answering?.id === x.id && x.status === "OFFERED" && (
            <RecordForm
              key={String(answering.accept)}
              submit={answering.accept ? "Admit the student" : "Decline"}
              fields={
                answering.accept
                  ? [
                      {
                        name: "sectionId",
                        label: "Into which class",
                        type: "select",
                        required: true,
                        options: (sections ?? []).map((s) => [s.id, s.label]),
                      },
                    ]
                  : [{ name: "reply", label: "Why not?", required: true, wide: true }]
              }
              onSubmit={async (v) => {
                if (
                  await send(
                    `group/transfers/${x.id}/respond`,
                    "POST",
                    { ...v, accept: answering.accept },
                    "Done",
                  )
                )
                  setAnswering(null);
              }}
              onCancel={() => setAnswering(null)}
            />
          )}
        </Card>
      ))}
    </div>
  );
}
