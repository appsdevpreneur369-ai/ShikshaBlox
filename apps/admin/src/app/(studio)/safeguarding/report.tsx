"use client";

import { useState } from "react";
import { Badge, Btn, Card, useAction } from "@/components/kit";
import {
  options,
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
  type Pupil,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { CATEGORY, DUTY, URGENCY, type Home, type Person } from "./types";

export function Report({ home, onChange }: { home: Home; onChange: (h: Home) => void }) {
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [sent, setSent] = useState(false);
  const { data: people } = useLoad<Person[]>("safeguarding/people");
  const { busy, run } = useAction();
  const lead = home.contacts.find((c) => c.duty === "LEAD");
  return (
    <div className="space-y-4">
      <Card className="space-y-1 border-l-4 border-red-600 p-4 text-sm">
        <p className="font-semibold">If a child is in danger now, do not wait for this form.</p>
        <p>
          {lead
            ? `Tell ${lead.name} in person or by telephone${lead.phone ? ` (${lead.phone})` : ""}.`
            : "Tell the head of the school in person. No safeguarding lead has been appointed yet."}{" "}
          Police: 112. Childline: 1098.
        </p>
        {home.contacts
          .filter((c) => c !== lead)
          .map((c) => (
            <p key={c.name} className="text-ink-muted">
              {DUTY[c.duty]}: {c.name} {c.phone}
            </p>
          ))}
      </Card>

      {home.policy && (
        <Card className="space-y-2 p-4 text-sm">
          <details>
            <summary className="cursor-pointer font-semibold">
              {home.policy.title} (version {home.policy.version})
            </summary>
            <p className="mt-2 whitespace-pre-wrap">{home.policy.body}</p>
          </details>
          {home.policy.acknowledged ? (
            <Badge tone="green">You have acknowledged this version</Badge>
          ) : (
            <Btn
              size="sm"
              variant="primary"
              busy={busy === "ack"}
              onClick={async () => {
                const r = await run(
                  "ack",
                  () =>
                    sb<Home>("safeguarding/policy/acknowledge", {
                      body: { version: home.policy!.version },
                    }),
                  "Thank you",
                );
                if (r) onChange(r);
              }}
            >
              I have read and will follow this policy
            </Btn>
          )}
        </Card>
      )}

      {sent && (
        <p role="status" className="font-semibold text-emerald-700">
          Your report has reached the safeguarding team. Speak to the lead if it is urgent.
        </p>
      )}
      <Card className="space-y-3">
        <h2 className="font-semibold">Which child?</h2>
        <PupilPicker onPick={setPupil} />
        {pupil && (
          <p className="text-sm font-medium">
            {pupil.name} {pupil.classLabel}{" "}
            <button type="button" className="text-primary underline" onClick={() => setPupil(null)}>
              change
            </button>
          </p>
        )}
      </Card>
      <RecordForm
        title="What did you see or hear?"
        submit="Send to the safeguarding team"
        initial={{ urgency: "ROUTINE" }}
        fields={[
          ...(pupil
            ? []
            : [
                {
                  name: "childNamed",
                  label: "Or describe the child, if you cannot find them",
                  maxLength: 200,
                  wide: true,
                },
              ]),
          {
            name: "category",
            label: "Kind of concern",
            type: "select" as const,
            required: true,
            options: options(CATEGORY),
          },
          {
            name: "urgency",
            label: "How urgent?",
            type: "select" as const,
            required: true,
            options: options(URGENCY),
          },
          {
            name: "account",
            label: "Facts in your own words (use the child's words where you can)",
            type: "textarea" as const,
            required: true,
            maxLength: 4000,
          },
          { name: "observedAt", label: "When (empty for now)", type: "datetime" as const },
          { name: "place", label: "Where", maxLength: 120 },
          {
            name: "aboutUserId",
            label: "Is it about a member of staff?",
            type: "select" as const,
            hint: "That person will never be able to see this report.",
            options: (people ?? []).map((p) => [p.userId, p.name] as const),
          },
        ]}
        onSubmit={async (v) => {
          const r = await run("report", () =>
            sb<Home>("safeguarding/concerns", { body: { ...v, studentId: pupil?.id ?? null } }),
          );
          if (r) {
            onChange(r);
            setPupil(null);
            setSent(true);
          }
          return r !== undefined;
        }}
      />
      {home.mine.length > 0 && (
        <section aria-labelledby="mine" className="space-y-2">
          <h2 id="mine" className="text-lg font-semibold">
            Concerns I reported
          </h2>
          {home.mine.map((m) => (
            <Card key={m.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {m.number} · {m.child}
                </span>
                <span className="text-ink-muted block text-xs">{timeText(m.reportedAt)}</span>
              </span>
              <Badge tone={m.progress === "Closed" ? "gray" : "blue"}>{m.progress}</Badge>
            </Card>
          ))}
        </section>
      )}
    </div>
  );
}
