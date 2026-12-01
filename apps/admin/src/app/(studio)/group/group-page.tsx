"use client";

import { useState } from "react";
import { Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Membership } from "./membership";
import { Policies } from "./policies";
import { Report } from "./report";
import { Transfers } from "./transfers";
import type { Home, Send } from "./types";

type Tab = "group" | "report" | "policies" | "transfers";

export function GroupPage() {
  const [tab, setTab] = useState<Tab>("group");
  const { data: h, error, setData, reload } = useLoad<Home>("group");
  const { run } = useAction();
  if (!h) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<Home>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const inGroup = !!h.group || h.memberships.some((m) => m.status === "JOINED");
  const tabs: [Tab, string][] = [
    ["group", "Group"],
    ...(h.group ? ([["report", "Shared totals"]] as [Tab, string][]) : []),
    ...(inGroup
      ? ([
          ["policies", "Policies"],
          ["transfers", "Transfers"],
        ] as [Tab, string][])
      : h.transfers.length
        ? ([["transfers", "Transfers"]] as [Tab, string][])
        : []),
  ];
  return (
    <div>
      <PageHeader title="Group of schools" subtitle={`${h.school} · school code ${h.code}`} />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "group" ? (
        <Membership h={h} send={send} />
      ) : tab === "report" ? (
        <Report />
      ) : tab === "policies" ? (
        <Policies h={h} send={send} />
      ) : (
        <Transfers h={h} send={send} />
      )}
    </div>
  );
}
