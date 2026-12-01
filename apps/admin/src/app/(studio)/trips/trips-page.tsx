"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import { Problem, rupees, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { TripForm } from "./trip-form";
import { TripView } from "./trip-view";
import { STATUS, type Detail, type Overview } from "./types";

export function TripsPage() {
  const [open, setOpen] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const { data: o, error, reload } = useLoad<Overview>("trips");
  const { run } = useAction();
  if (!o) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <TripView
        key={open}
        id={open}
        colleagues={o.colleagues}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-4">
      <PageHeader
        title="Trips and excursions"
        subtitle="Propose, assess the risks, get approval, collect consent, then count everyone."
      />
      {adding ? (
        <TripForm
          onCancel={() => setAdding(false)}
          onSubmit={async (v) => {
            const r = await run("add", () => sb<Detail>("trips", { body: v }), "Trip proposed");
            if (r) {
              setAdding(false);
              setOpen(r.trip.id);
            }
          }}
        />
      ) : (
        <Btn variant="primary" onClick={() => setAdding(true)}>
          Propose a trip
        </Btn>
      )}
      {o.trips.length === 0 && <Empty>No trips yet.</Empty>}
      <ul className="space-y-2">
        {o.trips.map((t) => (
          <li key={t.id}>
            <button type="button" className="w-full text-left" onClick={() => setOpen(t.id)}>
              <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
                <span className="min-w-40 flex-1">
                  <span className="font-medium">{t.title}</span>
                  <span className="text-ink-muted block text-xs">
                    {t.destination} · {timeText(t.startsAt)}
                    {t.feePaise ? ` · ${rupees(t.feePaise)}` : ""} · {t.given} of {t.invited}{" "}
                    consented
                  </span>
                </span>
                <Badge
                  tone={
                    t.status === "APPROVED" ? "green" : t.status === "PROPOSED" ? "amber" : "gray"
                  }
                >
                  {STATUS[t.status]}
                </Badge>
              </Card>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
