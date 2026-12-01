"use client";

import Link from "next/link";
import { Btn, Card, Empty, Loading } from "@/components/kit";
import { Problem, timeText, useLoad } from "@/components/forms";
import { BarList, type Chart } from "./bar-list";

type Data = {
  asOf: string;
  figures: {
    key: string;
    label: string;
    value: string;
    definition: string;
    link: string;
    attention: boolean;
  }[];
  charts: Chart[];
  followUp: { student: string; classLabel?: string | null; signal: string }[];
};

export function Centre() {
  const { data, error, reload } = useLoad<Data>("analytics/centre");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div className="space-y-5">
      <p className="text-ink-muted flex flex-wrap items-center gap-3 text-sm">
        Figures as of {timeText(data.asOf)}
        <Btn size="sm" onClick={reload}>
          Refresh
        </Btn>
      </p>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-4">
        {data.figures.map((f) => (
          <li key={f.key}>
            <Link href={f.link} className="block h-full" title={f.definition}>
              <Card className="h-full p-3">
                <p className="text-ink-muted text-xs">{f.label}</p>
                <p className="text-2xl font-bold">{f.value}</p>
                {f.attention && (
                  <p className="text-xs font-semibold text-amber-800">⚠ Needs attention</p>
                )}
                <p className="text-ink-muted mt-1 text-[11px]">{f.definition}</p>
              </Card>
            </Link>
          </li>
        ))}
      </ul>
      <div className="grid gap-4 lg:grid-cols-2">
        {data.charts.map((c) => (
          <BarList key={c.key} chart={c} />
        ))}
      </div>
      <section aria-labelledby="fu" className="space-y-2">
        <h2 id="fu" className="text-lg font-semibold">
          Students to follow up
        </h2>
        <p className="text-ink-muted text-sm">
          A signal is a reason to look, not a judgement about a student.
        </p>
        {data.followUp.length === 0 && <Empty>No signals at present.</Empty>}
        {data.followUp.map((f) => (
          <Card key={f.student + f.signal} className="p-3 text-sm">
            <span className="font-medium">
              {f.student} {f.classLabel ? `· ${f.classLabel}` : ""}
            </span>
            <span className="text-ink-muted block text-xs">{f.signal}</span>
          </Card>
        ))}
      </section>
    </div>
  );
}
