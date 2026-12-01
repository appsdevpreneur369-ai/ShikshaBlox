"use client";

import { useState } from "react";
import { Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, Tabs, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Events } from "./events";
import { Gifts, Mentoring } from "./more";
import { People } from "./people";
import type { Home, Send } from "./types";

type Tab = "people" | "events" | "mentoring" | "gifts";

export function AlumniPage() {
  const [tab, setTab] = useState<Tab>("people");
  const { data: h, error, setData } = useLoad<Home>("alumni");
  const { run } = useAction();
  if (!h) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, body, ok, method) => {
    const r = await run(path, () => sb<Home>(path, { method: method ?? "POST", body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const waiting = h.alumni.filter((a) => a.status === "PENDING").length;
  return (
    <div>
      <PageHeader
        title="Alumni"
        subtitle="Former students register on your website's /alumni page."
      />
      <Tabs
        tabs={[
          ["people", `People${waiting ? ` (${waiting} to check)` : ""}`],
          ["events", "Events"],
          ["mentoring", "Mentoring"],
          ["gifts", "Gifts"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "people" ? (
        <People h={h} send={send} />
      ) : tab === "events" ? (
        <Events h={h} send={send} />
      ) : tab === "mentoring" ? (
        <Mentoring h={h} send={send} />
      ) : (
        <Gifts h={h} send={send} />
      )}
    </div>
  );
}
