"use client";

import { useEffect, useState } from "react";
import { Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { CsvLink } from "./run-view";
import { financialYear, money, todayIst, type YearRow } from "./types";

export function YearView() {
  const current = financialYear(todayIst().slice(0, 7));
  const start = Number(current.slice(0, 4));
  const years = [0, 1, 2].map((n) => financialYear(`${start - n}-04`));
  const [year, setYear] = useState(current);
  const [rows, setRows] = useState<YearRow[] | null>(null);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("year", () => sb<YearRow[]>(`payroll/years/${year}`)).then((r) =>
          setRows(r ?? []),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [year, run]);
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <Field label="Financial year">
          <select
            className={inputCls}
            value={year}
            onChange={(e) => {
              setRows(null);
              setYear(e.target.value);
            }}
          >
            {years.map((y) => (
              <option key={y} value={y}>
                April {y.slice(0, 4)} to March {Number(y.slice(0, 4)) + 1}
              </option>
            ))}
          </select>
        </Field>
        <CsvLink href={`/api/backend/payroll/years/${year}/salary-and-tax.csv`}>
          Salary and tax (CSV)
        </CsvLink>
      </div>
      <p className="text-ink-muted text-sm">
        Approved months only. The statement gives the figures for each person&apos;s annual tax
        certificate; it is not the certificate issued by the tax department&apos;s portal.
      </p>
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>No approved salaries in this year.</Empty>
      ) : (
        <ul className="space-y-2">
          {rows.map((r) => (
            <li key={r.staffId}>
              <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
                <span>
                  <span className="font-semibold">{r.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {r.months} month(s) · gross {money(r.earnings)} · TDS {money(r.tds)}
                  </span>
                </span>
                <a
                  href={`/print/salary-statement?year=${year}&staff=${r.staffId}`}
                  target="_blank"
                  rel="noreferrer"
                  aria-label={`Annual statement of ${r.name}`}
                  className="text-primary text-xs font-semibold underline"
                >
                  Statement
                </a>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
