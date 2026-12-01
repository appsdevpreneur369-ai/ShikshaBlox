"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Assets } from "./assets";
import { Orders } from "./orders";
import { MyRequests, Requests } from "./requests";
import { Stock } from "./stock";
import { Vendors } from "./vendors";

type Tab = "mine" | "requests" | "stock" | "orders" | "vendors" | "assets";

export function InventoryPage({ manage, approve }: { manage: boolean; approve: boolean }) {
  const [tab, setTab] = useState<Tab>(manage ? "stock" : approve ? "requests" : "mine");
  const { data: features, error } = useLoad<string[]>("inventory/features");
  if (!features) return error ? <Problem text={error} /> : <Loading />;
  const has = (f: string) => features.includes(f);
  const buyer = manage || approve;
  const tabs: [Tab, string, boolean][] = [
    ["stock", "Stock", manage && has("stock")],
    ["requests", "Staff requests", buyer && has("requisitions")],
    ["orders", "Purchase orders", buyer && has("purchase_orders")],
    ["vendors", "Vendors", manage && has("vendors")],
    ["assets", "Assets", manage && has("asset_register")],
    ["mine", "Ask for things", has("requisitions")],
  ];
  return (
    <div>
      <PageHeader title="Stores" />
      <Tabs
        tabs={tabs.filter((t) => t[2]).map(([k, label]) => [k, label])}
        value={tab}
        onChange={setTab}
      />
      {tab === "mine" ? (
        <MyRequests />
      ) : tab === "requests" ? (
        <Requests manage={manage} approve={approve} />
      ) : tab === "stock" ? (
        <Stock />
      ) : tab === "orders" ? (
        <Orders manage={manage} approve={approve} exports={has("purchase_export")} />
      ) : tab === "vendors" ? (
        <Vendors />
      ) : (
        <Assets />
      )}
    </div>
  );
}
