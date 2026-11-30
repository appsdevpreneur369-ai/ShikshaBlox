"use client";

import { useCallback, useEffect, useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { AttendanceTab } from "./attendance-tab";
import { Directory } from "./directory";
import { LeaveTab } from "./leave-tab";
import { Reports } from "./reports";
import { Setup } from "./setup";
import type { Overview } from "./types";

type Tab = "directory" | "attendance" | "leave" | "reports" | "setup";

export function StaffPage() {
  const [ov, setOv] = useState<Overview | null>(null);
  const [tab, setTab] = useState<Tab>("directory");
  const [open, setOpen] = useState<string | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setOv(await sb<Overview>("hr/overview"));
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
        <PageHeader title="Staff" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Staff and HR are not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            Upgrade to ShikshaBlox Standard, or add HR to your plan.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!ov) return <Loading />;

  const has = (f: string) => ov.features.includes(f);
  const tabs: [Tab, string][] = [["directory", "Staff list"]];
  if (has("staff_attendance")) tabs.push(["attendance", "Attendance"]);
  if (has("staff_leave")) tabs.push(["leave", "Leave"]);
  tabs.push(["reports", "Register & alerts"], ["setup", "HR setup"]);

  return (
    <div>
      <PageHeader title="Staff" subtitle={`${ov.active} working here · ${ov.teaching} teaching`} />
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
      {tab === "directory" ? (
        <Directory ov={ov} openId={open} onOpen={setOpen} onChanged={load} />
      ) : tab === "attendance" ? (
        <AttendanceTab />
      ) : tab === "leave" ? (
        <LeaveTab />
      ) : tab === "reports" ? (
        <Reports
          ov={ov}
          onOpen={(id) => {
            setOpen(id);
            setTab("directory");
          }}
        />
      ) : (
        <Setup ov={ov} onChange={setOv} />
      )}
    </div>
  );
}
