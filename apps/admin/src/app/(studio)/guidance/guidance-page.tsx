"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import { dayText, Problem, PupilPicker, Tabs, useLoad, type Pupil } from "@/components/forms";
import { sb } from "@/lib/studio";
import { OutcomesView } from "./outcomes";
import { StudentFile } from "./student";
import type { Home } from "./types";

type Tab = "students" | "due" | "outcomes";

export function GuidancePage() {
  const [tab, setTab] = useState<Tab>("students");
  const [open, setOpen] = useState<string | null>(null);
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const { data: home, error, reload } = useLoad<Home>("guidance");
  const { run } = useAction();
  if (!home) return error ? <Problem text={error} /> : <Loading />;
  const show = (id: string | null) => {
    setOpen(id);
    setTab("students");
    reload();
  };
  return (
    <div>
      <PageHeader
        title="Universities & careers"
        subtitle="Plans, applications, documents and where students go."
      />
      <Tabs
        tabs={[
          ["students", "Students"],
          ["due", `Coming up${home.due.length ? ` (${home.due.length})` : ""}`],
          ["outcomes", "Outcomes"],
        ]}
        value={tab}
        onChange={(t) => {
          setTab(t);
          setOpen(null);
          reload();
        }}
      />
      {tab === "outcomes" ? (
        <OutcomesView />
      ) : tab === "due" ? (
        <div className="space-y-2">
          {home.due.length === 0 && <Empty>Nothing is due in the next 60 days.</Empty>}
          {home.due.map((d, i) => (
            <Card key={i} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {d.student}: {d.what}
                </span>
                <span className="text-ink-muted block text-xs">
                  {dayText(d.on)}
                  {d.who ? ` · ${d.who}` : ""}
                </span>
              </span>
              {d.late && <Badge tone="red">Late</Badge>}
              <Btn size="sm" aria-label={`Open ${d.student}`} onClick={() => show(d.studentId)}>
                Open
              </Btn>
            </Card>
          ))}
        </div>
      ) : open ? (
        <div className="space-y-3">
          <Btn size="sm" onClick={() => show(null)}>
            Back to the list
          </Btn>
          <StudentFile id={open} staff={home.staff} />
        </div>
      ) : (
        <div className="space-y-3">
          <Card className="space-y-3">
            <h2 className="font-semibold">Open a record for a student</h2>
            <PupilPicker onPick={setPupil} />
            {pupil && (
              <Btn
                variant="primary"
                onClick={async () => {
                  const r = await run("start", () =>
                    sb<unknown>("guidance/students", { body: { studentId: pupil.id } }),
                  );
                  if (r !== undefined) {
                    show(pupil.id);
                    setPupil(null);
                  }
                }}
              >
                Start with {pupil.name}
              </Btn>
            )}
          </Card>
          {home.students.length === 0 && <Empty>No records yet.</Empty>}
          {home.students.map((s) => (
            <Card key={s.studentId} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">{s.name}</span>
                <span className="text-ink-muted block text-xs">
                  {[
                    s.classLabel,
                    s.accepted ? `going to ${s.accepted}` : `${s.openApplications} to apply to`,
                    s.nextDeadline && `next deadline ${dayText(s.nextDeadline)}`,
                  ]
                    .filter(Boolean)
                    .join(" · ")}
                </span>
              </span>
              {!s.consent && <Badge tone="amber">No consent to send</Badge>}
              <Btn size="sm" aria-label={`Open ${s.name}`} onClick={() => show(s.studentId)}>
                Open
              </Btn>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}
