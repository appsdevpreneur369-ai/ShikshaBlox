"use client";

import { useState } from "react";
import { Btn, Card } from "@/components/kit";
import { options, RecordForm } from "@/components/forms";
import type { Send } from "./hostel-page";
import { KIND, type Home, type House } from "./types";

export function Rooms({ h, send }: { h: Home; send: Send }) {
  const [editing, setEditing] = useState<House | "new" | null>(null);
  const [adding, setAdding] = useState<string | null>(null);
  return (
    <div className="space-y-3">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save hostel"
          initial={editing === "new" ? { kind: "MIXED" } : editing}
          fields={[
            { name: "name", label: "Name", required: true, maxLength: 80 },
            { name: "kind", label: "For", type: "select", required: true, options: options(KIND) },
            {
              name: "wardenUserId",
              label: "Warden",
              type: "select",
              options: h.wardens.map((w) => [w.id, w.name]),
            },
            { name: "phone", label: "Hostel telephone", maxLength: 20 },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              editing === "new" ? "hostel/houses" : `hostel/houses/${editing.id}`,
              v,
              "Saved",
              editing === "new" ? "POST" : "PUT",
            );
            if (ok) setEditing(null);
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setEditing("new")}>
          Add a hostel
        </Btn>
      )}
      {h.houses.map((x) => (
        <Card key={x.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="flex-1 font-semibold">
              {x.name} · {KIND[x.kind]}
              {x.warden ? ` · ${x.warden}` : ""}
            </span>
            <Btn size="sm" aria-label={`Change ${x.name}`} onClick={() => setEditing(x)}>
              Change
            </Btn>
            <Btn size="sm" aria-label={`Add a room to ${x.name}`} onClick={() => setAdding(x.id)}>
              Add room
            </Btn>
          </p>
          <p>
            {x.rooms.map((r) => `${r.name}: ${r.taken} of ${r.beds}`).join(" · ") ||
              "No rooms yet."}
          </p>
          {adding === x.id && (
            <RecordForm
              submit="Add room"
              fields={[
                { name: "name", label: "Room", required: true, maxLength: 20 },
                { name: "beds", label: "Beds", type: "number", required: true },
              ]}
              onSubmit={async (v) => {
                if (await send(`hostel/houses/${x.id}/rooms`, v, "Room added")) setAdding(null);
              }}
              onCancel={() => setAdding(null)}
            />
          )}
        </Card>
      ))}
    </div>
  );
}
