"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { dayText, options, RecordForm, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import {
  CATEGORY,
  KIND,
  STATUS,
  URGENCY,
  type Case,
  type CaseRow,
  type Home,
  type Person,
} from "./types";

export function Cases({ home }: { home: Home }) {
  const [id, setId] = useState<string | null>(null);
  const { data: list, reload } = useLoad<CaseRow[]>("safeguarding/cases");
  if (id)
    return (
      <CaseView
        key={id}
        id={id}
        home={home}
        onOpen={setId}
        onBack={() => {
          setId(null);
          reload();
        }}
      />
    );
  if (!list) return <Loading />;
  if (list.length === 0) return <Empty>There are no cases you can open.</Empty>;
  return (
    <ul className="space-y-2">
      {list.map((c) => (
        <li key={c.id}>
          <button type="button" className="w-full text-left" onClick={() => setId(c.id)}>
            <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {c.number} · {c.child} {c.classLabel ? `· ${c.classLabel}` : ""}
                </span>
                <span className="text-ink-muted block text-xs">
                  {CATEGORY[c.category]} · {timeText(c.reportedAt)}
                  {c.assignedTo ? ` · ${c.assignedTo}` : ""}
                </span>
              </span>
              {c.urgency !== "ROUTINE" && c.status !== "CLOSED" && (
                <Badge tone="red">{URGENCY[c.urgency]}</Badge>
              )}
              {c.pocso && <Badge tone="purple">POCSO</Badge>}
              {c.overdue > 0 && <Badge tone="amber">{c.overdue} overdue</Badge>}
              <Badge tone={c.status === "NEW" ? "blue" : "gray"}>{STATUS[c.status]}</Badge>
            </Card>
          </button>
        </li>
      ))}
    </ul>
  );
}

