"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, inputCls, useAction } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import { sb } from "@/lib/studio";
import type { Home, Send } from "./types";

export function People({ h, send }: { h: Home; send: Send }) {
  const [adding, setAdding] = useState(false);
  const [q, setQ] = useState("");
  const { run } = useAction();
  const shown = h.alumni.filter((a) =>
    `${a.name} ${a.batchYear} ${a.city ?? ""} ${a.occupation ?? ""}`
      .toLowerCase()
      .includes(q.toLowerCase()),
  );
  const download = async () => {
    const r = await run("csv", () => sb<{ csv: string }>("alumni/contacts.csv"));
    if (!r) return;
    const url = URL.createObjectURL(new Blob(["﻿", r.csv], { type: "text/csv;charset=utf-8" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "alumni-contacts.csv";
    a.click();
    URL.revokeObjectURL(url);
  };
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-2">
        <Btn variant="primary" onClick={() => setAdding(true)}>
          Add a person
        </Btn>
        <Btn
          onClick={() =>
            void send("alumni/people/import-leavers", {}, "Former students brought in")
          }
        >
          Bring in former students
        </Btn>
        <Btn onClick={() => void download()}>Contact list (CSV)</Btn>
      </div>
      {adding && (
        <RecordForm
          submit="Save person"
          fields={[
            { name: "name", label: "Name", required: true, maxLength: 120 },
            { name: "batchYear", label: "Year of leaving", type: "number", required: true },
            { name: "phone", label: "Telephone", maxLength: 20 },
            { name: "email", label: "Email", maxLength: 200 },
            { name: "city", label: "City", maxLength: 80 },
            { name: "occupation", label: "Occupation", maxLength: 120 },
            { name: "mentoringAreas", label: "Can mentor in", maxLength: 300 },
            { name: "mayContact", label: "Has agreed to be contacted", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            if (await send("alumni/people", v, "Saved")) setAdding(false);
          }}
          onCancel={() => setAdding(false)}
        />
      )}
      <input
        className={inputCls}
        type="search"
        aria-label="Find a person"
        placeholder="Name, year, city or work"
        value={q}
        onChange={(e) => setQ(e.target.value)}
      />
      {shown.length === 0 && <Empty>Nobody found.</Empty>}
      {shown.slice(0, 200).map((a) => (
        <Card key={a.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">
              {a.name} · {a.batchYear}
            </span>
            <span className="text-ink-muted block text-xs">
              {[a.occupation, a.city, a.phone, a.email].filter(Boolean).join(" · ")}
              {a.mayContact ? " · may be contacted" : ""}
            </span>
            {a.status === "PENDING" && (
              <span className="block text-xs">
                {a.match
                  ? `Former student with this name: ${a.match}`
                  : "No former student with this name found."}
              </span>
            )}
          </span>
          <Badge
            tone={a.status === "VERIFIED" ? "green" : a.status === "PENDING" ? "amber" : "gray"}
          >
            {a.status === "VERIFIED"
              ? "Verified"
              : a.status === "PENDING"
                ? "To check"
                : "Rejected"}
          </Badge>
          {a.status === "PENDING" && (
            <>
              <Btn
                size="sm"
                variant="success"
                aria-label={`Verify ${a.name}`}
                onClick={() =>
                  void send(`alumni/people/${a.id}/decide`, { verify: true }, "Verified")
                }
              >
                Verify
              </Btn>
              <Btn
                size="sm"
                aria-label={`Reject ${a.name}`}
                onClick={() =>
                  void send(`alumni/people/${a.id}/decide`, { verify: false }, "Rejected")
                }
              >
                Reject
              </Btn>
            </>
          )}
          <Btn
            size="sm"
            variant="ghost"
            aria-label={`Erase ${a.name}`}
            onClick={() => void send(`alumni/people/${a.id}`, undefined, "Record erased", "DELETE")}
          >
            Erase
          </Btn>
        </Card>
      ))}
    </div>
  );
}
