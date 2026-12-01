"use client";

import { Card, Empty, Loading, useAction } from "@/components/kit";
import { dayText, options, Problem, RecordForm, rupees, Tiles, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { MEAL, type Report } from "./types";

export function Register() {
  const { data, error, setData } = useLoad<Report>("meals/report");
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-3">
      <Tiles
        items={[
          ["Top-ups, 30 days", rupees(data.topUpsPaise)],
          ["Sales, 30 days", rupees(data.salesPaise)],
          ["Money held in wallets", rupees(data.heldPaise)],
        ]}
      />
      <RecordForm
        title="Daily meal register"
        submit="Save entry"
        initial={{ meal: "LUNCH" }}
        fields={[
          { name: "day", label: "Date (empty for today)", type: "date" },
          { name: "meal", label: "Meal", type: "select", required: true, options: options(MEAL) },
          { name: "served", label: "Meals served", type: "number", required: true },
          { name: "grainGrams", label: "Grain used (grams)", type: "number" },
          { name: "note", label: "Note", maxLength: 300, wide: true },
        ]}
        onSubmit={async (v) => {
          const r = await run("log", () => sb<Report>("meals/log", { body: v }), "Saved");
          if (r) setData(r);
          return r !== undefined;
        }}
      />
      {data.rows.length === 0 && <Empty>Nothing recorded in the last 30 days.</Empty>}
      {data.rows.map((r) => (
        <Card key={r.day + r.meal} className="p-3 text-sm">
          <p className="font-medium">
            {dayText(r.day)} · {MEAL[r.meal]}
          </p>
          <p>
            {r.marked} marked by class
            {r.logged != null ? ` · ${r.logged} in the register` : ""}
            {r.grainGrams != null ? ` · ${(r.grainGrams / 1000).toFixed(1)} kg grain` : ""}
            {r.note ? ` · ${r.note}` : ""}
          </p>
        </Card>
      ))}
    </div>
  );
}
