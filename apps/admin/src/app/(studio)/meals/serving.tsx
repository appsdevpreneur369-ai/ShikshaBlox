"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, useAction } from "@/components/kit";
import { options, useLoad, type Option } from "@/components/forms";
import { sb } from "@/lib/studio";
import { MEAL, type Diner } from "./types";

export function Serving() {
  const { data: sections } = useLoad<Option[]>("lookup/sections");
  const [section, setSection] = useState("");
  const [meal, setMeal] = useState("LUNCH");
  const path = section ? `meals/serving?sectionId=${section}&meal=${meal}` : null;
  const { data, setData } = useLoad<Diner[]>(path);
  const [ticked, setTicked] = useState<{ path: string; ids: string[] } | null>(null);
  const { busy, run } = useAction();
  const here =
    ticked && ticked.path === path
      ? ticked.ids
      : (data ?? []).filter((d) => d.served).map((d) => d.studentId);
  const set = (ids: string[]) => setTicked({ path: path!, ids });
  return (
    <div className="space-y-3">
      <Card className="grid gap-3 sm:grid-cols-2">
        <Field label="Class">
          <select className={inputCls} value={section} onChange={(e) => setSection(e.target.value)}>
            <option value="">Choose a class…</option>
            {(sections ?? []).map((s) => (
              <option key={s.id} value={s.id}>
                {s.label}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Meal">
          <select className={inputCls} value={meal} onChange={(e) => setMeal(e.target.value)}>
            {options(MEAL).map(([v, label]) => (
              <option key={v} value={v}>
                {label}
              </option>
            ))}
          </select>
        </Field>
      </Card>
      {data && data.length === 0 && <Empty>Nobody is in this class.</Empty>}
      {data && data.length > 0 && (
        <Card className="space-y-3">
          <p className="text-lg font-bold">
            {here.length} of {data.length}
          </p>
          <ul className="divide-y divide-black/5">
            {data.map((d) => (
              <li key={d.studentId}>
                <label className="flex items-start gap-3 py-3 text-sm">
                  <input
                    type="checkbox"
                    className="size-6"
                    checked={here.includes(d.studentId)}
                    onChange={(e) =>
                      set(
                        e.target.checked
                          ? [...here, d.studentId]
                          : here.filter((x) => x !== d.studentId),
                      )
                    }
                  />
                  <span>
                    <span className="font-medium">{d.name}</span>
                    {d.warnings.map((w) => (
                      <span key={w} className="block font-semibold text-red-700">
                        {w}
                      </span>
                    ))}
                  </span>
                </label>
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap gap-2">
            <Btn onClick={() => set(data.map((d) => d.studentId))}>Everyone</Btn>
            <Btn
              variant="primary"
              busy={busy === "serve"}
              onClick={async () => {
                const r = await run(
                  "serve",
                  () =>
                    sb<Diner[]>("meals/serving", {
                      body: { sectionId: section, meal, served: here },
                    }),
                  "Saved",
                );
                if (r) {
                  setData(r);
                  setTicked(null);
                }
              }}
            >
              Save served meals
            </Btn>
          </div>
        </Card>
      )}
    </div>
  );
}
