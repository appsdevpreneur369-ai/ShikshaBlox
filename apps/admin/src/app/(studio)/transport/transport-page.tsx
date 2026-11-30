"use client";

import { useCallback, useEffect, useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { Billing } from "./billing";
import { Fleet } from "./fleet";
import { Routes } from "./routes";
import { Seats } from "./seats";
import { Today } from "./today";
import type { Overview } from "./types";

type Tab = "today" | "routes" | "children" | "fleet" | "fees";

export function TransportPage({ office, billing }: { office: boolean; billing: boolean }) {
  const [ov, setOv] = useState<Overview | null>(null);
  const [tab, setTab] = useState<Tab>(office ? "today" : "fees");
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!office) return;
    try {
      setOv(await sb<Overview>("transport/overview"));
    } catch (e) {
      if (e instanceof StudioError && e.status === 403) setBlocked(true);
      else setFailed(e instanceof Error ? e.message : "Something went wrong.");
    }
  }, [office]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (blocked)
    return (
      <div>
        <PageHeader title="Transport" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Transport is not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            Upgrade to ShikshaBlox Standard, or add transport to your plan.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (office && !ov) return <Loading />;

  const has = (f: string) => !ov || ov.features.includes(f);
  const tabs: [Tab, string][] = [];
  if (office) {
    tabs.push(["today", "Today"], ["routes", "Routes & stops"]);
    if (has("seat_allocation")) tabs.push(["children", "Children"]);
    tabs.push(["fleet", "Vehicles & crew"]);
  }
  if (billing && has("route_billing")) tabs.push(["fees", "Route fees"]);

  return (
    <div>
      <PageHeader
        title="Transport"
        subtitle={
          ov
            ? `${ov.routes.filter((r) => r.active).length} route(s) · ${ov.alerts.length} item(s) need attention`
            : "Route fees"
        }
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
      {tab === "fees" ? (
        <Billing routes={ov?.routes ?? []} />
      ) : !ov ? (
        <Loading />
      ) : tab === "today" ? (
        <Today ov={ov} />
      ) : tab === "routes" ? (
        <Routes ov={ov} onChange={setOv} />
      ) : tab === "children" ? (
        <Seats ov={ov} onChanged={load} />
      ) : (
        <Fleet ov={ov} onChange={setOv} />
      )}
    </div>
  );
}
