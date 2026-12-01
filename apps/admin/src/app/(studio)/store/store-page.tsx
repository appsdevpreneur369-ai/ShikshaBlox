"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Counter } from "./counter";
import { Days } from "./days";
import { Orders } from "./orders";
import { Products } from "./products";
import type { Catalogue } from "./types";

type Tab = "counter" | "orders" | "day" | "products";

export function StorePage({ manage }: { manage: boolean }) {
  const [tab, setTab] = useState<Tab>("counter");
  const { data, error, setData, reload } = useLoad<Catalogue>("store/catalogue");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const tabs: [Tab, string][] = [
    ["counter", "Counter"],
    ["orders", "Pre-orders"],
    ["day", "Day's sales"],
    ...(manage ? ([["products", "Products"]] as [Tab, string][]) : []),
  ];
  return (
    <div>
      <PageHeader title="School store" />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "counter" ? (
        <Counter c={data} onSold={reload} />
      ) : tab === "orders" ? (
        <Orders fees={data.fees} />
      ) : tab === "day" ? (
        <Days />
      ) : (
        <Products c={data} onChange={setData} />
      )}
    </div>
  );
}
