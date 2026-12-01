"use client";

import { useState } from "react";
import { Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, Tabs, Tiles, useLoad, type Values } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Boarders } from "./boarders";
import { Charges } from "./charges";
import { Outings } from "./outings";
import { RollCallView } from "./roll-call";
import { Rooms } from "./rooms";
import type { Home } from "./types";

type Tab = "roll" | "outings" | "boarders" | "rooms" | "charges";

export type Send = (
  path: string,
  body: Values | object,
  ok: string,
  method?: string,
) => Promise<boolean>;

export function HostelPage() {
  const [tab, setTab] = useState<Tab>("roll");
  const { data: h, error, setData, reload } = useLoad<Home>("hostel");
  const { run } = useAction();
  if (!h) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, body, ok, method) => {
    const r = await run(path, () => sb<Home>(path, { method: method ?? "POST", body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const tabs: [Tab, string][] = [
    ["roll", "Roll call"],
    ["outings", `Outings & visitors`],
    ["boarders", "Boarders"],
    ...(h.manager ? ([["rooms", "Hostels & rooms"]] as [Tab, string][]) : []),
    ...(h.billing ? ([["charges", "Charges"]] as [Tab, string][]) : []),
  ];
  return (
    <div>
      <PageHeader title="Hostel" />
      <Tiles
        items={[
          ["Boarders", h.boarders.length],
          ["Out now", h.boarders.filter((b) => b.away).length],
          ["Overdue back", h.outings.filter((o) => o.overdue).length],
          ["Outing requests", h.outings.filter((o) => o.status === "REQUESTED").length],
        ]}
      />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "roll" ? (
        <RollCallView houses={h.houses} />
      ) : tab === "outings" ? (
        <Outings h={h} send={send} />
      ) : tab === "boarders" ? (
        <Boarders h={h} send={send} />
      ) : tab === "rooms" ? (
        <Rooms h={h} send={send} />
      ) : (
        <Charges />
      )}
    </div>
  );
}
