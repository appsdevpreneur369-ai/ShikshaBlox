"use client";

import { useEffect, useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { Catalogue } from "./catalogue";
import { Cycles } from "./cycles";
import { TrainingTab } from "./training";
import type { Summary } from "./types";

type Tab = "appraisals" | "training" | "catalogue";

export function GrowthPage() {
  const [summary, setSummary] = useState<Summary | null>(null);
  const [tab, setTab] = useState<Tab>("appraisals");
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);
  useEffect(() => {
    const t = setTimeout(async () => {
      try {
        setSummary(await sb<Summary>("growth/summary"));
      } catch (e) {
        if (e instanceof StudioError && e.status === 403) setBlocked(true);
        else setFailed(e instanceof Error ? e.message : "Something went wrong.");
      }
    }, 0);
    return () => clearTimeout(t);
  }, []);

  if (blocked)
    return (
      <div>
        <PageHeader title="Training & appraisal" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Staff growth is not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            It is included in ShikshaBlox Global, and can be added to Standard.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!summary) return <Loading />;

  const tabs: [Tab, string][] = [
    ["appraisals", "Appraisals"],
    ["training", "Training records"],
    ["catalogue", "Courses & target"],
  ];
  return (
    <div>
      <PageHeader
        title="Training & appraisal"
        subtitle={`${summary.due.length} required training item(s) need attention.`}
      />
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
      {tab === "appraisals" ? (
        <Cycles />
      ) : tab === "training" ? (
        <TrainingTab summary={summary} onSummary={setSummary} />
      ) : (
        <Catalogue summary={summary} onSummary={setSummary} />
      )}
    </div>
  );
}
