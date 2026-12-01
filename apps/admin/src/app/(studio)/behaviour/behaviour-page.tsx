"use client";

import { useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { Problem, PupilPicker, Tabs, useLoad } from "@/components/forms";
import { ActionRow, EntryRow } from "./rows";
import { Setup } from "./setup";
import { Student } from "./student";
import type { Overview } from "./types";

type Tab = "record" | "follow" | "setup";

export function BehaviourPage() {
  const [tab, setTab] = useState<Tab>("record");
  const [student, setStudent] = useState<string | null>(null);
  const { data: o, error, reload, setData } = useLoad<Overview>("behaviour/overview");
  if (!o) return error ? <Problem text={error} /> : <Loading />;
  const open = (id: string) => {
    setStudent(id);
    setTab("record");
  };
  const tabs: [Tab, string][] = [
    ["record", "Record"],
    ["follow", `Follow-up${o.followUps.length ? ` (${o.followUps.length})` : ""}`],
    ...(o.manager ? ([["setup", "Set-up"]] as [Tab, string][]) : []),
  ];
  return (
    <div>
      <PageHeader
        title="Behaviour"
        subtitle="Notice what goes well, and follow up what does not."
      />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          if (t !== "record") setStudent(null);
          reload();
        }}
      />
      {o.categories.length === 0 && tab !== "setup" && (
        <Empty>
          {o.manager
            ? "Add your categories under Set-up first."
            : "The school office has not added categories yet."}
        </Empty>
      )}
      {tab === "setup" ? (
        <Setup o={o} onChange={setData} />
      ) : tab === "record" ? (
        student ? (
          <Student key={student} id={student} o={o} onBack={() => (setStudent(null), reload())} />
        ) : (
          <div className="space-y-4">
            <Card>
              <PupilPicker onPick={(p) => setStudent(p.id)} />
            </Card>
            <h2 className="text-lg font-semibold">Recent records</h2>
            {o.recent.length === 0 && <Empty>Nothing recorded yet.</Empty>}
            {o.recent.map((e) => (
              <EntryRow key={e.id} e={e} onOpen={() => open(e.studentId)} />
            ))}
          </div>
        )
      ) : (
        <div className="space-y-4">
          {o.stepsAvailable && (
            <section aria-labelledby="sug" className="space-y-2">
              <h2 id="sug" className="text-lg font-semibold">
                Suggested follow-up
              </h2>
              <p className="text-ink-muted text-sm">
                These are suggestions from your follow-up steps. Nothing happens unless someone
                plans it.
              </p>
              {o.followUps.length === 0 && <Empty>No student is waiting for a follow-up.</Empty>}
              {o.followUps.map((f) => (
                <button
                  key={f.studentId}
                  type="button"
                  className="block w-full text-left"
                  onClick={() => open(f.studentId)}
                >
                  <Card className="p-3 text-sm">
                    <span className="font-medium">
                      {f.studentName} {f.classLabel ? `· ${f.classLabel}` : ""}
                    </span>
                    <span className="text-ink-muted block text-xs">
                      {f.points} concern points · {f.suggestion}
                    </span>
                  </Card>
                </button>
              ))}
            </section>
          )}
          {o.actions && (
            <section aria-labelledby="plan" className="space-y-2">
              <h2 id="plan" className="text-lg font-semibold">
                Planned
              </h2>
              {o.planned.length === 0 && <Empty>Nothing planned.</Empty>}
              {o.planned.map((a) => (
                <ActionRow key={a.id} a={a} onOpen={() => open(a.studentId)} />
              ))}
            </section>
          )}
        </div>
      )}
    </div>
  );
}
