"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { dayText, options, RecordForm, rupees } from "@/components/forms";
import { sb } from "@/lib/studio";
import { allergenName, MEAL, type Home, type Item } from "./types";

export function MenuSetup({ home, onChange }: { home: Home; onChange: (h: Home) => void }) {
  const [editing, setEditing] = useState<Item | "new" | null>(null);
  const [day, setDay] = useState(home.day);
  const [meal, setMeal] = useState("LUNCH");
  const saved =
    home.menu.find((m) => m.day === day && m.meal === meal)?.items.map((i) => i.id) ?? [];
  const [picked, setPicked] = useState<{ key: string; ids: string[] } | null>(null);
  const key = `${day}${meal}`;
  const chosen = picked?.key === key ? picked.ids : saved;
  const { busy, run } = useAction();
  const send = async (path: string, method: string, body: unknown) => {
    const r = await run(path, () => sb<Home>(path, { method, body }), "Saved");
    if (r) onChange(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="font-semibold">Set a menu</h2>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Date">
            <input
              className={inputCls}
              type="date"
              min={home.day}
              value={day}
              onChange={(e) => setDay(e.target.value)}
            />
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
        </div>
        {home.items
          .filter((i) => i.active)
          .map((i) => (
            <label key={i.id} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                className="size-5"
                checked={chosen.includes(i.id)}
                onChange={(e) =>
                  setPicked({
                    key,
                    ids: e.target.checked ? [...chosen, i.id] : chosen.filter((x) => x !== i.id),
                  })
                }
              />
              {i.name}
            </label>
          ))}
        <Btn
          variant="primary"
          busy={busy === "meals/menu"}
          onClick={() => void send("meals/menu", "PUT", { day, meal, itemIds: chosen })}
        >
          Save menu
        </Btn>
      </Card>
      <section aria-labelledby="week" className="space-y-2">
        <h2 id="week" className="text-lg font-semibold">
          Coming week
        </h2>
        {home.menu.map((m) => (
          <Card key={m.day + m.meal} className="p-3 text-sm">
            <span className="font-medium">
              {dayText(m.day)} · {MEAL[m.meal]}:
            </span>{" "}
            {m.items.map((i) => i.name).join(", ")}
          </Card>
        ))}
      </section>
      <section aria-labelledby="dish" className="space-y-2">
        <h2 id="dish" className="text-lg font-semibold">
          Dishes
        </h2>
        {editing ? (
          <RecordForm
            key={editing === "new" ? "new" : editing.id}
            submit="Save dish"
            initial={
              editing === "new"
                ? { vegetarian: true, active: true }
                : {
                    ...editing,
                    ...Object.fromEntries(editing.allergens.map((a) => [a, true])),
                  }
            }
            fields={[
              { name: "name", label: "Name", required: true, maxLength: 80 },
              { name: "pricePaise", label: "Price (₹)", type: "money", required: true },
              { name: "vegetarian", label: "Vegetarian", type: "checkbox" },
              ...home.allergens.map((a) => ({
                name: a,
                label: `Contains ${allergenName(a).toLowerCase()}`,
                type: "checkbox" as const,
              })),
              { name: "active", label: "On sale", type: "checkbox" },
            ]}
            onSubmit={async (v) => {
              const ok = await send(
                editing === "new" ? "meals/items" : `meals/items/${editing.id}`,
                editing === "new" ? "POST" : "PUT",
                {
                  name: v.name,
                  pricePaise: v.pricePaise,
                  vegetarian: v.vegetarian,
                  active: v.active,
                  allergens: home.allergens.filter((a) => v[a] === true),
                },
              );
              if (ok) setEditing(null);
            }}
            onCancel={() => setEditing(null)}
          />
        ) : (
          <Btn size="sm" onClick={() => setEditing("new")}>
            Add a dish
          </Btn>
        )}
        {home.items.map((i) => (
          <Card key={i.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{i.name}</span> · {rupees(i.pricePaise)}
              <span className="text-ink-muted block text-xs">
                {i.vegetarian ? "Vegetarian" : "Not vegetarian"}
                {i.allergens.length ? ` · ${i.allergens.map(allergenName).join(", ")}` : ""}
                {i.active ? "" : " · not on sale"}
              </span>
            </span>
            <Btn size="sm" aria-label={`Change ${i.name}`} onClick={() => setEditing(i)}>
              Change
            </Btn>
          </Card>
        ))}
      </section>
    </div>
  );
}
