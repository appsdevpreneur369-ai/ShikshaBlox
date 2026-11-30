"use client";

import { useCallback, useEffect, useState } from "react";
import {
  Badge,
  Btn,
  Card,
  Empty,
  Field,
  Loading,
  PageHeader,
  inputCls,
  useAction,
} from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { LEG_LABEL, clock } from "../transport/types";
import { TripRun, type Trip } from "./trip-run";

type MyRoute = {
  id: string;
  code: string;
  name: string;
  vehicle?: string | null;
  pickupRiders: number;
  dropRiders: number;
  problems: string[];
  today: { id: string; direction: "PICKUP" | "DROP"; status: string; startedAt: string }[];
};

export function MyTrips() {
  const [routes, setRoutes] = useState<MyRoute[] | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [trip, setTrip] = useState<Trip | null>(null);
  const [reason, setReason] = useState<Record<string, string>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    try {
      setRoutes(await sb<MyRoute[]>("my-trips"));
    } catch (e) {
      setMessage(
        e instanceof StudioError && e.status === 403
          ? "Bus boarding is not part of your school's plan yet."
          : "The school could not be reached. Check your signal and try again.",
      );
    }
  }, []);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (trip)
    return (
      <TripRun
        first={trip}
        onBack={() => {
          setTrip(null);
          void load();
        }}
      />
    );
  if (message)
    return (
      <div className="space-y-4">
        <PageHeader title="My trips" />
        <Empty>{message}</Empty>
        <Btn
          onClick={() => {
            setMessage(null);
            void load();
          }}
        >
          Try again
        </Btn>
      </div>
    );
  if (!routes) return <Loading />;

  return (
    <div className="space-y-4">
      <PageHeader title="My trips" subtitle="Start a trip, then mark each child." />
      {routes.length === 0 && (
        <Empty>No route is assigned to you. Ask the transport office to add you to a route.</Empty>
      )}
      {routes.map((r) => (
        <Card key={r.id} className="space-y-3">
          <div>
            <h2 className="text-lg font-semibold">
              Route {r.code} · {r.name}
            </h2>
            <p className="text-ink-muted text-sm">{r.vehicle ?? "No vehicle"}</p>
          </div>
          {r.problems.length > 0 && (
            <div className="space-y-2 rounded-xl bg-red-50 p-3 text-sm text-red-800">
              <p>{r.problems.join(". ")}.</p>
              <Field label={`Reason to run route ${r.code} anyway (transport manager)`}>
                <input
                  className={inputCls}
                  maxLength={200}
                  value={reason[r.id] ?? ""}
                  onChange={(e) => setReason({ ...reason, [r.id]: e.target.value })}
                />
              </Field>
            </div>
          )}
          <div className="grid gap-2 sm:grid-cols-2">
            {(["PICKUP", "DROP"] as const).map((leg) => {
              const existing = r.today.find((t) => t.direction === leg);
              const count = leg === "PICKUP" ? r.pickupRiders : r.dropRiders;
              return existing ? (
                <Btn
                  key={leg}
                  busy={busy === existing.id}
                  className="h-auto! py-3"
                  aria-label={`Open the ${LEG_LABEL[leg].toLowerCase()} trip of route ${r.code}`}
                  onClick={async () => {
                    const t = await run(existing.id, () => sb<Trip>(`my-trips/${existing.id}`));
                    if (t) setTrip(t);
                  }}
                >
                  <span className="flex flex-col items-center">
                    <span>{LEG_LABEL[leg]}</span>
                    <Badge tone={existing.status === "RUNNING" ? "blue" : "green"}>
                      {existing.status === "RUNNING"
                        ? `Started ${clock(existing.startedAt)}`
                        : "Finished"}
                    </Badge>
                  </span>
                </Btn>
              ) : (
                <Btn
                  key={leg}
                  variant="primary"
                  className="h-auto! py-3"
                  busy={busy === `${r.id}-${leg}`}
                  aria-label={`Start ${LEG_LABEL[leg].toLowerCase()} on route ${r.code}`}
                  onClick={async () => {
                    const t = await run(`${r.id}-${leg}`, () =>
                      sb<Trip>("my-trips", {
                        body: {
                          routeId: r.id,
                          direction: leg,
                          overrideReason: reason[r.id] || null,
                        },
                      }),
                    );
                    if (t) setTrip(t);
                  }}
                >
                  Start {LEG_LABEL[leg].toLowerCase()} · {count}
                </Btn>
              );
            })}
          </div>
        </Card>
      ))}
    </div>
  );
}
