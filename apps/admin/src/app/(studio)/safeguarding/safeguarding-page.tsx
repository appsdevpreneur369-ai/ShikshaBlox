"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Cases } from "./cases";
import { Office } from "./office";
import { Report } from "./report";
import type { Home } from "./types";

type Tab = "report" | "cases" | "office";

export function SafeguardingPage() {
  const [tab, setTab] = useState<Tab>("report");
  const { data: home, error, setData, reload } = useLoad<Home>("safeguarding/home");
  if (!home) return error ? <Problem text={error} /> : <Loading />;
  const tabs: [Tab, string][] = [
    ["report", "Report a concern"],
    ...(home.hasCases ? ([["cases", "My cases"]] as [Tab, string][]) : []),
    ...(home.canAppoint || home.duty ? ([["office", "Team & policy"]] as [Tab, string][]) : []),
  ];
  return (
    <div>
      <PageHeader
        title="Safeguarding"
        subtitle="Confidential. Only the named safeguarding team can open a case."
      />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "report" ? (
        <Report home={home} onChange={setData} />
      ) : tab === "cases" ? (
        <Cases home={home} />
      ) : (
        <Office home={home} onChange={setData} />
      )}
    </div>
  );
}
