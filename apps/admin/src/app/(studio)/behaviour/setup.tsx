"use client";

import { useState } from "react";
import { Badge, Btn, Card, useAction } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import { sb } from "@/lib/studio";
import type { Category, Overview } from "./types";

export function Setup({ o, onChange }: { o: Overview; onChange: (o: Overview) => void }) {
  const [editing, setEditing] = useState<Category | "new" | null>(null);
  const { run } = useAction();
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Overview>(path, { method, body }), ok);
    if (r) onChange(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-5">
      <section aria-labelledby="cat" className="space-y-2">
        <h2 id="cat" className="text-lg font-semibold">
          Categories
        </h2>
        {o.categories.length === 0 && (
          <Btn
            variant="primary"
            onClick={() => void send("behaviour/categories/usual", "POST", {}, "Categories added")}
          >
            Add the usual categories
          </Btn>
        )}
        {editing ? (
          <RecordForm
            key={editing === "new" ? "new" : editing.id}
            submit="Save category"
            initial={editing === "new" ? { kind: "POSITIVE", points: 1, active: true } : editing}
            fields={[
              { name: "name", label: "Name", required: true, maxLength: 60 },
              {
                name: "kind",
                label: "Kind",
                type: "select",
                required: true,
                options: [
                  ["POSITIVE", "Praise"],
                  ["CONCERN", "Concern"],
                ],
              },
              { name: "points", label: "Points (0 to 10)", type: "number", required: true },
              { name: "active", label: "In use", type: "checkbox" },
            ]}
            onSubmit={async (v) => {
              const ok = await send(
                editing === "new" ? "behaviour/categories" : `behaviour/categories/${editing.id}`,
                editing === "new" ? "POST" : "PUT",
                v,
                "Category saved",
              );
              if (ok) setEditing(null);
            }}
            onCancel={() => setEditing(null)}
          />
        ) : (
          <Btn size="sm" onClick={() => setEditing("new")}>
            Add a category
          </Btn>
        )}
        {o.categories.map((c) => (
          <Card key={c.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <Badge tone={c.kind === "POSITIVE" ? "green" : "amber"}>
              {c.kind === "POSITIVE" ? "Praise" : "Concern"}
            </Badge>
            <span className="min-w-32 flex-1">
              {c.name} · {c.points} points{c.active ? "" : " · not in use"}
            </span>
            <Btn size="sm" aria-label={`Change ${c.name}`} onClick={() => setEditing(c)}>
              Change
            </Btn>
          </Card>
        ))}
      </section>
      {o.stepsAvailable && (
        <section aria-labelledby="stp" className="space-y-2">
          <h2 id="stp" className="text-lg font-semibold">
            Follow-up steps
          </h2>
          {o.steps.map((s) => (
            <Card key={s.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                {s.points} concern points in {s.windowDays} days: {s.suggestion}
              </span>
              <Btn
                size="sm"
                aria-label={`Remove step ${s.suggestion}`}
                onClick={() =>
                  void send(`behaviour/steps/${s.id}`, "DELETE", undefined, "Step removed")
                }
              >
                Remove
              </Btn>
            </Card>
          ))}
          <RecordForm
            submit="Add step"
            fields={[
              { name: "points", label: "Concern points", type: "number", required: true },
              { name: "windowDays", label: "Within how many days", type: "number", required: true },
              {
                name: "suggestion",
                label: "Suggested follow-up",
                required: true,
                maxLength: 200,
                wide: true,
              },
            ]}
            onSubmit={(v) => send("behaviour/steps", "POST", v, "Step added")}
          />
        </section>
      )}
    </div>
  );
}
