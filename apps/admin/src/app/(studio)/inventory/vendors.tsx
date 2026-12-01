"use client";

import { useState } from "react";
import { Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import type { Vendor } from "./types";

export function Vendors() {
  const { data, error, setData } = useLoad<Vendor[]>("inventory/vendors");
  const [editing, setEditing] = useState<Vendor | "new" | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-3">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save vendor"
          initial={editing === "new" ? { active: true } : editing}
          fields={[
            { name: "name", label: "Name", required: true, maxLength: 120 },
            { name: "contact", label: "Contact person", maxLength: 120 },
            { name: "phone", label: "Phone", maxLength: 20 },
            { name: "email", label: "Email", maxLength: 200 },
            { name: "gstin", label: "GSTIN", maxLength: 15 },
            { name: "address", label: "Address", type: "textarea", maxLength: 500 },
            { name: "active", label: "In use", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const r = await run(
              "vendor",
              () =>
                sb<Vendor[]>(
                  editing === "new" ? "inventory/vendors" : `inventory/vendors/${editing.id}`,
                  { method: editing === "new" ? "POST" : "PUT", body: v },
                ),
              "Vendor saved",
            );
            if (r) {
              setData(r);
              setEditing(null);
            }
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setEditing("new")}>
          Add a vendor
        </Btn>
      )}
      {data.length === 0 && <Empty>No vendors yet.</Empty>}
      {data.map((v) => (
        <Card key={v.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">{v.name}</span>
            <span className="text-ink-muted block text-xs">
              {[v.contact, v.phone, v.email, v.gstin].filter(Boolean).join(" · ")}
              {v.active ? "" : " · not in use"}
            </span>
          </span>
          <Btn size="sm" aria-label={`Change ${v.name}`} onClick={() => setEditing(v)}>
            Change
          </Btn>
        </Card>
      ))}
    </div>
  );
}
