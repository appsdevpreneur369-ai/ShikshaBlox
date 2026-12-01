"use client";

import { useState } from "react";
import { Badge, Btn, Card, useAction } from "@/components/kit";
import { dayText, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { DOCUMENT_STATUS, DOCUMENTS, label } from "../guidance/types";

type Request = {
  id: string;
  student: string;
  kind: string;
  university?: string | null;
  course?: string | null;
  dueOn: string;
  status: string;
  consent: boolean;
};

/** Recommendations and other documents the counsellor has asked this person for. */
export function MyRequests() {
  const { data, reload } = useLoad<Request[]>("guidance/my-requests");
  const [declining, setDeclining] = useState<string | null>(null);
  const { run } = useAction();
  if (!data?.length) return null;
  const answer = async (id: string, body: object) => {
    const r = await run(id, () => sb<unknown>(`guidance/my-requests/${id}`, { body }), "Saved");
    if (r !== undefined) {
      setDeclining(null);
      reload();
    }
  };
  return (
    <section aria-labelledby="requests" className="space-y-2">
      <h2 id="requests" className="text-lg font-semibold">
        Documents asked of me
      </h2>
      {data.map((x) => (
        <Card key={x.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">
              {label(DOCUMENTS, x.kind)} for {x.student}
            </span>
            <Badge tone={x.status === "SENT" ? "green" : "amber"}>
              {label(DOCUMENT_STATUS, x.status)}
            </Badge>
          </p>
          <p className="text-ink-muted text-xs">
            {[x.university, x.course, `due ${dayText(x.dueOn)}`].filter(Boolean).join(" · ")}
          </p>
          {x.status !== "SENT" && (
            <>
              {!x.consent && (
                <p className="text-xs">You can write it now; send it once the family has agreed.</p>
              )}
              <div className="flex flex-wrap gap-2">
                {x.status === "REQUESTED" && (
                  <Btn
                    size="sm"
                    aria-label={`Start ${label(DOCUMENTS, x.kind)} for ${x.student}`}
                    onClick={() => void answer(x.id, { status: "IN_PROGRESS" })}
                  >
                    I am writing it
                  </Btn>
                )}
                <Btn
                  size="sm"
                  variant="success"
                  disabled={!x.consent}
                  aria-label={`Sent ${label(DOCUMENTS, x.kind)} for ${x.student}`}
                  onClick={() => void answer(x.id, { status: "SENT" })}
                >
                  I have sent it
                </Btn>
                <Btn size="sm" variant="ghost" onClick={() => setDeclining(x.id)}>
                  I cannot
                </Btn>
              </div>
            </>
          )}
          {declining === x.id && (
            <RecordForm
              submit="Tell the counsellor"
              fields={[{ name: "note", label: "Why not?", required: true, maxLength: 500 }]}
              onSubmit={(v) => answer(x.id, { ...v, status: "DECLINED" })}
              onCancel={() => setDeclining(null)}
            />
          )}
        </Card>
      ))}
    </section>
  );
}
