"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, useAction } from "@/components/kit";
import { options, RecordForm, timeText } from "@/components/forms";
import { sb } from "@/lib/studio";
import { SPACE, type Home, type Space } from "./types";

export function Bookings({ home, onChange }: { home: Home; onChange: (h: Home) => void }) {
  const [space, setSpace] = useState<Space | "new" | null>(null);
  const { run } = useAction();
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Home>(path, { method, body }), ok);
    if (r) onChange(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-4">
      <RecordForm
        title="Book a room, hall or ground"
        submit="Book"
        fields={[
          {
            name: "spaceId",
            label: "Space",
            type: "select",
            required: true,
            options: home.spaces
              .filter((s) => s.active)
              .map((s) => [
                s.id,
                `${s.name}${s.capacity ? ` (${s.capacity})` : ""}${s.needsApproval ? " · needs approval" : ""}`,
              ]),
          },
          { name: "purpose", label: "For what", required: true, maxLength: 200 },
          { name: "startsAt", label: "From", type: "datetime", required: true },
          { name: "endsAt", label: "To", type: "datetime", required: true },
          { name: "attendees", label: "People expected", type: "number" },
        ]}
        onSubmit={(v) => send("facilities/bookings", "POST", v, "Booked")}
      />
      <h2 className="text-lg font-semibold">Coming bookings</h2>
      {home.bookings.length === 0 && <Empty>Nothing booked.</Empty>}
      {home.bookings.map((b) => (
        <Card key={b.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">
              {b.space} · {b.purpose}
            </span>
            <span className="text-ink-muted block text-xs">
              {timeText(b.startsAt)} to {timeText(b.endsAt)} · {b.requestedBy}
            </span>
          </span>
          <Badge tone={b.status === "APPROVED" ? "green" : "amber"}>
            {b.status === "APPROVED" ? "Booked" : "Waiting"}
          </Badge>
          {home.manager && b.status === "REQUESTED" && (
            <>
              <Btn
                size="sm"
                variant="success"
                aria-label={`Approve ${b.purpose}`}
                onClick={() =>
                  void send(`facilities/bookings/${b.id}/approve`, "POST", {}, "Approved")
                }
              >
                Approve
              </Btn>
              <Btn
                size="sm"
                aria-label={`Refuse ${b.purpose}`}
                onClick={() =>
                  void send(
                    `facilities/bookings/${b.id}/reject`,
                    "POST",
                    { reply: "Not available" },
                    "Refused",
                  )
                }
              >
                Refuse
              </Btn>
            </>
          )}
          {(home.manager || b.mine) && (
            <Btn
              size="sm"
              aria-label={`Cancel ${b.purpose}`}
              onClick={() =>
                void send(`facilities/bookings/${b.id}/cancel`, "POST", {}, "Cancelled")
              }
            >
              Cancel
            </Btn>
          )}
        </Card>
      ))}
      {home.manager && (
        <section aria-labelledby="spaces" className="space-y-2">
          <h2 id="spaces" className="text-lg font-semibold">
            Spaces
          </h2>
          {space ? (
            <RecordForm
              key={space === "new" ? "new" : space.id}
              submit="Save space"
              initial={space === "new" ? { kind: "ROOM", active: true } : space}
              fields={[
                { name: "name", label: "Name", required: true, maxLength: 80 },
                {
                  name: "kind",
                  label: "Kind",
                  type: "select",
                  required: true,
                  options: options(SPACE),
                },
                { name: "capacity", label: "Holds how many", type: "number" },
                { name: "needsApproval", label: "Bookings need approval", type: "checkbox" },
                { name: "active", label: "Can be booked", type: "checkbox" },
              ]}
              onSubmit={async (v) => {
                const ok = await send(
                  space === "new" ? "facilities/spaces" : `facilities/spaces/${space.id}`,
                  space === "new" ? "POST" : "PUT",
                  v,
                  "Saved",
                );
                if (ok) setSpace(null);
              }}
              onCancel={() => setSpace(null)}
            />
          ) : (
            <Btn size="sm" onClick={() => setSpace("new")}>
              Add a space
            </Btn>
          )}
          {home.spaces.map((s) => (
            <Card key={s.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                {s.name} · {SPACE[s.kind]}
                {s.active ? "" : " · closed"}
              </span>
              <Btn size="sm" aria-label={`Change ${s.name}`} onClick={() => setSpace(s)}>
                Change
              </Btn>
            </Card>
          ))}
        </section>
      )}
    </div>
  );
}
