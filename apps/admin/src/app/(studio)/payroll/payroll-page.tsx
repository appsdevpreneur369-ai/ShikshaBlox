"use client";

import { useCallback, useEffect, useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { Runs } from "./runs";
import { Salaries } from "./salaries";
import { Setup } from "./setup";
import { YearView } from "./year-view";
import type { Overview } from "./types";

type Tab = "runs" | "salaries" | "year" | "setup";

export function PayrollPage({ canApprove }: { canApprove: boolean }) {
  const [ov, setOv] = useState<Overview | null>(null);
  const [tab, setTab] = useState<Tab>("runs");
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setOv(await sb<Overview>("payroll/overview"));
    } catch (e) {
      if (e instanceof StudioError && e.status === 403) setBlocked(true);
      else setFailed(e instanceof Error ? e.message : "Something went wrong.");
    }
  }, []);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (blocked)
    return (
      <div>
        <PageHeader title="Payroll" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Payroll is not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            Upgrade to ShikshaBlox Standard, or add payroll to your plan.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!ov) return <Loading />;

  const has = (f: string) => ov.features.includes(f);
  const tabs: [Tab, string][] = [["runs", "Pay runs"]];
  if (has("salary_structures")) tabs.push(["salaries", "Salaries"]);
  if (has("tax_statement")) tabs.push(["year", "Financial year"]);
  tabs.push(["setup", "Payroll setup"]);

  return (
    <div>
      <PageHeader
        title="Payroll"
        subtitle="Salaries, monthly pay runs and statutory deductions. No money moves from here."
      />
      {!ov.settings.confirmedAt && (
        <p
          role="status"
          className="mb-4 rounded-xl bg-amber-50 px-4 py-3 text-sm text-amber-900 ring-1 ring-amber-600/20"
        >
          The statutory settings are not confirmed yet. Check them with your accountant in{" "}
          <button type="button" className="font-semibold underline" onClick={() => setTab("setup")}>
            Payroll setup
          </button>{" "}
          before approving a month.
        </p>
      )}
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
      {tab === "runs" ? (
        <Runs ov={ov} canApprove={canApprove} />
      ) : tab === "salaries" ? (
        <Salaries ov={ov} />
      ) : tab === "year" ? (
        <YearView />
      ) : (
        <Setup ov={ov} canApprove={canApprove} onChange={setOv} />
      )}
    </div>
  );
}
