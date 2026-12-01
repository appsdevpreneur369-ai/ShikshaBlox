"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import {
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
  type Option,
  type Pupil,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import type { House, Overview } from "./types";

export function Houses({ o, onChange }: { o: Overview; onChange: (o: Overview) => void }) {
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const [editing, setEditing] = useState<House | "new" | null>(null);
  const [section, setSection] = useState("");
  const [shared, setShared] = useState("");
  const { data: sections } = useLoad<Option[]>(o.manager ? "lookup/sections" : null);
  const { busy, run } = useAction();
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Overview>(path, { method, body }), ok);
    if (r?.houses) onChange(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-5">
      {o.houses.length === 0 ? (
        <Empty>No houses yet.</Empty>
      ) : (
        <ol className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
          {o.houses.map((h, i) => (
            <li key={h.id}>
              <Card className="p-4">
                <div className="mb-2 h-1.5 rounded-full" style={{ background: h.colour }} />
                <p className="font-semibold">
                  {i + 1}. {h.name}
                </p>
                <p className="text-2xl font-bold">{h.points}</p>
                <p className="text-ink-muted text-xs">
                  {h.members} students{h.motto ? ` · ${h.motto}` : ""}
                </p>
                {o.manager && (
                  <button
                    type="button"
                    className="text-primary mt-1 text-xs font-semibold underline"
                    onClick={() => setEditing(h)}
                  >
                    Change
                  </button>
                )}
              </Card>
            </li>
          ))}
        </ol>
      )}

      {o.houses.length > 0 && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Award house points</h2>
          <PupilPicker onPick={setPupil} />
          {pupil && (
            <>
              <p className="text-sm">
                <span className="font-medium">{pupil.name}</span>
                {pupil.house ? ` · ${pupil.house} house` : " · not in a house yet"}
              </p>
              {o.manager && (
                <Field label="House">
                  <select
                    className={inputCls}
                    value={o.houses.find((h) => h.name === pupil.house)?.id ?? ""}
                    onChange={async (e) => {
                      const house = o.houses.find((h) => h.id === e.target.value);
                      const ok = await send(
                        "activities/houses/members",
                        "POST",
                        { studentId: pupil.id, houseId: house?.id ?? null },
                        "House saved",
                      );
                      if (ok) setPupil({ ...pupil, house: house?.name });
                    }}
                  >
                    <option value="">No house</option>
                    {o.houses.map((h) => (
                      <option key={h.id} value={h.id}>
                        {h.name}
                      </option>
                    ))}
                  </select>
                </Field>
              )}
              {pupil.house && (
                <RecordForm
                  key={pupil.id}
                  submit="Award points"
                  fields={[
                    {
                      name: "points",
                      label: "Points",
                      type: "number",
                      required: true,
                      hint: o.manager ? "-50 to 100" : "1 to 10",
                    },
                    { name: "reason", label: "What was it for?", required: true, maxLength: 200 },
                  ]}
                  onSubmit={(v) =>
                    send(
                      "activities/points",
                      "POST",
                      { ...v, studentId: pupil.id },
                      "Points awarded",
                    )
                  }
                />
              )}
            </>
          )}
        </Card>
      )}

      {o.manager && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Set up houses</h2>
          {editing ? (
            <>
              <RecordForm
                key={editing === "new" ? "new" : editing.id}
                submit="Save house"
                initial={editing === "new" ? { colour: "#4f46e5" } : editing}
                fields={[
                  { name: "name", label: "House name", required: true, maxLength: 40 },
                  {
                    name: "colour",
                    label: "Colour (such as #15803d)",
                    required: true,
                    maxLength: 7,
                  },
                  { name: "motto", label: "Motto", maxLength: 120, wide: true },
                ]}
                onSubmit={async (v) => {
                  const ok = await send(
                    editing === "new" ? "activities/houses" : `activities/houses/${editing.id}`,
                    editing === "new" ? "POST" : "PUT",
                    v,
                    "House saved",
                  );
                  if (ok) setEditing(null);
                }}
                onCancel={() => setEditing(null)}
              />
              {editing !== "new" && (
                <Btn
                  variant="danger"
                  size="sm"
                  onClick={async () => {
                    if (
                      await send(
                        `activities/houses/${editing.id}`,
                        "DELETE",
                        undefined,
                        "House removed",
                      )
                    )
                      setEditing(null);
                  }}
                >
                  Remove this house
                </Btn>
              )}
            </>
          ) : (
            <Btn onClick={() => setEditing("new")}>Add a house</Btn>
          )}
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Share a class out between the houses">
              <select
                className={inputCls}
                value={section}
                onChange={(e) => setSection(e.target.value)}
              >
                <option value="">Choose a class…</option>
                {(sections ?? []).map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.label}
                  </option>
                ))}
              </select>
            </Field>
            <Btn
              disabled={!section}
              busy={busy === "share"}
              onClick={async () => {
                const r = await run("share", () =>
                  sb<{ assigned: number }>("activities/houses/share", {
                    body: { sectionId: section },
                  }),
                );
                if (r) {
                  const fresh = await run("overview", () => sb<Overview>("activities/overview"));
                  if (fresh) onChange(fresh);
                  setShared(
                    r.assigned
                      ? `${r.assigned} students placed in houses.`
                      : "Everyone already has a house.",
                  );
                }
              }}
            >
              Share out
            </Btn>
          </div>
          <p role="status" className="text-sm font-medium">
            {shared}
          </p>
        </Card>
      )}

      {o.recent.length > 0 && (
        <section aria-labelledby="recent" className="space-y-2">
          <h2 id="recent" className="text-lg font-semibold">
            Recent points
          </h2>
          <ul className="space-y-2">
            {o.recent.map((p) => (
              <li key={p.id}>
                <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
                  <span className="size-3 rounded-full" style={{ background: p.colour }} />
                  <span className={`min-w-40 flex-1 ${p.cancelled ? "line-through" : ""}`}>
                    <span className="font-medium">
                      {p.points > 0 ? "+" : ""}
                      {p.points} {p.studentName ?? p.house}
                    </span>
                    <span className="text-ink-muted block text-xs">
                      {p.reason} · {p.house} · {p.awardedBy ?? "School"} · {timeText(p.awardedAt)}
                    </span>
                  </span>
                  {p.cancelled && <Badge>Cancelled</Badge>}
                  {p.canCancel && (
                    <Btn
                      size="sm"
                      aria-label={`Cancel points for ${p.studentName ?? p.house}`}
                      onClick={() =>
                        void send(`activities/points/${p.id}/cancel`, "POST", {}, "Entry cancelled")
                      }
                    >
                      Cancel
                    </Btn>
                  )}
                </Card>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
