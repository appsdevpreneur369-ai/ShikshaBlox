"use client";

import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { DAY_LABEL, day, todayIst, type Overview } from "./types";

export function Setup({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const s = ov.settings;
  const [f, setF] = useState({
    employeePrefix: s.employeePrefix,
    weeklyOffs: s.weeklyOffs,
    leaveYearStart: String(s.leaveYearStart),
    selfCheckin: s.selfCheckin,
    latitude: s.latitude != null ? String(s.latitude) : "",
    longitude: s.longitude != null ? String(s.longitude) : "",
    radiusM: String(s.radiusM),
    dayStarts: s.dayStarts.slice(0, 5),
    lateAfterMinutes: String(s.lateAfterMinutes),
  });
  const [holiday, setHoliday] = useState({ date: todayIst(), name: "" });
  const [type, setType] = useState({ code: "", name: "", annualDays: "", paid: true });
  const { busy, run } = useAction();
  const save = async (key: string, fn: () => Promise<Overview>, ok: string) => {
    const r = await run(key, fn, ok);
    if (r) onChange(r);
    return !!r;
  };
  const self = ov.features.includes("self_checkin");

  return (
    <div className="space-y-6">
      <section aria-labelledby="work" className="space-y-3">
        <h2 id="work" className="text-lg font-semibold">
          Working week and check-in
        </h2>
        <Card className="space-y-3">
          <fieldset className="flex flex-wrap gap-3">
            <legend className="mb-1.5 text-sm font-medium">Weekly off</legend>
            {DAY_LABEL.slice(1).map((label, i) => (
              <label key={label} className="flex items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={f.weeklyOffs.includes(i + 1)}
                  onChange={(e) =>
                    setF({
                      ...f,
                      weeklyOffs: e.target.checked
                        ? [...f.weeklyOffs, i + 1]
                        : f.weeklyOffs.filter((x) => x !== i + 1),
                    })
                  }
                />
                {label}
              </label>
            ))}
          </fieldset>
          <div className="grid gap-3 sm:grid-cols-4">
            <Field label="Employee code prefix">
              <input
                className={inputCls}
                maxLength={10}
                value={f.employeePrefix}
                onChange={(e) => setF({ ...f, employeePrefix: e.target.value })}
              />
            </Field>
            <Field label="Leave year starts">
              <select
                className={inputCls}
                value={f.leaveYearStart}
                onChange={(e) => setF({ ...f, leaveYearStart: e.target.value })}
              >
                <option value="1">January</option>
                <option value="4">April</option>
                <option value="6">June</option>
              </select>
            </Field>
            <Field label="Day starts">
              <input
                className={inputCls}
                type="time"
                value={f.dayStarts}
                onChange={(e) => setF({ ...f, dayStarts: e.target.value })}
              />
            </Field>
            <Field label="Late after (minutes)">
              <input
                className={inputCls}
                type="number"
                min={0}
                max={240}
                value={f.lateAfterMinutes}
                onChange={(e) => setF({ ...f, lateAfterMinutes: e.target.value })}
              />
            </Field>
          </div>
          {self && (
            <>
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={f.selfCheckin}
                  onChange={(e) => setF({ ...f, selfCheckin: e.target.checked })}
                />
                Staff may check in from their phone when near the school
              </label>
              <div className="grid gap-3 sm:grid-cols-3">
                <Field label="School latitude">
                  <input
                    className={inputCls}
                    inputMode="decimal"
                    value={f.latitude}
                    onChange={(e) => setF({ ...f, latitude: e.target.value })}
                  />
                </Field>
                <Field label="School longitude">
                  <input
                    className={inputCls}
                    inputMode="decimal"
                    value={f.longitude}
                    onChange={(e) => setF({ ...f, longitude: e.target.value })}
                  />
                </Field>
                <Field label="Allowed distance (m)">
                  <input
                    className={inputCls}
                    type="number"
                    min={50}
                    max={5000}
                    value={f.radiusM}
                    onChange={(e) => setF({ ...f, radiusM: e.target.value })}
                  />
                </Field>
              </div>
              <p className="text-ink-muted text-xs">
                A phone&apos;s location can be faked, so treat self check-in as a convenience, not
                proof. Biometric devices are not connected yet.
              </p>
              <Btn
                size="sm"
                onClick={() =>
                  navigator.geolocation?.getCurrentPosition((p) =>
                    setF((x) => ({
                      ...x,
                      latitude: p.coords.latitude.toFixed(6),
                      longitude: p.coords.longitude.toFixed(6),
                    })),
                  )
                }
              >
                Use where I am now
              </Btn>
            </>
          )}
          <Btn
            variant="primary"
            busy={busy === "settings"}
            onClick={() =>
              void save(
                "settings",
                () =>
                  sb<Overview>("hr/settings", {
                    method: "PUT",
                    body: {
                      employeePrefix: f.employeePrefix,
                      weeklyOffs: f.weeklyOffs,
                      leaveYearStart: Number(f.leaveYearStart),
                      selfCheckin: self && f.selfCheckin,
                      latitude: f.latitude ? Number(f.latitude) : null,
                      longitude: f.longitude ? Number(f.longitude) : null,
                      radiusM: Number(f.radiusM || 200),
                      dayStarts: f.dayStarts,
                      lateAfterMinutes: Number(f.lateAfterMinutes || 0),
                    },
                  }),
                "Saved",
              )
            }
          >
            Save settings
          </Btn>
        </Card>
      </section>

      <section aria-labelledby="hol" className="space-y-3">
        <h2 id="hol" className="text-lg font-semibold">
          Staff holidays
        </h2>
        <Card className="space-y-3">
          <ul className="space-y-1 text-sm">
            {ov.holidays.map((h) => (
              <li key={h.date} className="flex items-center gap-2">
                <span className="flex-1">
                  {day(h.date)} · {h.name}
                </span>
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Remove ${h.name}`}
                  onClick={() =>
                    void save(
                      "holiday",
                      () => sb<Overview>(`hr/holidays/${h.date}`, { method: "DELETE" }),
                      "Removed",
                    )
                  }
                >
                  <Trash2 className="size-4" aria-hidden />
                </Btn>
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Date">
              <input
                className={inputCls}
                type="date"
                value={holiday.date}
                onChange={(e) => setHoliday({ ...holiday, date: e.target.value })}
              />
            </Field>
            <Field label="Holiday">
              <input
                className={inputCls}
                maxLength={80}
                value={holiday.name}
                onChange={(e) => setHoliday({ ...holiday, name: e.target.value })}
              />
            </Field>
            <Btn
              size="sm"
              disabled={!holiday.date || !holiday.name.trim()}
              onClick={async () => {
                if (
                  await save(
                    "holiday",
                    () => sb<Overview>("hr/holidays", { body: holiday }),
                    "Holiday saved",
                  )
                )
                  setHoliday({ ...holiday, name: "" });
              }}
            >
              Add holiday
            </Btn>
          </div>
        </Card>
      </section>

      {ov.features.includes("staff_leave") && (
        <section aria-labelledby="types" className="space-y-3">
          <h2 id="types" className="text-lg font-semibold">
            Types of leave
          </h2>
          <Card className="space-y-3">
            <ul className="space-y-1 text-sm">
              {ov.leaveTypes.map((t) => (
                <li key={t.id} className="flex flex-wrap items-center gap-2">
                  <span className="flex-1">
                    {t.code} · {t.name} · {t.paid ? `${t.annualDays} days a year` : "unpaid"}
                  </span>
                  {!t.active && <Badge>Not offered</Badge>}
                  <Btn
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      void save(
                        "type",
                        () =>
                          sb<Overview>(`hr/leave-types/${t.id}`, {
                            method: "PUT",
                            body: { ...t, active: !t.active },
                          }),
                        "Saved",
                      )
                    }
                  >
                    {t.active ? `Stop offering ${t.code}` : `Offer ${t.code} again`}
                  </Btn>
                </li>
              ))}
            </ul>
            <div className="flex flex-wrap items-end gap-2">
              <Field label="Code">
                <input
                  className={inputCls}
                  maxLength={10}
                  value={type.code}
                  onChange={(e) => setType({ ...type, code: e.target.value })}
                />
              </Field>
              <Field label="Name">
                <input
                  className={inputCls}
                  maxLength={60}
                  value={type.name}
                  onChange={(e) => setType({ ...type, name: e.target.value })}
                />
              </Field>
              <Field label="Days a year">
                <input
                  className={inputCls}
                  type="number"
                  step="0.5"
                  min={0}
                  max={365}
                  value={type.annualDays}
                  onChange={(e) => setType({ ...type, annualDays: e.target.value })}
                />
              </Field>
              <label className="flex h-10 items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={type.paid}
                  onChange={(e) => setType({ ...type, paid: e.target.checked })}
                />
                Paid
              </label>
              <Btn
                size="sm"
                disabled={!type.code.trim() || !type.name.trim()}
                onClick={async () => {
                  if (
                    await save(
                      "type",
                      () =>
                        sb<Overview>("hr/leave-types", {
                          body: { ...type, annualDays: Number(type.annualDays || 0) },
                        }),
                      "Added",
                    )
                  )
                    setType({ code: "", name: "", annualDays: "", paid: true });
                }}
              >
                Add leave type
              </Btn>
            </div>
          </Card>
        </section>
      )}
    </div>
  );
}
