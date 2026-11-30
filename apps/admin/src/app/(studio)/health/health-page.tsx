"use client";

import { useState } from "react";
import { PageHeader } from "@/components/kit";
import { Medicines } from "./medicines";
import { RecordView } from "./record";
import { Room } from "./room";
import { Search } from "./search";

type Tab = "room" | "students" | "medicines";

export function HealthPage() {
  const [tab, setTab] = useState<Tab>("room");
  const [open, setOpen] = useState<string | null>(null);
  const tabs: [Tab, string][] = [
    ["room", "In the health room"],
    ["students", "Student records"],
    ["medicines", "Medicines"],
  ];
  const show = (id: string) => {
    setOpen(id);
    setTab("students");
  };
  return (
    <div>
      <PageHeader title="Health room" />
      <p className="text-ink-muted mb-4 text-sm">
        Health records are confidential. Opening them is written to the school&apos;s audit log.
      </p>
      <div className="mb-5 flex flex-wrap gap-2">
        {tabs.map(([k, label]) => (
          <button
            key={k}
            type="button"
            onClick={() => {
              setTab(k);
              setOpen(null);
            }}
            className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition ${tab === k ? "bg-primary text-on-primary" : "text-ink-muted hover:text-ink bg-white ring-1 ring-black/10"}`}
          >
            {label}
          </button>
        ))}
      </div>
      {tab === "room" ? (
        <Room onOpen={show} />
      ) : tab === "medicines" ? (
        <Medicines onOpen={show} />
      ) : open ? (
        <RecordView key={open} id={open} onClose={() => setOpen(null)} />
      ) : (
        <Search label="Child's name or admission number" onPick={(p) => setOpen(p.id)} />
      )}
    </div>
  );
}
