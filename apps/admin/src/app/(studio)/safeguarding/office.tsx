"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, useAction } from "@/components/kit";
import { options, RecordForm, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { CaseView } from "./cases";
import { DUTY, STATUS, URGENCY, type Case, type Home, type Person, type Register } from "./types";

export function Office({ home, onChange }: { home: Home; onChange: (h: Home) => void }) {
  const { data: people, setData: setPeople } = useLoad<Person[]>("safeguarding/people");
  const { data: register } = useLoad<Register[]>(
    home.canAppoint && home.hasCases ? "safeguarding/register" : null,
  );
  const { data: acks } = useLoad<{ userId: string; name: string; at?: string | null }[]>(
    home.policyAvailable ? "safeguarding/policy/acknowledgements" : null,
  );
  const [asking, setAsking] = useState<string | null>(null);
  const [opened, setOpened] = useState<Case | null>(null);
  const { run } = useAction();
  const team = (people ?? []).filter((p) => p.duty);
  if (opened)
    return (
      <CaseView id={opened.row.id} home={home} initial={opened} onBack={() => setOpened(null)} />
    );
  return (
    <div className="space-y-5">
      <section aria-labelledby="team" className="space-y-2">
        <h2 id="team" className="text-lg font-semibold">
          Safeguarding team
        </h2>
        {team.length === 0 && <Empty>Nobody has been appointed yet.</Empty>}
        {team.map((p) => (
          <Card key={p.userId} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{p.name}</span>
              <span className="text-ink-muted block text-xs">{DUTY[p.duty!]}</span>
            </span>
            {home.canAppoint && (
              <Btn
                size="sm"
                aria-label={`Remove ${p.name} from the team`}
                onClick={async () => {
                  const r = await run(
                    p.userId,
                    () => sb<Person[]>(`safeguarding/team/${p.userId}`, { method: "DELETE" }),
                    "Removed",
                  );
                  if (r) setPeople(r);
                }}
              >
                Remove
              </Btn>
            )}
          </Card>
        ))}
        {home.canAppoint && (
          <RecordForm
            submit="Appoint"
            fields={[
              {
                name: "userId",
                label: "Person",
                type: "select",
                required: true,
                options: (people ?? []).map((p) => [p.userId, p.name]),
              },
              {
                name: "duty",
                label: "Duty",
                type: "select",
                required: true,
                options: options(DUTY),
              },
            ]}
            onSubmit={async (v) => {
              const r = await run(
                "appoint",
                () => sb<Person[]>("safeguarding/team", { body: v }),
                "Appointed",
              );
              if (r) setPeople(r);
              return r !== undefined;
            }}
          />
        )}
      </section>

      {home.policyAvailable && (
        <section aria-labelledby="pol" className="space-y-2">
          <h2 id="pol" className="text-lg font-semibold">
            Policy
          </h2>
          <RecordForm
            key={home.policy?.version ?? 0}
            submit="Publish as a new version"
            initial={home.policy ?? { title: "Child protection policy" }}
            fields={[
              { name: "title", label: "Title", required: true, maxLength: 120, wide: true },
              { name: "body", label: "Policy text", type: "textarea", required: true },
            ]}
            onSubmit={async (v) => {
              const r = await run(
                "publish",
                () => sb<Home>("safeguarding/policy", { body: v }),
                "Published. Everyone is asked to read it again.",
              );
              if (r) onChange(r);
            }}
          />
          {home.policy && acks && (
            <Card className="p-3 text-sm">
              <details>
                <summary className="cursor-pointer font-semibold">
                  {acks.filter((a) => a.at).length} of {acks.length} staff have acknowledged
                </summary>
                {acks.map((a) => (
                  <p key={a.userId} className="flex justify-between gap-2 py-1">
                    <span>{a.name}</span>
                    {a.at ? (
                      <span className="text-ink-muted">{timeText(a.at)}</span>
                    ) : (
                      <Badge tone="amber">Not yet</Badge>
                    )}
                  </p>
                ))}
              </details>
            </Card>
          )}
        </section>
      )}

      {home.canAppoint && home.hasCases && (
        <section aria-labelledby="reg" className="space-y-2">
          <h2 id="reg" className="text-lg font-semibold">
            Case register
          </h2>
          <p className="text-ink-muted text-sm">
            Numbers only. Emergency access lasts one hour, is written into the case with your
            reason, and the team will see it.
          </p>
          {(register ?? []).length === 0 && <Empty>No concerns have been reported.</Empty>}
          {(register ?? []).map((r) => (
            <Card key={r.id} className="space-y-2 p-3 text-sm">
              <div className="flex flex-wrap items-center gap-2">
                <span className="min-w-40 flex-1">
                  <span className="font-medium">{r.number}</span> · {timeText(r.reportedAt)} ·{" "}
                  {URGENCY[r.urgency]}
                </span>
                <Badge>{STATUS[r.status]}</Badge>
                <Btn
                  size="sm"
                  aria-label={`Emergency access to ${r.number}`}
                  onClick={() => setAsking(asking === r.id ? null : r.id)}
                >
                  Emergency access
                </Btn>
              </div>
              {asking === r.id && (
                <RecordForm
                  submit="Open for one hour"
                  fields={[
                    {
                      name: "reason",
                      label: "Why must you open it now?",
                      required: true,
                      wide: true,
                    },
                  ]}
                  onSubmit={async (v) => {
                    const x = await run("emergency", () =>
                      sb<Case>(`safeguarding/cases/${r.id}/emergency-access`, { body: v }),
                    );
                    if (x) setOpened(x);
                  }}
                  onCancel={() => setAsking(null)}
                />
              )}
            </Card>
          ))}
        </section>
      )}
    </div>
  );
}
