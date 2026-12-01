"use client";

import { useState } from "react";
import { Btn, Empty, Loading, useAction } from "@/components/kit";
import { options, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { TicketCard } from "./report";
import { PRIORITY, TICKET, type Work } from "./types";

export function WorkList() {
  const { data, error, setData } = useLoad<Work>("facilities/work");
  const [editing, setEditing] = useState<string | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  if (data.tickets.length === 0) return <Empty>No repair requests.</Empty>;
  return (
    <div className="space-y-2">
      {data.tickets.map((t) => (
        <TicketCard key={t.id} t={t}>
          {t.status !== "RESOLVED" &&
            t.status !== "CANCELLED" &&
            (editing === t.id ? (
              <RecordForm
                submit="Save update"
                initial={{
                  status: t.status === "OPEN" ? "IN_PROGRESS" : t.status,
                  priority: t.priority,
                  assignee: t.assignee,
                  costPaise: t.costPaise || null,
                }}
                fields={[
                  {
                    name: "status",
                    label: "Status",
                    type: "select",
                    required: true,
                    options: options(TICKET),
                  },
                  {
                    name: "priority",
                    label: "Priority",
                    type: "select",
                    required: true,
                    options: options(PRIORITY),
                  },
                  { name: "assignee", label: "Who is doing it", maxLength: 120 },
                  ...(data.vendors.length
                    ? [
                        {
                          name: "vendorId",
                          label: "Vendor",
                          type: "select" as const,
                          options: data.vendors.map((v) => [v.id, v.name] as const),
                        },
                      ]
                    : []),
                  { name: "costPaise", label: "Cost (₹)", type: "money" },
                  {
                    name: "note",
                    label: "Note (needed to close)",
                    maxLength: 500,
                    wide: true,
                  },
                ]}
                onSubmit={async (v) => {
                  const r = await run(
                    t.id,
                    () => sb<Work>(`facilities/requests/${t.id}`, { method: "PUT", body: v }),
                    "Updated",
                  );
                  if (r) {
                    setData(r);
                    setEditing(null);
                  }
                }}
                onCancel={() => setEditing(null)}
              />
            ) : (
              <Btn size="sm" aria-label={`Update ${t.number}`} onClick={() => setEditing(t.id)}>
                Update
              </Btn>
            ))}
        </TicketCard>
      ))}
    </div>
  );
}
