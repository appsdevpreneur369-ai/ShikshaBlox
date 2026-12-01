"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Achievements } from "./achievements";
import { Clubs } from "./clubs";
import { Houses } from "./houses";
import type { Overview } from "./types";

type Tab = "houses" | "clubs" | "achievements";

export function ActivitiesPage() {
  const [tab, setTab] = useState<Tab>("houses");
  const { data: o, error, setData } = useLoad<Overview>("activities/overview");
  if (!o) return error ? <Problem text={error} /> : <Loading />;
  const tabs: [Tab, string][] = [
    ["houses", "Houses & points"],
    ...(o.clubs ? ([["clubs", "Clubs & teams"]] as [Tab, string][]) : []),
    ["achievements", "Achievements"],
  ];
  return (
    <div>
      <PageHeader title="Activities & houses" subtitle={`Academic year ${o.year}`} />
      <Tabs tabs={tabs} value={tab} onChange={setTab} />
      {tab === "houses" ? (
        <Houses o={o} onChange={setData} />
      ) : tab === "clubs" ? (
        <Clubs manager={o.manager} />
      ) : (
        <Achievements certificates={o.certificates} />
      )}
    </div>
  );
}
