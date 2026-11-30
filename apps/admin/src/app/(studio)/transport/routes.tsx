"use client";

import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { money, type Overview, type Route, type Stop } from "./types";

export function Routes({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const [editing, setEditing] = useState<string | null>(null);
  const [alerts, setAlerts] = useState(ov.settings.boardingAlerts);
  const [oneWay, setOneWay] = useState(String(ov.settings.oneWayPercent));
  const { busy, run } = useAction();
  return (
    <div className="space-y-4">
      <Btn variant="primary" onClick={() => setEditing(editing === "new" ? null : "new")}>
        New route
      </Btn>
      {editing === "new" && (
        <RouteForm
          ov={ov}
          onDone={(o) => {
            if (o) onChange(o);
            setEditing(null);
          }}
        />
      )}
      <ul className="space-y-3">
        {ov.routes.map((r) => (
          <li key={r.id}>
            <Card className="space-y-3">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <h2 className="font-semibold">
                    {r.code} · {r.name}
                  </h2>
                  <p className="text-ink-muted text-xs">
                    {[
                      r.vehicle ? `${r.vehicle} (${r.capacity} seats)` : "No vehicle",
                      r.driver ? `Driver ${r.driver}` : "No driver",
                      r.attendant ? `Attendant ${r.attendant}` : "No attendant",
                    ].join(" · ")}
                  </p>
                  <p className="text-sm">
                    {r.pickupRiders} to school, {r.dropRiders} home
                  </p>
                </div>
                {!r.active && <Badge>Switched off</Badge>}
              </div>
              {editing === r.id ? (
                <RouteForm
                  ov={ov}
                  route={r}
                  onDone={(o) => {
                    if (o) onChange(o);
                    setEditing(null);
                  }}
                />
              ) : (
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Edit route ${r.code}`}
                  onClick={() => setEditing(r.id)}
                >
                  Edit route
                </Btn>
              )}
              <Stops route={r} onChange={onChange} />
            </Card>
          </li>
        ))}
      </ul>
      <Card className="space-y-3">
        <h2 className="font-semibold">Alerts and fees</h2>
        {ov.features.includes("boarding_alerts") && (
          <label className="flex items-start gap-2 text-sm">
            <input
              type="checkbox"
              className="mt-0.5"
              checked={alerts}
              onChange={(e) => setAlerts(e.target.checked)}
            />
            Message parents when a child boards, does not board, gets off on the way home, or the
            bus is late (uses your message settings and credits)
          </label>
        )}
        <div className="flex flex-wrap items-end gap-2">
          <Field label="One-way fee, % of the stop fee">
            <input
              className={inputCls}
              type="number"
              min={0}
              max={100}
              value={oneWay}
              onChange={(e) => setOneWay(e.target.value)}
            />
          </Field>
          <Btn
            busy={busy === "settings"}
            onClick={async () => {
              const o = await run(
                "settings",
                () =>
                  sb<Overview>("transport/settings", {
                    method: "PUT",
                    body: { boardingAlerts: alerts, oneWayPercent: Number(oneWay || 0) },
                  }),
                "Saved",
              );
              if (o) onChange(o);
            }}
          >
            Save settings
          </Btn>
        </div>
      </Card>
    </div>
  );
}

function RouteForm({
  ov,
  route,
  onDone,
}: {
  ov: Overview;
  route?: Route;
  onDone: (o?: Overview) => void;
}) {
  const [f, setF] = useState({
    code: route?.code ?? "",
    name: route?.name ?? "",
    vehicleId: route?.vehicleId ?? "",
    driverId: route?.driverId ?? "",
    attendantId: route?.attendantId ?? "",
    active: route?.active ?? true,
  });
  const { busy, run } = useAction();
  const pick = (
    k: "vehicleId" | "driverId" | "attendantId",
    label: string,
    options: [string, string][],
  ) => (
    <Field label={label}>
      <select
        className={inputCls}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      >
        <option value="">Not assigned</option>
        {options.map(([id, text]) => (
          <option key={id} value={id}>
            {text}
          </option>
        ))}
      </select>
    </Field>
  );
  return (
    <div className="space-y-3 rounded-xl bg-black/[0.02] p-3">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Route number">
          <input
            className={inputCls}
            maxLength={12}
            value={f.code}
            onChange={(e) => setF({ ...f, code: e.target.value })}
          />
        </Field>
        <Field label="Route name">
          <input
            className={inputCls}
            maxLength={80}
            value={f.name}
            onChange={(e) => setF({ ...f, name: e.target.value })}
          />
        </Field>
        {pick(
          "vehicleId",
          "Vehicle",
          ov.vehicles
            .filter((v) => v.active)
            .map((v) => [v.id, `${v.registration} (${v.capacity})`]),
        )}
        {pick(
          "driverId",
          "Driver",
          ov.crew.filter((c) => c.active && c.kind === "DRIVER").map((c) => [c.id, c.name]),
        )}
        {pick(
          "attendantId",
          "Attendant",
          ov.crew.filter((c) => c.active && c.kind === "ATTENDANT").map((c) => [c.id, c.name]),
        )}
      </div>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={f.active}
          onChange={(e) => setF({ ...f, active: e.target.checked })}
        />
        Route is running
      </label>
      <div className="flex flex-wrap gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy === "save"}
          disabled={!f.code.trim() || !f.name.trim()}
          onClick={async () => {
            const o = await run(
              "save",
              () =>
                sb<Overview>(route ? `transport/routes/${route.id}` : "transport/routes", {
                  method: route ? "PUT" : "POST",
                  body: {
                    ...f,
                    vehicleId: f.vehicleId || null,
                    driverId: f.driverId || null,
                    attendantId: f.attendantId || null,
                  },
                }),
              "Route saved",
            );
            if (o) onDone(o);
          }}
        >
          Save route
        </Btn>
        <Btn size="sm" variant="ghost" onClick={() => onDone()}>
          Cancel
        </Btn>
        {route && route.stops.length === 0 && (
          <Btn
            size="sm"
            variant="danger"
            onClick={async () => {
              const o = await run(
                "delete",
                () => sb<Overview>(`transport/routes/${route.id}`, { method: "DELETE" }),
                "Route deleted",
              );
              if (o) onDone(o);
            }}
          >
            Delete route
          </Btn>
        )}
      </div>
    </div>
  );
}

function Stops({ route, onChange }: { route: Route; onChange: (o: Overview) => void }) {
  const [open, setOpen] = useState<Stop | "new" | null>(null);
  const { run } = useAction();
  return (
    <div className="space-y-2">
      <ol className="divide-y divide-black/5 text-sm">
        {route.stops.map((s) => (
          <li key={s.id} className="flex flex-wrap items-center gap-2 py-2">
            <span className="min-w-40 flex-1">
              {s.position}. {s.name}
              <span className="text-ink-muted block text-xs">
                {[
                  s.pickupTime ? `up ${s.pickupTime.slice(0, 5)}` : null,
                  s.dropTime ? `down ${s.dropTime.slice(0, 5)}` : null,
                  s.feePaise ? money(s.feePaise) : "no fee",
                  `${s.riders} ${s.riders === 1 ? "child" : "children"}`,
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </span>
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Edit stop ${s.name}`}
              onClick={() => setOpen(s)}
            >
              Edit
            </Btn>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Delete stop ${s.name}`}
              onClick={async () => {
                const o = await run(
                  "delete",
                  () => sb<Overview>(`transport/stops/${s.id}`, { method: "DELETE" }),
                  "Stop deleted",
                );
                if (o) onChange(o);
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </Btn>
          </li>
        ))}
      </ol>
      {open ? (
        <StopForm
          key={open === "new" ? "new" : open.id}
          route={route}
          stop={open === "new" ? undefined : open}
          onDone={(o) => {
            if (o) onChange(o);
            setOpen(null);
          }}
        />
      ) : (
        <Btn
          size="sm"
          aria-label={`Add a stop to route ${route.code}`}
          onClick={() => setOpen("new")}
        >
          Add stop
        </Btn>
      )}
    </div>
  );
}

function StopForm({
  route,
  stop,
  onDone,
}: {
  route: Route;
  stop?: Stop;
  onDone: (o?: Overview) => void;
}) {
  const [f, setF] = useState({
    position: String(stop?.position ?? route.stops.length + 1),
    name: stop?.name ?? "",
    pickupTime: stop?.pickupTime?.slice(0, 5) ?? "",
    dropTime: stop?.dropTime?.slice(0, 5) ?? "",
    fee: stop ? String(stop.feePaise / 100) : "",
  });
  const { busy, run } = useAction();
  const input = (k: keyof typeof f, label: string, type = "text") => (
    <Field label={label}>
      <input
        className={inputCls}
        type={type}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <div className="space-y-3 rounded-xl bg-black/[0.02] p-3">
      <div className="grid gap-3 sm:grid-cols-3">
        {input("name", "Stop name")}
        {input("position", "Order on the route", "number")}
        {input("pickupTime", "Morning time", "time")}
        {input("dropTime", "Afternoon time", "time")}
        {input("fee", "Fee for a period (rupees)", "number")}
      </div>
      <div className="flex gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy === "stop"}
          disabled={!f.name.trim()}
          onClick={async () => {
            const o = await run(
              "stop",
              () =>
                sb<Overview>(
                  stop
                    ? `transport/routes/${route.id}/stops/${stop.id}`
                    : `transport/routes/${route.id}/stops`,
                  {
                    method: stop ? "PUT" : "POST",
                    body: {
                      name: f.name,
                      position: Number(f.position || 1),
                      pickupTime: f.pickupTime || null,
                      dropTime: f.dropTime || null,
                      feePaise: Math.round(Number(f.fee || 0) * 100),
                    },
                  },
                ),
              "Stop saved",
            );
            if (o) onDone(o);
          }}
        >
          Save stop
        </Btn>
        <Btn size="sm" variant="ghost" onClick={() => onDone()}>
          Cancel
        </Btn>
      </div>
    </div>
  );
}
