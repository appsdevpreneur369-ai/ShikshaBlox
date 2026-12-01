"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, rupees, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { ProgramForm, ProgramView } from "./program";
import { BASIS, type Detail, type Overview } from "./types";

export function AftercarePage() {
  const [open, setOpen] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const { data: o, error, reload } = useLoad<Overview>("aftercare");
  const { run } = useAction();
  if (!o) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <ProgramView
        key={open}
        id={open}
        billing={o.billing}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-4">
      <PageHeader title="After school and day-care" />
      {o.manager &&
        (adding ? (
          <ProgramForm
            onCancel={() => setAdding(false)}
            onSubmit={async (v) => {
              const r = await run(
                "add",
                () => sb<Detail>("aftercare/programs", { body: v }),
                "Programme added",
              );
              if (r) {
                setAdding(false);
                setOpen(r.program.id);
              }
            }}
          />
        ) : (
          <Btn variant="primary" onClick={() => setAdding(true)}>
            Add a programme
          </Btn>
        ))}
      {o.programs.length === 0 && <Empty>No programmes yet.</Empty>}
      <ul className="grid gap-2 sm:grid-cols-2">
        {o.programs.map((p) => (
          <li key={p.id}>
            <button type="button" className="w-full text-left" onClick={() => setOpen(p.id)}>
              <Card className="p-4 text-sm">
                <p className="font-semibold">{p.name}</p>
                <p className="text-ink-muted text-xs">
                  {p.meets}
                  {p.provider ? ` · ${p.provider}` : ""}
                </p>
                <p className="mt-1">
                  {p.booked} of {p.capacity} places
                  {p.waiting ? ` · ${p.waiting} waiting` : ""}
                  {p.requested ? ` · ${p.requested} in the draw` : ""}
                </p>
                <p className="mt-1 flex flex-wrap gap-1">
                  {p.feePaise > 0 && (
                    <Badge>
                      {rupees(p.feePaise)} {BASIS[p.feeBasis]}
                    </Badge>
                  )}
                  {p.kind === "DAYCARE" && <Badge tone="blue">Day-care</Badge>}
                  {!p.active && <Badge>Not running</Badge>}
                </p>
              </Card>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
