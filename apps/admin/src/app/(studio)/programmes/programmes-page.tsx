"use client";

import { useState } from "react";
import { Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Approvals } from "./approvals";
import { CourseView } from "./course";
import { Setup } from "./setup";
import { Students } from "./students";
import type { Home, Send } from "./types";

type Tab = "students" | "courses" | "approvals" | "setup";

export function ProgrammesPage() {
  const [tab, setTab] = useState<Tab>("students");
  const { data: home, error, reload } = useLoad<Home>("programmes");
  const { run } = useAction();
  if (!home) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<unknown>(path, { method, body }), ok);
    if (r !== undefined) reload();
    return r !== undefined;
  };
  const tabs: [Tab, string][] = [
    ["students", "Students"],
    ["courses", "Courses"],
  ];
  if (home.coordinator)
    tabs.push(
      ["approvals", `Approvals${home.waiting.length ? ` (${home.waiting.length})` : ""}`],
      ["setup", "Setup"],
    );
  return (
    <div>
      <PageHeader
        title="International programmes"
        subtitle="Grading, predicted grades, core and service. A school record, not an examination board's."
      />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "students" ? (
        <Students home={home} send={send} />
      ) : tab === "courses" ? (
        <CourseView home={home} />
      ) : tab === "approvals" ? (
        <Approvals home={home} send={send} />
      ) : (
        <Setup home={home} send={send} />
      )}
    </div>
  );
}
