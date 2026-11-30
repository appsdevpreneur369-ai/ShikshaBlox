"use client";

import { useState } from "react";
import { PageHeader } from "@/components/kit";
import { Charges } from "./charges";
import { Check } from "./check";
import { Designs } from "./designs";
import { Issue } from "./issue";

type Tab = "issue" | "check" | "charges" | "design";

export function IdCardsPage({ manage, billing }: { manage: boolean; billing: boolean }) {
  const [tab, setTab] = useState<Tab>(manage ? "issue" : "check");
  const tabs: [Tab, string][] = manage
    ? [
        ["issue", "Photos & cards"],
        ["check", "Check a card"],
        ["charges", "Replacement charges"],
        ["design", "Card design"],
      ]
    : [["check", "Check a card"]];
  return (
    <div>
      <PageHeader title="ID cards" />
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
      {tab === "issue" ? (
        <Issue />
      ) : tab === "check" ? (
        <Check manage={manage} />
      ) : tab === "charges" ? (
        <Charges billing={billing} />
      ) : (
        <Designs />
      )}
    </div>
  );
}
