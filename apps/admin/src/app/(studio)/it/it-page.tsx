"use client";

import { useState } from "react";
import { PageHeader } from "@/components/kit";
import { Tabs } from "@/components/forms";
import { Desk } from "./desk";
import { MyIt } from "./mine";

type Tab = "mine" | "requests" | "devices" | "personal" | "rules";

export function ItPage({ manage }: { manage: boolean }) {
  const [tab, setTab] = useState<Tab>(manage ? "requests" : "mine");
  const tabs: [Tab, string][] = [
    ...(manage
      ? ([
          ["requests", "Requests"],
          ["devices", "Devices & loans"],
          ["personal", "Personal devices"],
          ["rules", "Rules"],
        ] as [Tab, string][])
      : []),
    ["mine", "My devices & help"],
  ];
  return (
    <div>
      <PageHeader title="IT desk" />
      {manage && <Tabs tabs={tabs} value={tab} onChange={setTab} />}
      {tab === "mine" ? <MyIt /> : <Desk view={tab} />}
    </div>
  );
}
