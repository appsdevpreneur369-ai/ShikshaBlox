"use client";

import { useCallback, useEffect, useState } from "react";
import { Card, Loading, PageHeader, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { Catalogue } from "./catalogue";
import { Desk } from "./desk";
import { Dues } from "./dues";
import { Rules } from "./rules";
import { rupees, type Overview } from "./types";

type Tab = "desk" | "catalogue" | "dues" | "rules";

export function LibraryPage({ billing }: { billing: boolean }) {
  const [tab, setTab] = useState<Tab>("desk");
  const [o, setO] = useState<Overview | null>(null);
  const { run } = useAction();
  const load = useCallback(async () => {
    const x = await run("overview", () => sb<Overview>("library/overview"));
    if (x) setO(x);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load, tab]);
  if (!o) return <Loading />;
  const tabs: [Tab, string][] = [
    ["desk", "Issue & return"],
    ["catalogue", "Catalogue"],
    ["dues", "Overdue & fines"],
    ["rules", "Lending rules"],
  ];
  const tiles: [string, string | number][] = [
    ["Titles", o.titles],
    ["Copies", o.copies],
    ["Out now", o.out],
    ["Overdue", o.overdue],
    ["Waiting", o.waiting],
    ["Fines due", rupees(o.finesDuePaise)],
  ];
  return (
    <div>
      <PageHeader title="Library" />
      <dl className="mb-5 grid grid-cols-3 gap-2 sm:grid-cols-6">
        {tiles.map(([label, value]) => (
          <Card key={label} className="p-3">
            <dt className="text-ink-muted text-xs">{label}</dt>
            <dd className="text-lg font-bold">{value}</dd>
          </Card>
        ))}
      </dl>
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
      {tab === "desk" ? (
        <Desk billing={billing && o.fees} onChanged={load} />
      ) : tab === "catalogue" ? (
        <Catalogue onChanged={load} />
      ) : tab === "dues" ? (
        <Dues billing={billing && o.fees} messaging={o.messaging} onChanged={load} />
      ) : (
        <Rules settings={o.settings} onSaved={setO} />
      )}
    </div>
  );
}
