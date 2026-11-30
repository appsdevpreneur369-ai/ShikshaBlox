"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Badge, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { LEG_LABEL, clock, day, todayIst, type Overview, type TripSummary } from "./types";

export function Today({ ov }: { ov: Overview }) {
  const [date, setDate] = useState(todayIst());
  const [trips, setTrips] = useState<TripSummary[] | null>(null);
  const { run } = useAction();
  const boarding = ov.features.includes("boarding");
  useEffect(() => {
    if (!boarding) return;
    const t = setTimeout(
      () =>
        void run("trips", () => sb<TripSummary[]>(`transport/trips?date=${date}`)).then((r) =>
          setTrips(r ?? []),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [date, boarding, run]);

  return (
    <div className="space-y-6">
      <section aria-labelledby="att" className="space-y-2">
        <h2 id="att" className="text-lg font-semibold">
          Needs attention
        </h2>
        {ov.alerts.length === 0 ? (
          <Empty>No vehicle or crew document needs attention.</Empty>
        ) : (
          <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
            {ov.alerts.map((a, i) => (
              <li
                key={i}
                className="flex flex-wrap items-center justify-between gap-2 px-4 py-2.5 text-sm"
              >
                <span>
                  <span className="font-medium">{a.subject}</span> · {a.what}
                </span>
                <Badge tone={a.expired ? "red" : "amber"}>
                  {a.until ? `${a.expired ? "Expired" : "Expires"} ${day(a.until)}` : "Missing"}
                </Badge>
              </li>
            ))}
          </ul>
        )}
      </section>
      {boarding && (
        <section aria-labelledby="tr" className="space-y-3">
          <h2 id="tr" className="text-lg font-semibold">
            Trips
          </h2>
          <div className="flex flex-wrap items-end gap-3">
            <Field label="Day">
              <input
                className={inputCls}
                type="date"
                max={todayIst()}
                value={date}
                onChange={(e) => e.target.value && setDate(e.target.value)}
              />
            </Field>
            <Link href="/my-trips" className="text-primary text-sm font-semibold underline">
              Run a trip
            </Link>
          </div>
          {!trips ? (
            <Loading />
          ) : trips.length === 0 ? (
            <Empty>No trips on this day.</Empty>
          ) : (
            <ul className="space-y-3">
              {trips.map((t) => (
                <li key={t.id}>
                  <Card className="space-y-1 p-4 text-sm">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="font-semibold">
                        Route {t.route} · {LEG_LABEL[t.direction]}
                      </p>
                      <Badge tone={t.status === "RUNNING" ? "blue" : "green"}>
                        {t.status === "RUNNING" ? "On the way" : "Finished"}
                      </Badge>
                    </div>
                    <p className="text-ink-muted text-xs">
                      Started {clock(t.startedAt)}
                      {t.endedAt ? `, finished ${clock(t.endedAt)}` : ""}
                      {t.delayMinutes ? ` · reported ${t.delayMinutes} min late` : ""}
                    </p>
                    <p>
                      {t.riders} {t.riders === 1 ? "child" : "children"}: {t.travelled} travelled,{" "}
                      {t.absent} did not travel
                      {t.open ? `, ${t.open} not yet accounted for` : ""}
                      {t.extras ? ` · ${t.extras} not on the list` : ""}
                    </p>
                    {t.overrideReason && (
                      <p className="text-amber-800">
                        Allowed with expired documents: {t.overrideReason}
                      </p>
                    )}
                  </Card>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
    </div>
  );
}
