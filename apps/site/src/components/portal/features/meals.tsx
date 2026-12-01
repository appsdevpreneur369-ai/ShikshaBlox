"use client";

import { useState } from "react";
import { dayLong, money, Section, useFeature } from "./shared";

type Child = {
  studentId: string;
  name: string;
  profile: {
    diet: string;
    allergens: string[];
    note?: string | null;
    dailyLimitPaise?: number | null;
  };
  balancePaise: number;
  entries: {
    id: string;
    kind: string;
    amountPaise: number;
    detail?: string | null;
    at: string;
  }[];
};
type View = {
  allergens: string[];
  menu: { day: string; meal: string; items: { id: string; name: string }[] }[];
  children: Child[];
};

const MEAL: Record<string, string> = { BREAKFAST: "Breakfast", LUNCH: "Lunch", SNACK: "Snack" };
const ENTRY: Record<string, string> = {
  TOPUP: "Top-up",
  PURCHASE: "Bought",
  REFUND: "Paid back",
  REVERSAL: "Undone",
};
const nice = (code: string) => code.toLowerCase().replace("_", " ");

export function MealsFeature() {
  const { data, error, busy, act } = useFeature<View>("meals");
  if (!data) return null;
  return (
    <Section id="meals" title="Meals and canteen" error={error}>
      {data.menu.length > 0 && (
        <details className="sb-card p-5 text-sm">
          <summary className="cursor-pointer font-semibold">This week&apos;s menu</summary>
          {data.menu.map((m) => (
            <p key={m.day + m.meal} className="mt-2">
              <span className="font-medium">
                {dayLong(m.day)} · {MEAL[m.meal]}:
              </span>{" "}
              {m.items.map((i) => i.name).join(", ")}
            </p>
          ))}
        </details>
      )}
      {data.children.map((c) => (
        <div key={c.studentId} className="sb-card grid gap-2 p-5 text-sm">
          <p className="text-base font-bold">
            {c.name} · canteen wallet {money(c.balancePaise)}
          </p>
          {c.entries.slice(0, 5).map((e) => (
            <p key={e.id} className="sb-muted">
              {dayLong(e.at)} · {ENTRY[e.kind]} {e.detail} · {money(e.amountPaise)}
            </p>
          ))}
          <p className="sb-muted">Add money at the school canteen counter.</p>
          <Choices child={c} allergens={data.allergens} busy={busy} act={act} />
        </div>
      ))}
    </Section>
  );
}

function Choices({
  child,
  allergens,
  busy,
  act,
}: {
  child: Child;
  allergens: string[];
  busy: boolean;
  act: (action: string, body: Record<string, unknown>) => Promise<boolean>;
}) {
  const p = child.profile;
  const [diet, setDiet] = useState(p.diet);
  const [avoid, setAvoid] = useState(p.allergens);
  const [limit, setLimit] = useState(
    p.dailyLimitPaise == null ? "" : String(p.dailyLimitPaise / 100),
  );
  const [saved, setSaved] = useState(false);
  return (
    <details>
      <summary className="cursor-pointer font-semibold">Diet, allergies and daily limit</summary>
      <form
        className="mt-3 grid gap-3"
        aria-label={`Canteen choices for ${child.name}`}
        onSubmit={async (e) => {
          e.preventDefault();
          setSaved(
            await act("profile", {
              studentId: child.studentId,
              diet,
              allergens: avoid,
              note: p.note,
              dailyLimitPaise: limit === "" ? null : Math.round(Number(limit) * 100),
            }),
          );
        }}
      >
        <label className="block font-semibold">
          Diet
          <select className="sb-input mt-1" value={diet} onChange={(e) => setDiet(e.target.value)}>
            <option value="ANY">Eats everything</option>
            <option value="VEGETARIAN">Vegetarian</option>
            <option value="EGGETARIAN">Vegetarian with egg</option>
            <option value="JAIN">Jain</option>
          </select>
        </label>
        <fieldset className="grid grid-cols-2 gap-2">
          <legend className="mb-1 font-semibold">Must avoid</legend>
          {allergens.map((a) => (
            <label key={a} className="flex items-center gap-2 capitalize">
              <input
                type="checkbox"
                className="size-5"
                checked={avoid.includes(a)}
                onChange={(e) =>
                  setAvoid(e.target.checked ? [...avoid, a] : avoid.filter((x) => x !== a))
                }
              />
              {nice(a)}
            </label>
          ))}
        </fieldset>
        <label className="block font-semibold">
          Most to spend in a day (₹, empty for no limit)
          <input
            className="sb-input mt-1"
            type="number"
            min={0}
            step="1"
            value={limit}
            onChange={(e) => setLimit(e.target.value)}
          />
        </label>
        <button type="submit" disabled={busy} className="sb-btn sb-btn-primary justify-self-start">
          Save choices
        </button>
        {saved && (
          <p role="status" className="font-medium text-emerald-700">
            Saved. The canteen will see this.
          </p>
        )}
      </form>
    </details>
  );
}
