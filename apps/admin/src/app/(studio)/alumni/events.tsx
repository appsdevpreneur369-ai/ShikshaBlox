"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import { RecordForm, timeText, useLoad } from "@/components/forms";
import type { Event, Home, Send } from "./types";

const local = (iso: string) =>
  new Date(new Date(iso).getTime() + 330 * 60000).toISOString().slice(0, 16);

export function Events({ h, send }: { h: Home; send: Send }) {
  const [editing, setEditing] = useState<Event | "new" | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  return (
    <div className="space-y-3">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save event"
          initial={
            editing === "new"
              ? { published: true }
              : { ...editing, startsAt: local(editing.startsAt) }
          }
          fields={[
            { name: "title", label: "Title", required: true, maxLength: 120 },
            { name: "startsAt", label: "Date and time", type: "datetime", required: true },
            { name: "venue", label: "Venue", maxLength: 200 },
            { name: "capacity", label: "Places (empty for no limit)", type: "number" },
            { name: "details", label: "Details", type: "textarea", maxLength: 2000 },
            { name: "published", label: "Show on the website", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              editing === "new" ? "alumni/events" : `alumni/events/${editing.id}`,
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
          Add an event
        </Btn>
      )}
      {h.events.length === 0 && <Empty>No events yet.</Empty>}
      {h.events.map((e) => (
        <Card key={e.id} className="space-y-2 p-3 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{e.title}</span>
              <span className="text-ink-muted block text-xs">
                {timeText(e.startsAt)} · {e.coming} coming
                {e.capacity ? ` of ${e.capacity}` : ""}
              </span>
            </span>
            <Badge tone={e.published ? "green" : "gray"}>
              {e.published ? "On the website" : "Hidden"}
            </Badge>
            <Btn size="sm" aria-label={`Change ${e.title}`} onClick={() => setEditing(e)}>
              Change
            </Btn>
            <Btn
              size="sm"
              aria-label={`Replies to ${e.title}`}
              onClick={() => setOpen(open === e.id ? null : e.id)}
            >
              Replies
            </Btn>
          </div>
          {open === e.id && <Replies id={e.id} />}
        </Card>
      ))}
    </div>
  );
}

function Replies({ id }: { id: string }) {
  const { data } = useLoad<{ name: string; phone: string; guests: number }[]>(
    `alumni/events/${id}/replies`,
  );
  if (data && data.length === 0) return <p className="text-ink-muted">No replies yet.</p>;
  return (
    <ul>
      {(data ?? []).map((r) => (
        <li key={r.phone}>
          {r.name} · {r.phone}
          {r.guests ? ` · ${r.guests} guests` : ""}
        </li>
      ))}
    </ul>
  );
}
