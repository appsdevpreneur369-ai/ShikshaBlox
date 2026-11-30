"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { ArrowLeft, Phone, Undo2 } from "lucide-react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { LEG_LABEL, clock } from "../transport/types";
import { applied, keep, pending, type Mark } from "./queue";

export type Trip = {
  id: string;
  route: string;
  direction: "PICKUP" | "DROP";
  vehicle?: string | null;
  status: "RUNNING" | "ENDED";
  startedAt: string;
  endedAt?: string | null;
  delayMinutes?: number | null;
  riders: {
    studentId: string;
    name: string;
    classLabel?: string | null;
    stop?: string | null;
    extra: boolean;
    state: string;
    guardian?: string | null;
    guardianPhone?: string | null;
    medicalAlerts?: string | null;
  }[];
  rejected: string[];
};

const STATE = {
  EXPECTED: { label: "Waiting", tone: "gray" },
  BOARDED: { label: "On board", tone: "blue" },
  ALIGHTED: { label: "Got off", tone: "green" },
  ABSENT: { label: "Not travelling", tone: "amber" },
} as const;

export function TripRun({ first, onBack }: { first: Trip; onBack: () => void }) {
  const [trip, setTrip] = useState(first);
  const [waiting, setWaiting] = useState<Mark[]>(() => pending(first.id));
  const [offline, setOffline] = useState(false);
  const [problems, setProblems] = useState<string[]>([]);
  const [empty, setEmpty] = useState(false);
  const [q, setQ] = useState("");
  const [found, setFound] = useState<{ id: string; name: string; classLabel?: string | null }[]>(
    [],
  );
  const [minutes, setMinutes] = useState("15");
  const { busy, run } = useAction();
  const sending = useRef(false);

  /** Sends what is waiting. Without signal the marks stay on the phone for the next attempt. */
  const send = useCallback(async () => {
    if (sending.current) return;
    sending.current = true;
    try {
      for (;;) {
        const batch = pending(first.id);
        if (!batch.length) break;
        const t = await sb<Trip>(`my-trips/${first.id}/marks`, { body: { marks: batch } });
        // Marks added while sending are still waiting.
        const left = pending(first.id).slice(batch.length);
        keep(first.id, left);
        setWaiting(left);
        setTrip(t);
        setOffline(false);
        if (t.rejected.length) setProblems(t.rejected);
      }
    } catch (e) {
      if (e instanceof StudioError && e.status < 500) {
        // The school refused them (for example the trip has ended): stop retrying.
        keep(first.id, []);
        setWaiting([]);
        setProblems([e.message]);
      } else setOffline(true);
    } finally {
      sending.current = false;
    }
  }, [first.id]);

  useEffect(() => {
    const t = setTimeout(() => void send(), 0);
    const again = setInterval(() => void send(), 15000);
    const online = () => void send();
    window.addEventListener("online", online);
    return () => {
      clearTimeout(t);
      clearInterval(again);
      window.removeEventListener("online", online);
    };
  }, [send]);

  const mark = (studentId: string, action: Mark["action"]) => {
    const next = [...pending(first.id), { studentId, action, at: new Date().toISOString() }];
    keep(first.id, next);
    setWaiting(next);
    setProblems([]);
    void send();
  };

  const riders = trip.riders.map((r) => ({
    ...r,
    state: applied(
      r.state,
      waiting.filter((m) => m.studentId === r.studentId),
    ) as keyof typeof STATE,
  }));
  const count = (s: string) => riders.filter((r) => r.state === s).length;
  const running = trip.status === "RUNNING";
  const stops = [...new Set(riders.map((r) => r.stop ?? "Not on the list"))];

  return (
    <div className="space-y-4">
      <Btn size="sm" variant="ghost" onClick={onBack}>
        <ArrowLeft className="size-4" aria-hidden /> My routes
      </Btn>
      <Card className="space-y-1">
        <h1 className="text-xl font-bold">
          {trip.route} · {LEG_LABEL[trip.direction]}
        </h1>
        <p className="text-ink-muted text-sm">
          {trip.vehicle} · started {clock(trip.startedAt)}
          {trip.endedAt ? ` · finished ${clock(trip.endedAt)}` : ""}
        </p>
        <p className="font-medium" role="status">
          {count("EXPECTED")} waiting · {count("BOARDED")} on board · {count("ALIGHTED")} got off ·{" "}
          {count("ABSENT")} not travelling
        </p>
        {waiting.length > 0 && (
          <p className="rounded-xl bg-amber-50 px-3 py-2 text-sm text-amber-900">
            {waiting.length} mark(s) saved on this phone,{" "}
            {offline ? "waiting for signal" : "sending"}…
          </p>
        )}
        {problems.map((p) => (
          <p key={p} role="alert" className="text-sm text-red-700">
            {p}
          </p>
        ))}
      </Card>

      {stops.map((stop) => (
        <section key={stop} className="space-y-2">
          <h2 className="font-semibold">{stop}</h2>
          <ul className="space-y-2">
            {riders
              .filter((r) => (r.stop ?? "Not on the list") === stop)
              .map((r) => (
                <li key={r.studentId}>
                  <Card className="space-y-2 p-4">
                    <div className="flex items-start justify-between gap-2">
                      <div className="text-sm">
                        <p className="text-base font-semibold">{r.name}</p>
                        <p className="text-ink-muted text-xs">
                          {r.classLabel}
                          {r.extra ? " · not on this route's list" : ""}
                        </p>
                        {r.medicalAlerts && (
                          <p className="text-xs text-red-700">Medical: {r.medicalAlerts}</p>
                        )}
                      </div>
                      <Badge tone={STATE[r.state].tone}>{STATE[r.state].label}</Badge>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      {running && (r.state === "EXPECTED" || r.state === "ABSENT") && (
                        <Btn
                          variant="primary"
                          aria-label={`Boarded: ${r.name}`}
                          onClick={() => mark(r.studentId, "BOARD")}
                        >
                          Boarded
                        </Btn>
                      )}
                      {running && r.state === "BOARDED" && (
                        <Btn
                          variant="success"
                          aria-label={`Got off: ${r.name}`}
                          onClick={() => mark(r.studentId, "ALIGHT")}
                        >
                          Got off
                        </Btn>
                      )}
                      {running && r.state === "EXPECTED" && (
                        <Btn
                          aria-label={`Not travelling: ${r.name}`}
                          onClick={() => mark(r.studentId, "ABSENT")}
                        >
                          Not travelling
                        </Btn>
                      )}
                      {running && r.state !== "EXPECTED" && (
                        <Btn
                          variant="ghost"
                          aria-label={`Undo: ${r.name}`}
                          onClick={() => mark(r.studentId, "UNDO")}
                        >
                          <Undo2 className="size-4" aria-hidden /> Undo
                        </Btn>
                      )}
                      {r.guardianPhone && (
                        <a
                          href={`tel:${r.guardianPhone.replace(/\s/g, "")}`}
                          aria-label={`Call ${r.guardian} about ${r.name}`}
                          className="text-primary inline-flex h-10 items-center gap-1 text-sm font-semibold"
                        >
                          <Phone className="size-4" aria-hidden /> {r.guardian}
                        </a>
                      )}
                    </div>
                  </Card>
                </li>
              ))}
          </ul>
        </section>
      ))}

      {running && (
        <>
          <Card className="space-y-3">
            <h2 className="font-semibold">A child who is not on the list</h2>
            <Field label="Name or admission number (3 letters or more)">
              <input
                className={inputCls}
                value={q}
                onChange={async (e) => {
                  const value = e.target.value;
                  setQ(value);
                  if (value.trim().length < 3) return setFound([]);
                  const r = await run("search", () =>
                    sb<typeof found>(
                      `my-trips/${trip.id}/search?q=${encodeURIComponent(value.trim())}`,
                    ),
                  );
                  setFound(r ?? []);
                }}
              />
            </Field>
            <ul className="space-y-1">
              {found.map((p) => (
                <li
                  key={p.id}
                  className="flex flex-wrap items-center justify-between gap-2 text-sm"
                >
                  <span>
                    {p.name} · {p.classLabel}
                  </span>
                  <Btn
                    size="sm"
                    aria-label={`Board ${p.name}, not on the list`}
                    onClick={async () => {
                      const t = await run(
                        "add",
                        () => sb<Trip>(`my-trips/${trip.id}/riders`, { body: { studentId: p.id } }),
                        "Added and marked on board",
                      );
                      if (t) {
                        setTrip(t);
                        setFound([]);
                        setQ("");
                      }
                    }}
                  >
                    Board
                  </Btn>
                </li>
              ))}
            </ul>
          </Card>
          <Card className="flex flex-wrap items-end gap-2">
            <Field label="Running late by (minutes)">
              <input
                className={inputCls}
                type="number"
                min={5}
                max={240}
                value={minutes}
                onChange={(e) => setMinutes(e.target.value)}
              />
            </Field>
            <Btn
              busy={busy === "delay"}
              onClick={async () => {
                const t = await run(
                  "delay",
                  () =>
                    sb<Trip>(`my-trips/${trip.id}/delay`, {
                      body: { minutes: Number(minutes) },
                    }),
                  "Delay reported",
                );
                if (t) setTrip(t);
              }}
            >
              Report delay
            </Btn>
          </Card>
          <Card className="space-y-3">
            <h2 className="font-semibold">Finish the trip</h2>
            <label className="flex items-start gap-3 text-sm">
              <input
                type="checkbox"
                className="mt-0.5 size-5"
                checked={empty}
                onChange={(e) => setEmpty(e.target.checked)}
              />
              I have walked through the whole vehicle and no child is left inside.
            </label>
            <div className="flex flex-wrap gap-2">
              <Btn
                variant="primary"
                busy={busy === "end"}
                disabled={!empty || waiting.length > 0}
                onClick={async () => {
                  const t = await run(
                    "end",
                    () => sb<Trip>(`my-trips/${trip.id}/end`, { body: { checkedEmpty: empty } }),
                    "Trip finished",
                  );
                  if (t) setTrip(t);
                }}
              >
                Finish trip
              </Btn>
              {trip.riders.every((r) => r.state === "EXPECTED" && !r.extra) &&
                waiting.length === 0 && (
                  <Btn
                    variant="ghost"
                    onClick={async () => {
                      const ok = await run(
                        "cancel",
                        async () => {
                          await sb(`my-trips/${trip.id}`, { method: "DELETE" });
                          return true;
                        },
                        "Trip removed",
                      );
                      if (ok) onBack();
                    }}
                  >
                    Started by mistake
                  </Btn>
                )}
            </div>
          </Card>
        </>
      )}
    </div>
  );
}
