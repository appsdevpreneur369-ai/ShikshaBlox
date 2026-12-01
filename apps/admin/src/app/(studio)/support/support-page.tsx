"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import {
  dayText,
  Problem,
  PupilPicker,
  RecordForm,
  Tabs,
  useLoad,
  type Pupil,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { PlanForm, PlanView } from "./plan";
import { KIND, STATUS, type Home, type Overview, type Referral } from "./types";

type Tab = "team" | "class";

export function SupportPage({ team }: { team: boolean }) {
  const [tab, setTab] = useState<Tab>(team ? "team" : "class");
  return (
    <div>
      <PageHeader
        title="Student support"
        subtitle="Help for students who need something extra. Share only what a person needs to know."
      />
      {team && (
        <Tabs
          tabs={[
            ["team", "Support team"],
            ["class", "Refer & classroom"],
          ]}
          value={tab}
          onChange={setTab}
        />
      )}
      {tab === "team" ? <Team /> : <Classroom />}
    </div>
  );
}

function Classroom() {
  const { data: home, error, setData } = useLoad<Home>("support/home");
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const { run } = useAction();
  if (!home) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-5">
      <Card className="space-y-3">
        <h2 className="font-semibold">Ask for support for a student</h2>
        <PupilPicker onPick={setPupil} />
        {pupil && (
          <RecordForm
            key={pupil.id}
            title={`${pupil.name} ${pupil.classLabel ?? ""}`}
            submit="Send referral"
            fields={[
              {
                name: "reason",
                label: "What have you noticed?",
                type: "textarea",
                required: true,
                maxLength: 1000,
              },
              { name: "urgent", label: "Please look at this soon", type: "checkbox" },
            ]}
            onSubmit={async (v) => {
              const r = await run(
                "refer",
                () => sb<Home>("support/referrals", { body: { ...v, studentId: pupil.id } }),
                "Referral sent",
              );
              if (r) {
                setData(r);
                setPupil(null);
              }
            }}
            onCancel={() => setPupil(null)}
          />
        )}
        <p className="text-ink-muted text-xs">
          A worry about a child&apos;s safety goes to Safeguarding, not here.
        </p>
      </Card>
      <section aria-labelledby="adj" className="space-y-2">
        <h2 id="adj" className="text-lg font-semibold">
          In the classroom
        </h2>
        {home.classroom.length === 0 && <Empty>No classroom adjustments at present.</Empty>}
        {home.classroom.map((a) => (
          <Card key={a.studentId + a.title} className="p-3 text-sm">
            <p className="font-medium">
              {a.studentName} {a.classLabel ? `· ${a.classLabel}` : ""}
            </p>
            <p>{a.classroom}</p>
          </Card>
        ))}
      </section>
      {home.mine.length > 0 && (
        <section aria-labelledby="myref" className="space-y-2">
          <h2 id="myref" className="text-lg font-semibold">
            My referrals
          </h2>
          {home.mine.map((r) => (
            <Card key={r.id} className="p-3 text-sm">
              <p className="flex flex-wrap items-center gap-2">
                <span className="font-medium">{r.studentName}</span>
                <Badge tone={r.status === "WAITING" ? "amber" : "blue"}>{STATUS[r.status]}</Badge>
              </p>
              <p className="text-ink-muted">{r.reason}</p>
              {r.reply && <p>Reply: {r.reply}</p>}
            </Card>
          ))}
        </section>
      )}
    </div>
  );
}

function Team() {
  const { data: o, error, setData, reload } = useLoad<Overview>("support/overview");
  const [open, setOpen] = useState<string | null>(null);
  const [starting, setStarting] = useState<{ studentId: string; name: string } | null>(null);
  if (!o) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <PlanView
        key={open}
        id={open}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-5">
      <section aria-labelledby="wait" className="space-y-2">
        <h2 id="wait" className="text-lg font-semibold">
          Referrals waiting
        </h2>
        {o.waiting.length === 0 && <Empty>No referrals are waiting.</Empty>}
        {o.waiting.map((r) => (
          <Waiting
            key={r.id}
            r={r}
            onDone={(next, accepted) => {
              setData(next);
              if (accepted) setStarting({ studentId: r.studentId, name: r.studentName });
            }}
          />
        ))}
      </section>
      <Card className="space-y-3">
        <h2 className="font-semibold">Start a support plan</h2>
        {starting ? (
          <PlanForm
            key={starting.studentId}
            student={starting}
            onSaved={(d) => setOpen(d.plan.id)}
            onCancel={() => setStarting(null)}
          />
        ) : (
          <PupilPicker onPick={(p) => setStarting({ studentId: p.id, name: p.name })} />
        )}
      </Card>
      <section aria-labelledby="plans" className="space-y-2">
        <h2 id="plans" className="text-lg font-semibold">
          Plans
        </h2>
        {o.plans.length === 0 && <Empty>No support plans yet.</Empty>}
        {o.plans.map((p) => (
          <button
            key={p.id}
            type="button"
            className="block w-full text-left"
            onClick={() => setOpen(p.id)}
          >
            <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {p.studentName} · {p.title}
                </span>
                <span className="text-ink-muted block text-xs">
                  {KIND[p.kind]}
                  {p.reviewOn ? ` · review ${dayText(p.reviewOn)}` : ""}
                </span>
              </span>
              {p.reviewDue && <Badge tone="amber">Review due</Badge>}
              <Badge tone={p.status === "ACTIVE" ? "green" : "gray"}>{STATUS[p.status]}</Badge>
            </Card>
          </button>
        ))}
      </section>
    </div>
  );
}

function Waiting({ r, onDone }: { r: Referral; onDone: (o: Overview, accepted: boolean) => void }) {
  const [declining, setDeclining] = useState(false);
  const { run } = useAction();
  const decide = async (accept: boolean, reply: unknown) => {
    const next = await run(
      r.id,
      () => sb<Overview>(`support/referrals/${r.id}/decide`, { body: { accept, reply } }),
      accept ? "Accepted" : "Declined",
    );
    if (next) onDone(next, accept);
  };
  return (
    <Card className="space-y-2 p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">
          {r.studentName} {r.classLabel ? `· ${r.classLabel}` : ""}
        </span>
        {r.urgent && <Badge tone="red">Soon please</Badge>}
        <span className="text-ink-muted text-xs">from {r.referredBy ?? "staff"}</span>
      </p>
      <p>{r.reason}</p>
      {declining ? (
        <RecordForm
          submit="Send reply"
          fields={[
            { name: "reply", label: "Why not, or what instead?", required: true, wide: true },
          ]}
          onSubmit={(v) => decide(false, v.reply)}
          onCancel={() => setDeclining(false)}
        />
      ) : (
        <div className="flex gap-2">
          <Btn size="sm" variant="primary" onClick={() => void decide(true, null)}>
            Accept
          </Btn>
          <Btn size="sm" onClick={() => setDeclining(true)}>
            Decline
          </Btn>
        </div>
      )}
    </Card>
  );
}
