"use client";

import { Badge, Btn, Card, Loading, useAction } from "@/components/kit";
import { dayText, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Applications } from "./applications";
import { MEETINGS, label, type Home, type Send, type Student } from "./types";

export function StudentFile({ id, staff }: { id: string; staff: Home["staff"] }) {
  const { data: s, error, reload } = useLoad<Student>(`guidance/students/${id}`);
  const { run } = useAction();
  if (!s) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<unknown>(path, { method, body }), ok);
    if (r !== undefined) reload();
    return r !== undefined;
  };
  const p = s.profile;
  const base = `guidance/students/${id}`;
  return (
    <div className="space-y-5">
      <h2 className="text-lg font-semibold">
        {s.name}
        {s.classLabel ? ` · ${s.classLabel}` : ""}
      </h2>
      <Card className="space-y-2 p-4 text-sm">
        <h3 className="font-semibold">Family consent to send documents</h3>
        {p.consentOn ? (
          <>
            <p>
              Given on {dayText(p.consentOn)}{" "}
              {p.consentSource === "PORTAL"
                ? "on the family portal"
                : `on paper: ${p.consentReference}`}
              .
            </p>
            <Btn
              size="sm"
              variant="ghost"
              onClick={() => void send(`${base}/consent`, "POST", { given: false }, "Withdrawn")}
            >
              Withdraw
            </Btn>
          </>
        ) : (
          <>
            <p>Not given. The family can agree on the portal, or sign a form.</p>
            <RecordForm
              submit="Record signed form"
              fields={[
                {
                  name: "reference",
                  label: "Where the signed form is kept",
                  required: true,
                  maxLength: 200,
                },
              ]}
              onSubmit={(v) =>
                send(`${base}/consent`, "POST", { ...v, given: true }, "Consent recorded")
              }
            />
          </>
        )}
      </Card>
      <Card className="space-y-1 p-4 text-sm">
        <h3 className="font-semibold">Interest survey</h3>
        {p.interests.length ? (
          <>
            <p>Answered on {dayText(p.surveyOn!)}.</p>
            <ul>
              {p.interests.map((a) => (
                <li key={a.code}>
                  {a.name}: {a.score} of 15
                </li>
              ))}
            </ul>
            <p className="text-ink-muted text-xs">
              A starting point for a conversation, not a psychometric result.
            </p>
          </>
        ) : (
          <p>Not answered yet. The family finds it on the portal.</p>
        )}
      </Card>
      <RecordForm
        key={`${p.intended}-${p.countries}-${p.privateNote}`}
        title="Plans"
        submit="Save plans"
        initial={p}
        fields={[
          { name: "intended", label: "What they want to study", maxLength: 500 },
          { name: "countries", label: "Countries", maxLength: 300 },
          {
            name: "privateNote",
            label: "Private note (never shown to the family)",
            type: "textarea",
            maxLength: 4000,
          },
        ]}
        onSubmit={async (v) => {
          await send(base, "PUT", v, "Saved");
        }}
      />
      <Applications s={s} staff={staff} send={send} />
      <section aria-labelledby="meetings" className="space-y-2">
        <h3 id="meetings" className="font-semibold">
          Meetings
        </h3>
        {s.meetings.map((m) => (
          <Card key={m.id} className="space-y-1 p-3 text-sm">
            <p className="font-medium">
              {dayText(m.metOn)} · {label(MEETINGS, m.kind)}
              {m.by ? ` · ${m.by}` : ""}
            </p>
            <p className="whitespace-pre-wrap">{m.summary}</p>
            {m.privateNote && <p className="text-ink-muted text-xs">Private: {m.privateNote}</p>}
            {m.nextStep && (
              <p className="flex flex-wrap items-center gap-2">
                <span>
                  Next: {m.nextStep}
                  {m.nextStepDue ? ` by ${dayText(m.nextStepDue)}` : ""}
                </span>
                {m.done ? (
                  <Badge tone="green">Done</Badge>
                ) : (
                  <Btn
                    size="sm"
                    aria-label={`Done: ${m.nextStep}`}
                    onClick={() =>
                      void send(`guidance/meetings/${m.id}/done`, "POST", {}, "Marked done")
                    }
                  >
                    Mark done
                  </Btn>
                )}
              </p>
            )}
          </Card>
        ))}
        <RecordForm
          title="New meeting"
          submit="Save meeting"
          initial={{ kind: "ONE_TO_ONE" }}
          fields={[
            { name: "metOn", label: "Date (today if empty)", type: "date" },
            { name: "kind", label: "Kind", type: "select", required: true, options: MEETINGS },
            {
              name: "summary",
              label: "Summary (the family can read this)",
              type: "textarea",
              required: true,
              maxLength: 2000,
            },
            { name: "privateNote", label: "Private note", type: "textarea", maxLength: 4000 },
            { name: "nextStep", label: "Next step", maxLength: 500 },
            { name: "nextStepDue", label: "By", type: "date" },
          ]}
          onSubmit={(v) => send(`${base}/meetings`, "POST", v, "Meeting saved")}
        />
      </section>
    </div>
  );
}
