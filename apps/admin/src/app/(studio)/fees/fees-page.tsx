"use client";

import { useCallback, useEffect, useState } from "react";
import { sb, StudioError } from "@/lib/studio";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { Approvals } from "./approvals";
import { Collect } from "./collect";
import { DayBookView } from "./day-book";
import { Dues } from "./dues";
import { Setup } from "./setup";
import type { Can, Overview } from "./types";

type Tab = "collect" | "dues" | "daybook" | "approvals" | "setup";

export function FeesPage({ can }: { can: Can }) {
  const [ov, setOv] = useState<Overview | null>(null);
  const [tab, setTab] = useState<Tab>("collect");
  const [student, setStudent] = useState<string | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setOv(await sb<Overview>("fees/overview"));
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
        <PageHeader title="Fees" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Fees are not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            Upgrade to ShikshaBlox Lite or Standard to collect fees and issue receipts.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!ov) return <Loading />;

  const has = (f: string) => ov.features.includes(f);
  const tabs: [Tab, string][] = [
    ["collect", "Students & collection"],
    ["dues", "Dues"],
    ["daybook", "Day book"],
  ];
  if ((can.manage || can.approve) && (has("concessions") || has("refunds")))
    tabs.push(["approvals", "Concessions & refunds"]);
  if (can.manage) tabs.push(["setup", "Fee setup"]);

  return (
    <div>
      <PageHeader title="Fees" subtitle={`Academic year ${ov.year}`} />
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
      {tab === "collect" ? (
        <Collect ov={ov} can={can} studentId={student} onStudent={setStudent} />
      ) : tab === "dues" ? (
        <Dues
          ov={ov}
          can={can}
          onOpen={(id) => {
            setStudent(id);
            setTab("collect");
          }}
        />
      ) : tab === "daybook" ? (
        <DayBookView ov={ov} can={can} />
      ) : tab === "approvals" ? (
        <Approvals ov={ov} can={can} />
      ) : (
        <Setup ov={ov} onChange={setOv} />
      )}
    </div>
  );
}
