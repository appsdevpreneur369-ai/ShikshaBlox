"use client";

import { useCallback, useEffect, useState } from "react";
import { Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { DIRECTION_LABEL, day, todayIst, type Overview, type Seat } from "./types";

type Pupil = {
  id: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  route?: string | null;
};

export function Seats({ ov, onChanged }: { ov: Overview; onChanged: () => Promise<void> }) {
  const [routeId, setRouteId] = useState("");
  const [seats, setSeats] = useState<Seat[] | null>(null);
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Pupil[]>([]);
  const [chosen, setChosen] = useState<Pupil | null>(null);
  const [f, setF] = useState({ routeId: "", stopId: "", direction: "BOTH", startsOn: todayIst() });
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setSeats(
      (await run("seats", () =>
        sb<Seat[]>(`transport/seats${routeId ? `?routeId=${routeId}` : ""}`),
      )) ?? [],
    );
  }, [routeId, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("search", () =>
          sb<Pupil[]>(`transport/students?q=${encodeURIComponent(q.trim())}`),
        ).then((r) => setFound(r ?? [])),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  const route = ov.routes.find((r) => r.id === f.routeId);

  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="font-semibold">Give a child a seat</h2>
        {!chosen ? (
          <>
            <Field label="Find a student">
              <input
                className={inputCls}
                placeholder="Name or admission number"
                value={q}
                onChange={(e) => setQ(e.target.value)}
              />
            </Field>
            {q.trim().length >= 2 && (
              <ul className="divide-y divide-black/5 text-sm">
                {found.map((p) => (
                  <li key={p.id}>
                    <button
                      type="button"
                      className="w-full py-2 text-left hover:bg-black/[0.02]"
                      onClick={() => setChosen(p)}
                    >
                      <span className="font-medium">{p.name}</span>{" "}
                      <span className="text-ink-muted">
                        {p.classLabel} · {p.admissionNo}
                        {p.route ? ` · on route ${p.route}` : ""}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </>
        ) : (
          <>
            <p className="text-sm">
              <strong>{chosen.name}</strong> · {chosen.classLabel}
              {chosen.route ? ` · moves from route ${chosen.route}` : ""}
            </p>
            <div className="grid gap-3 sm:grid-cols-4">
              <Field label="Route">
                <select
                  className={inputCls}
                  value={f.routeId}
                  onChange={(e) => setF({ ...f, routeId: e.target.value, stopId: "" })}
                >
                  <option value="">Choose…</option>
                  {ov.routes
                    .filter((r) => r.active)
                    .map((r) => (
                      <option key={r.id} value={r.id}>
                        {r.code} · {r.name}
                      </option>
                    ))}
                </select>
              </Field>
              <Field label="Stop">
                <select
                  className={inputCls}
                  value={f.stopId}
                  onChange={(e) => setF({ ...f, stopId: e.target.value })}
                >
                  <option value="">Choose…</option>
                  {route?.stops.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="Travels">
                <select
                  className={inputCls}
                  value={f.direction}
                  onChange={(e) => setF({ ...f, direction: e.target.value })}
                >
                  {Object.entries(DIRECTION_LABEL).map(([k, v]) => (
                    <option key={k} value={k}>
                      {v}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="From">
                <input
                  className={inputCls}
                  type="date"
                  value={f.startsOn}
                  onChange={(e) => setF({ ...f, startsOn: e.target.value })}
                />
              </Field>
            </div>
            <div className="flex gap-2">
              <Btn
                variant="primary"
                busy={busy === "assign"}
                disabled={!f.routeId || !f.stopId}
                onClick={async () => {
                  const r = await run(
                    "assign",
                    () => sb<Seat[]>("transport/seats", { body: { ...f, studentId: chosen.id } }),
                    "Seat given",
                  );
                  if (r) {
                    setChosen(null);
                    setQ("");
                    await load();
                    await onChanged();
                  }
                }}
              >
                Give seat
              </Btn>
              <Btn variant="ghost" onClick={() => setChosen(null)}>
                Choose someone else
              </Btn>
            </div>
          </>
        )}
      </Card>

      <select
        aria-label="Show route"
        className={`${inputCls} w-auto! max-w-full`}
        value={routeId}
        onChange={(e) => setRouteId(e.target.value)}
      >
        <option value="">All routes</option>
        {ov.routes.map((r) => (
          <option key={r.id} value={r.id}>
            {r.code} · {r.name}
          </option>
        ))}
      </select>
      {!seats ? (
        <Loading />
      ) : seats.length === 0 ? (
        <Empty>No children have a seat here yet.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {seats.map((s) => (
            <li key={s.id} className="flex flex-wrap items-center gap-2 px-4 py-3 text-sm">
              <span className="min-w-44 flex-1">
                <span className="font-semibold">{s.studentName}</span>
                <span className="text-ink-muted block text-xs">
                  {s.classLabel} · route {s.route} · {s.stop} · {DIRECTION_LABEL[s.direction]} ·
                  from {day(s.startsOn)}
                  {s.endsOn ? ` to ${day(s.endsOn)}` : ""}
                </span>
              </span>
              {!s.endsOn && (
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`End seat of ${s.studentName}`}
                  onClick={async () => {
                    const r = await run(
                      "end",
                      () => sb<Seat[]>(`transport/seats/${s.id}/end`, { body: { on: null } }),
                      "Seat ends after today",
                    );
                    if (r) {
                      await load();
                      await onChanged();
                    }
                  }}
                >
                  End after today
                </Btn>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