export function CaseView({
  id,
  home,
  initial,
  onBack,
  onOpen,
}: {
  id: string;
  home: Home;
  initial?: Case;
  onBack: () => void;
  onOpen?: (id: string) => void;
}) {
  const loaded = useLoad<Case>(initial ? null : `safeguarding/cases/${id}`);
  const [changed, setChanged] = useState<Case | null>(initial ?? null);
  const [closing, setClosing] = useState(false);
  const { data: people } = useLoad<Person[]>(home.duty ? "safeguarding/people" : null);
  const { run } = useAction();
  const c = changed ?? loaded.data;
  if (!c)
    return loaded.error ? (
      <p role="alert" className="text-red-700">
        {loaded.error}
      </p>
    ) : (
      <Loading />
    );
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Case>(path, { method, body }), ok);
    if (r) setChanged(r);
    return r !== undefined;
  };
  const base = `safeguarding/cases/${id}`;
  const r = c.row;
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← Back
      </Btn>
      <Card className="space-y-2 p-4 text-sm">
        <h2 className="text-xl font-semibold">
          {r.number} · {r.child}
        </h2>
        <p className="flex flex-wrap gap-1">
          <Badge tone="blue">{STATUS[r.status]}</Badge>
          <Badge tone={r.urgency === "ROUTINE" ? "gray" : "red"}>{URGENCY[r.urgency]}</Badge>
          {r.pocso && <Badge tone="purple">POCSO</Badge>}
        </p>
        <p className="text-ink-muted">
          {CATEGORY[r.category]} · seen {timeText(c.observedAt)}
          {c.place ? ` · ${c.place}` : ""} · reported by {c.reportedBy}
          {c.aboutStaff ? ` · about ${c.aboutStaff}` : ""}
        </p>
        <p className="whitespace-pre-wrap">{c.account}</p>
        {c.closingReason && <p className="font-medium">Closed: {c.closingReason}</p>}
      </Card>

      {c.otherCases.length > 0 && (
        <Card className="p-3 text-sm">
          <p className="font-semibold">Other concerns about this child</p>
          {c.otherCases.map((o) => (
            <button
              key={o.id}
              type="button"
              className="text-primary block underline"
              onClick={() => onOpen?.(o.id)}
            >
              {o.number} · {CATEGORY[o.category]} · {STATUS[o.status]}
            </button>
          ))}
        </Card>
      )}

      {c.team && (
        <Card className="space-y-2 p-4">
          <h3 className="font-semibold">Manage</h3>
          <div className="flex flex-wrap gap-2">
            {r.status !== "OPEN" && (
              <Btn
                size="sm"
                variant="primary"
                onClick={() => void send(base, "PUT", { status: "OPEN" }, "Case opened")}
              >
                {r.status === "NEW" ? "Take on this case" : "Reopen"}
              </Btn>
            )}
            {r.status !== "CLOSED" && (
              <Btn size="sm" onClick={() => setClosing(true)}>
                Close the case
              </Btn>
            )}
            {!r.pocso && (
              <Btn
                size="sm"
                onClick={() => void send(base, "PUT", { pocso: true }, "Marked as POCSO")}
              >
                Mark as a POCSO matter
              </Btn>
            )}
          </div>
          {r.pocso && (
            <p className="text-sm font-medium text-red-700">
              Sexual offences against a child must be reported to the police or the Special Juvenile
              Police Unit. Record the referral and its reference below.
            </p>
          )}
          {closing && (
            <RecordForm
              submit="Close case"
              fields={[
                { name: "reason", label: "Why is it being closed?", required: true, wide: true },
              ]}
              onSubmit={async (v) => {
                if (await send(base, "PUT", { status: "CLOSED", ...v }, "Case closed"))
                  setClosing(false);
              }}
              onCancel={() => setClosing(false)}
            />
          )}
        </Card>
      )}

      <section aria-labelledby="chr" className="space-y-2">
        <h3 id="chr" className="font-semibold">
          Chronology
        </h3>
        {c.chronology.length === 0 && <Empty>Nothing added yet.</Empty>}
        {c.chronology.map((e) => (
          <Card key={e.id} className="space-y-1 p-3 text-sm">
            <p className="flex flex-wrap items-center gap-2">
              <Badge tone={e.kind === "REFERRAL" ? "purple" : "gray"}>{KIND[e.kind]}</Badge>
              <span className="text-ink-muted text-xs">
                {timeText(e.writtenAt)} · {e.author}
              </span>
            </p>
            <p className="whitespace-pre-wrap">{e.body}</p>
            {e.agency && (
              <p>
                To {e.agency}
                {e.reference ? ` · reference ${e.reference}` : ""}
              </p>
            )}
            {e.kind === "ACTION" &&
              (e.doneAt ? (
                <Badge tone="green">Done {dayText(e.doneAt)}</Badge>
              ) : (
                <Btn
                  size="sm"
                  aria-label={`Mark done: ${e.body}`}
                  onClick={() => void send(`${base}/entries/${e.id}/done`, "POST", {}, "Done")}
                >
                  {e.dueOn ? `Due ${dayText(e.dueOn)} · mark done` : "Mark done"}
                </Btn>
              ))}
          </Card>
        ))}
        <RecordForm
          title="Add to the chronology"
          submit="Add entry"
          initial={{ kind: "NOTE" }}
          fields={[
            {
              name: "kind",
              label: "Kind",
              type: "select",
              required: true,
              options: options(KIND).filter(
                ([k]) => !["ACCESS", "STATUS"].includes(k) && (home.referrals || k !== "REFERRAL"),
              ),
            },
            { name: "dueOn", label: "Due (actions)", type: "date" },
            { name: "body", label: "What happened", type: "textarea", required: true },
            { name: "agency", label: "Referred to (referrals)", maxLength: 120 },
            { name: "reference", label: "Their reference", maxLength: 80 },
          ]}
          onSubmit={(v) => send(`${base}/entries`, "POST", v, "Added")}
        />
      </section>

      {c.team && home.namedAccess && (
        <Card className="space-y-2 p-4 text-sm">
          <h3 className="font-semibold">Named access</h3>
          <p className="text-ink-muted text-xs">
            The team can always open this case. Add someone else only if they need it.
          </p>
          {c.access.map((a) => (
            <p key={a.userId} className="flex flex-wrap items-center gap-2">
              <span className="min-w-40 flex-1">
                {a.name} until {timeText(a.endsAt)} · {a.reason}
              </span>
              {a.emergency && <Badge tone="red">Emergency</Badge>}
              <Btn
                size="sm"
                aria-label={`End access of ${a.name}`}
                onClick={() =>
                  void send(`${base}/access/${a.userId}`, "DELETE", undefined, "Access ended")
                }
              >
                End
              </Btn>
            </p>
          ))}
          <RecordForm
            submit="Give access"
            initial={{ days: 7 }}
            fields={[
              {
                name: "userId",
                label: "Person",
                type: "select",
                required: true,
                options: (people ?? []).filter((p) => !p.duty).map((p) => [p.userId, p.name]),
              },
              { name: "days", label: "For how many days", type: "number", required: true },
              { name: "reason", label: "Why they need it", required: true, wide: true },
            ]}
            onSubmit={(v) => send(`${base}/access`, "POST", v, "Access given")}
          />
        </Card>
      )}
    </div>
  );
}
