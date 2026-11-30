"use client";

import { useState } from "react";
import { PageHeader } from "@/components/kit";
import { Collect } from "./collect";
import { Incidents } from "./incidents";
import { Headcount } from "./headcount";
import { Visitors } from "./visitors";
import { WatchList } from "./watch-list";

type Tab = "visitors" | "collect" | "headcount" | "incidents" | "watch";

export function GatePage({ operate, manage }: { operate: boolean; manage: boolean }) {
  const [tab, setTab] = useState<Tab>(operate ? "visitors" : "headcount");
  const tabs: [Tab, string][] = [];
  if (operate) tabs.push(["visitors", "Visitors"], ["collect", "Collect a child"]);
  tabs.push(["headcount", "Headcount"], ["incidents", "Incidents"]);
  if (manage) tabs.push(["watch", "Watch list"]);
  return (
    <div>
      <PageHeader title="Gate & safety" />
      <div className="mb-5 flex flex-wrap gap-2">
        {tabs.map(([k, label]) => (
          <button
            key={k}
            type="button"
            onClick={() => setTab(k)}
            className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition ${tab === k ? "bg-primary text-on-primary" : "text-ink-muted hover:text-ink bg-white ring-1 ring-black/10"}`}
          >
            {label}
          </button>
        ))}
      </div>
      {tab === "visitors" ? (
        <Visitors manage={manage} />
      ) : tab === "collect" ? (
        <Collect manage={manage} />
      ) : tab === "headcount" ? (
        <Headcount operate={operate} manage={manage} />
      ) : tab === "incidents" ? (
        <Incidents manage={manage} />
      ) : (
        <WatchList />
      )}
    </div>
  );
}
