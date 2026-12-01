"use client";

import { Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { dayText, Problem, Tiles, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { STATUS, type Outcomes } from "./types";

export function OutcomesView() {
  const { data, error } = useLoad<Outcomes>("guidance/outcomes");
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const download = async () => {
    const r = await run("csv", () => sb<{ csv: string }>("guidance/outcomes.csv"));
    if (!r) return;
    const url = URL.createObjectURL(new Blob(["﻿", r.csv], { type: "text/csv;charset=utf-8" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "university-applications.csv";
    a.click();
    URL.revokeObjectURL(url);
  };
  return (
    <div className="space-y-3">
      <Tiles
        items={[
          ["Students counselled", data.students],
          ["Places accepted", data.accepted.length],
        ]}
      />
      <Btn onClick={() => void download()}>All applications (CSV)</Btn>
      {data.byStatus.length > 0 && (
        <Card className="p-4 text-sm">
          <h2 className="font-semibold">Students with an application at each step</h2>
          <ul>
            {data.byStatus.map((c) => (
              <li key={c.label}>
                {STATUS[c.label]}: {c.students}
              </li>
            ))}
          </ul>
        </Card>
      )}
      {data.acceptedByCountry.length > 0 && (
        <Card className="p-4 text-sm">
          <h2 className="font-semibold">Accepted places by country</h2>
          <ul>
            {data.acceptedByCountry.map((c) => (
              <li key={c.label}>
                {c.label}: {c.students}
              </li>
            ))}
          </ul>
        </Card>
      )}
      <h2 className="font-semibold">Destinations</h2>
      {data.accepted.length === 0 && <Empty>No accepted places yet.</Empty>}
      {data.accepted.map((d) => (
        <Card key={d.student + d.university} className="p-3 text-sm">
          <p className="font-medium">
            {d.student}: {d.university}
          </p>
          <p className="text-ink-muted text-xs">
            {d.course} · {d.country}
            {d.decisionOn ? ` · offered ${dayText(d.decisionOn)}` : ""}
          </p>
        </Card>
      ))}
    </div>
  );
}
