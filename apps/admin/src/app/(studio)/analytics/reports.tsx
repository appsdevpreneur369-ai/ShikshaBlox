"use client";

import { useState } from "react";
import { Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import { dayText, Problem, rupees, useLoad, type Option } from "@/components/forms";
import { sb } from "@/lib/studio";

type Column = { key: string; label: string; type: string };
type Dataset = {
  key: string;
  label: string;
  dated: boolean;
  byClass: boolean;
  columns: Column[];
};
type Saved = {
  id: string;
  name: string;
  dataset: string;
  columns: string[];
  sectionId?: string | null;
  lastDays?: number | null;
};
type Builder = { datasets: Dataset[]; saved: Saved[] };
type Result = { dataset: string; columns: Column[]; rows: (string | null)[][]; cut: boolean };

/** The first day of a period that ends today and covers `days` days. */
const startOfLast = (days: number) =>
  new Date(Date.now() - (days - 1) * 86400000).toISOString().slice(0, 10);
/** How many days a period from `first` to today covers. */
const daysFrom = (first: string) =>
  Math.round((Date.now() - new Date(first).getTime()) / 86400000) + 1;

const show = (type: string, v: string | null) =>
  v == null ? "" : type === "money" ? rupees(Number(v)) : type === "date" ? dayText(v) : v;

/** A cell that a spreadsheet will not read as a formula. */
const cell = (v: string) => {
  const safe = /^[=+\-@\t\r]/.test(v) ? `'${v}` : v;
  return /[",\r\n]/.test(safe) ? `"${safe.replaceAll('"', '""')}"` : safe;
};

function toCsv(r: Result) {
  const line = (cells: string[]) => cells.map(cell).join(",");
  return [
    line(r.columns.map((c) => c.label)),
    ...r.rows.map((row) =>
      line(
        row.map((v, i) =>
          v == null ? "" : r.columns[i]!.type === "money" ? (Number(v) / 100).toFixed(2) : v,
        ),
      ),
    ),
  ].join("\r\n");
}

export function Reports() {
  const { data, error, setData } = useLoad<Builder>("analytics/reports");
  const { data: sections } = useLoad<Option[]>("lookup/sections");
  const [key, setKey] = useState("");
  const [columns, setColumns] = useState<string[]>([]);
  const [section, setSection] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [name, setName] = useState("");
  const [result, setResult] = useState<Result | null>(null);
  const { busy, run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const dataset = data.datasets.find((d) => d.key === key);
  const choose = (next: string, saved?: Saved) => {
    setKey(next);
    setResult(null);
    setColumns(
      saved?.columns ?? data.datasets.find((d) => d.key === next)?.columns.map((c) => c.key) ?? [],
    );
    setSection(saved?.sectionId ?? "");
    setTo("");
    setFrom(saved?.lastDays ? startOfLast(saved.lastDays) : "");
    setName(saved?.name ?? "");
  };
  const query = () => ({
    dataset: key,
    columns,
    sectionId: section || null,
    from: from || null,
    to: to || null,
  });
  const download = () => {
    const url = URL.createObjectURL(
      new Blob(["﻿", toCsv(result!)], { type: "text/csv;charset=utf-8" }),
    );
    const a = document.createElement("a");
    a.href = url;
    a.download = `${result!.dataset.toLowerCase()}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };
  return (
    <div className="space-y-4">
      {data.saved.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {data.saved.map((s) => (
            <span key={s.id} className="inline-flex items-center gap-1">
              <Btn size="sm" onClick={() => choose(s.dataset, s)}>
                {s.name}
              </Btn>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Forget ${s.name}`}
                onClick={async () => {
                  const r = await run(s.id, () =>
                    sb<Builder>(`analytics/reports/${s.id}`, { method: "DELETE" }),
                  );
                  if (r) setData(r);
                }}
              >
                ✕
              </Btn>
            </span>
          ))}
        </div>
      )}
      <Card className="space-y-3">
        <Field label="Report on">
          <select className={inputCls} value={key} onChange={(e) => choose(e.target.value)}>
            <option value="">Choose…</option>
            {data.datasets.map((d) => (
              <option key={d.key} value={d.key}>
                {d.label}
              </option>
            ))}
          </select>
        </Field>
        {dataset && (
          <>
            <fieldset className="grid grid-cols-2 gap-1 sm:grid-cols-4">
              <legend className="mb-1 text-sm font-medium">Columns</legend>
              {dataset.columns.map((c) => (
                <label key={c.key} className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="size-5"
                    checked={columns.includes(c.key)}
                    onChange={(e) =>
                      setColumns(
                        e.target.checked ? [...columns, c.key] : columns.filter((x) => x !== c.key),
                      )
                    }
                  />
                  {c.label}
                </label>
              ))}
            </fieldset>
            <div className="grid gap-3 sm:grid-cols-3">
              {dataset.byClass && (
                <Field label="Class">
                  <select
                    className={inputCls}
                    value={section}
                    onChange={(e) => setSection(e.target.value)}
                  >
                    <option value="">All classes</option>
                    {(sections ?? []).map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.label}
                      </option>
                    ))}
                  </select>
                </Field>
              )}
              {dataset.dated && (
                <>
                  <Field label="From">
                    <input
                      className={inputCls}
                      type="date"
                      value={from}
                      onChange={(e) => setFrom(e.target.value)}
                    />
                  </Field>
                  <Field label="To">
                    <input
                      className={inputCls}
                      type="date"
                      value={to}
                      onChange={(e) => setTo(e.target.value)}
                    />
                  </Field>
                </>
              )}
            </div>
            <div className="flex flex-wrap items-end gap-2">
              <Btn
                variant="primary"
                busy={busy === "run"}
                disabled={!columns.length}
                onClick={async () => {
                  const r = await run("run", () =>
                    sb<Result>("analytics/reports/run", { body: query() }),
                  );
                  if (r) setResult(r);
                }}
              >
                Run report
              </Btn>
              <Field label="Save these settings as">
                <input
                  className={inputCls}
                  maxLength={80}
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
              </Field>
              <Btn
                disabled={!name.trim() || !columns.length}
                onClick={async () => {
                  const lastDays = from ? daysFrom(from) : null;
                  const r = await run(
                    "save",
                    () =>
                      sb<Builder>("analytics/reports", { body: { ...query(), name, lastDays } }),
                    "Saved",
                  );
                  if (r) setData(r);
                }}
              >
                Save
              </Btn>
            </div>
          </>
        )}
      </Card>
      {result && (
        <Card className="space-y-2 p-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p role="status" className="text-sm font-semibold">
              {result.rows.length} rows{result.cut ? " (only the first 5,000 are shown)" : ""}
            </p>
            {result.rows.length > 0 && (
              <Btn size="sm" onClick={download}>
                Download CSV
              </Btn>
            )}
          </div>
          {result.rows.length === 0 ? (
            <Empty>Nothing matches.</Empty>
          ) : (
            <div className="max-h-[60vh] overflow-auto">
              <table className="min-w-full text-sm">
                <thead className="sticky top-0 bg-white">
                  <tr>
                    {result.columns.map((c) => (
                      <th key={c.key} scope="col" className="px-2 py-1 text-left whitespace-nowrap">
                        {c.label}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {result.rows.slice(0, 500).map((row, i) => (
                    <tr key={i} className="border-t border-black/5">
                      {row.map((v, n) => (
                        <td key={n} className="px-2 py-1 whitespace-nowrap">
                          {show(result.columns[n]!.type, v)}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {result.rows.length > 500 && (
            <p className="text-ink-muted text-xs">
              The first 500 rows are on screen; the download has them all.
            </p>
          )}
        </Card>
      )}
    </div>
  );
}
