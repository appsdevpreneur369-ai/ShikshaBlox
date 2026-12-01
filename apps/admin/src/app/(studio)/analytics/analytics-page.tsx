"use client";

import { useState } from "react";
import { PageHeader } from "@/components/kit";
import { Tabs } from "@/components/forms";
import { Centre } from "./centre";
import { Reports } from "./reports";

type Tab = "centre" | "reports";

export function AnalyticsPage() {
  const [tab, setTab] = useState<Tab>("centre");
  return (
    <div>
      <PageHeader title="Analytics" subtitle="What is happening, and what needs a person." />
      <Tabs
        tabs={[
          ["centre", "Command centre"],
          ["reports", "Report builder"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "centre" ? <Centre /> : <Reports />}
    </div>
  );
}
