"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Bookings } from "./bookings";
import { Inspections } from "./inspections";
import { Report } from "./report";
import { WorkList } from "./work";
import type { Home } from "./types";

type Tab = "report" | "book" | "work" | "inspect";

export function FacilitiesPage({ manage }: { manage: boolean }) {
  const [tab, setTab] = useState<Tab>(manage ? "work" : "report");
  const { data, error, setData, reload } = useLoad<Home>("facilities");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const tabs: [Tab, string][] = [
    ...(manage
      ? ([
          ["work", "Work list"],
          ["inspect", "Inspections"],
        ] as [Tab, string][])
      : []),
    ["report", "Report a problem"],
    ["book", "Book a space"],
  ];
  return (
    <div>
      <PageHeader title="Facilities" />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "report" ? (
        <Report home={data} onChange={setData} />
      ) : tab === "book" ? (
        <Bookings home={data} onChange={setData} />
      ) : tab === "work" ? (
        <WorkList />
      ) : (
        <Inspections />
      )}
    </div>
  );
}
