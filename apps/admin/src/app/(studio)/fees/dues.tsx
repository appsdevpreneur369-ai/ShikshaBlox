"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, money, type Can, type DueRow, type Overview, type Summary } from "./types";

type ReminderResult = { sent: number; skipped: string[] };

export function Dues({
  ov,
  can,
  onOpen,
}: {
  ov: Overview;
  can: Can;
  onOpen: (studentId: string) => void;
}) {
  const [grade, setGrade] = useState("");
  const [overdueOnly, setOverdueOnly] = useState(true);
  const [rows, setRows] = useState<DueRow[] | null>(null);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [picked, setPicked] = useState<string[]>([]);
  const [result, setResult] = useState<ReminderResult | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const r = await run("load", () =>
      sb<DueRow[]>(
        `fees/dues?grade=${encodeURIComponent(grade)}&overdueOnly=${String(overdueOnly)}`,
      ),
    );
    setRows(r ?? []);
    setPicked([]);
    if (can.manage) setSummary((await run("sum", () => sb<Summary>("fees/summary"))) ?? null);
  }, [grade, overdueOnly, can.manage, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  const total = (rows ?? []).reduce((s, r) => s + (overdueOnly ? r.overduePaise : r.duePaise), 0);
  const remindable = (rows ?? []).filter((r) => r.overduePaise > 0).map((r) => r.studentId);

  return (
    <div className="space-y-4">
      {summary && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {(
            [
              ["Billed this year", summary.billedPaise],
              ["Collected", summary.collectedPaise],
              ["Outstanding", summary.outstandingPaise],
              ["Overdue", summary.overduePaise],
            ] as const
          ).map(([k, v]) => (
            <Card key={k} className="p-4">
              <p className="text-ink-muted text-xs">{k}</p>
              <p className="text-lg font-bold tabular-nums">{money(v)}</p>
            </Card>
          ))}
        </div>
      )}
      <div className="flex flex-wrap items-center gap-3">
        <select
          aria-label="Class"
          className={`${inputCls} w-auto!`}
          value={grade}
          onChange={(e) => setGrade(e.target.value)}
        >
          <option value="">All classes</option>
          {ov.grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <label className="flex items-center gap-1.5 text-sm">
          <input
            type="checkbox"
            checked={overdueOnly}
            onChange={(e) => setOverdueOnly(e.target.checked)}
          />
          Overdue only
        </label>
        {rows && rows.length > 0 && (
          <span className="text-sm">
            {rows.length} student(s) · <strong>{money(total)}</strong>
          </span>
        )}
      </div>
      {can.manage && remindable.length > 0 && (
        <div className="flex flex-wrap items-center gap-2">
          <Btn
            size="sm"
            onClick={() => setPicked(picked.length === remindable.length ? [] : remindable)}
          >
            {picked.length === remindable.length ? "Clear selection" : "Select all overdue"}
          </Btn>
          <Btn
            size="sm"
            variant="primary"
            busy={busy === "remind"}
            disabled={picked.length === 0}
            onClick={async () => {
              const r = await run("remind", () =>
                sb<ReminderResult>("fees/reminders", { body: { studentIds: picked } }),
              );
              if (r) {
                setResult(r);
                await load();
              }
            }}
          >
            Send reminder to {picked.length} family(ies)
          </Btn>
        </div>
      )}
      {result && (
        <Card className="space-y-1">
          <p role="status" className="text-sm font-medium">
            {result.sent} reminder(s) queued
            {result.skipped.length ? `, ${result.skipped.length} not sent` : ""}.
          </p>
          {result.skipped.length > 0 && (
            <ul className="text-ink-muted list-disc pl-5 text-xs">
              {result.skipped.slice(0, 20).map((s) => (
                <li key={s}>{s}</li>
              ))}
            </ul>
          )}
        </Card>
      )}
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>Nothing is due.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((r) => (
            <li key={r.studentId} className="flex flex-wrap items-center gap-3 px-4 py-3">
              {can.manage && (
                <input
                  type="checkbox"
                  aria-label={`Remind ${r.name}`}
                  disabled={r.overduePaise === 0}
                  checked={picked.includes(r.studentId)}
                  onChange={(e) =>
                    setPicked(
                      e.target.checked
                        ? [...picked, r.studentId]
                        : picked.filter((x) => x !== r.studentId),
                    )
                  }
                />
              )}
              <button
                type="button"
                className="min-w-[11rem] flex-1 text-left"
                onClick={() => onOpen(r.studentId)}
              >
                <span className="block text-sm font-medium underline-offset-2 hover:underline">
                  {r.name}
                </span>
                <span className="text-ink-muted text-xs">
                  {r.admissionNo}
                  {r.classLabel ? ` · ${r.classLabel}` : ""}
                  {r.guardianPhone ? ` · ${r.guardianPhone}` : ""}
                  {r.lastReminded ? ` · reminded ${day(r.lastReminded)}` : ""}
                </span>
              </button>
              {r.daysOverdue > 0 && <Badge tone="amber">{r.daysOverdue} days</Badge>}
              <span className="w-24 text-right text-sm font-semibold tabular-nums">
                {money(overdueOnly ? r.overduePaise : r.duePaise)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
