"use client";

import { useState } from "react";
import { Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { Counter } from "./counter";
import { MenuSetup } from "./menu";
import { Register } from "./register";
import { Serving } from "./serving";
import type { Home } from "./types";

type Tab = "counter" | "serving" | "menu" | "register";

export function MealsPage() {
  const [tab, setTab] = useState<Tab>("counter");
  const { data, error, setData, reload } = useLoad<Home>("meals/home");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const tabs: [Tab, string][] = [
    ["counter", "Counter"],
    ["serving", "Serving"],
    ...(data.manager
      ? ([
          ["menu", "Menu & dishes"],
          ["register", "Register"],
        ] as [Tab, string][])
      : []),
  ];
  return (
    <div>
      <PageHeader title="Canteen" />
      <Tabs
        tabs={tabs}
        value={tab}
        onChange={(t) => {
          setTab(t);
          reload();
        }}
      />
      {tab === "counter" ? (
        <Counter manager={data.manager} allergens={data.allergens} />
      ) : tab === "serving" ? (
        <Serving />
      ) : tab === "menu" ? (
        <MenuSetup home={data} onChange={setData} />
      ) : (
        <Register />
      )}
    </div>
  );
}
