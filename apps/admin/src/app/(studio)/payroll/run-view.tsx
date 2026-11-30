"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Download, Trash2 } from "lucide-react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { AdjustForm } from "./adjust-form";
import {
  RUN_LABEL,
  RUN_TONE,
  day,
  money,
  monthName,
  todayIst,
  type Overview,
  type Run,
} from "./types";

export function CsvLink({ href, children }: { href: string; children: string }) {
  return (
    <a
      href={href}
      download
      className="text-ink inline-flex h-8 items-center gap-1.5 rounded-full bg-white px-3 text-xs font-medium ring-1 ring-black/10 hover:bg-black/[0.03]"
    >
      <Download className="size-3.5" aria-hidden /> {children}
    </a>
  );
}

export function RunView({
  id,
  ov,
  canApprove,
  onBack,
}: {
  id: string;
  ov: Overview;
  canApprove: boolean;
  onBack: () => void;
}) {
  const [r, setR] = useState<Run | null>(null);
  const [changing, setChanging] = useState<string | null>(null);
  const [reason, setReason] = useState("");
  const [paid, setPaid] = useState({ paidOn: todayIst(), reference: "" });
  const [removing, setRemoving] = useState(false);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const x = await run("load", () => sb<Run>(`payroll/runs/${id}`));
    if (x) setR(x);
  }, [id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  const act = async (key: string, path: string, ok: string, body?: unknown, method = "POST") => {
    const x = await run(key, () => sb<Run>(path, { method, body }), ok);
    if (x) {
      setR(x);
      setReason("");
    }
    return !!x;
  };
  if (!r) return <Loading />;
  const has = (f: string) => ov.features.includes(f);
  const draft = r.status === "DRAFT";
  const excluded = r.adjustments.filter((a) => a.kind === "EXCLUDE");
  const t = r.totals;
  const facts: [string, number][] = [
    ["Gross salary", t.earnings],
    ["Deductions", t.deductions],
    ["Net to pay", t.net],
    ["Employer PF and ESI", t.pfPension + t.pfEmployer + t.esiEmployer],
  ];
  const owed: [string, number][] = [
    ["Provident fund", t.pfEmployee + t.pfPension + t.pfEmployer],
    ["ESI", t.esiEmployee + t.esiEmployer],
    ["Professional tax", t.professionalTax],
    ["TDS", t.tds],
  ];
  const csv = `/api/backend/payroll/runs/${r.id}`;

  return (
    <div className="space-y-4">
      <Btn size="sm" variant="ghost" onClick={onBack}>
        <ArrowLeft className="size-4" aria-hidden /> All pay runs
      </Btn>
      <Card className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-xl font-bold">{monthName(r.month)}</h2>
          <Badge tone={RUN_TONE[r.status]}>{RUN_LABEL[r.status]}</Badge>
        </div>
        <p className="text-ink-muted text-xs">
          {r.calculatedBy ? `Calculated by ${r.calculatedBy}. ` : ""}
          {r.approvedAt ? `Approved${r.approvedBy ? ` by ${r.approvedBy}` : ""}. ` : ""}
          {r.paidOn ? `Paid on ${day(r.paidOn)}${r.paymentRef ? ` (${r.paymentRef})` : ""}.` : ""}
        </p>
        <dl className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          {facts.map(([k, v]) => (
            <div key={k}>
              <dt className="text-ink-muted text-xs">{k}</dt>
              <dd className="text-lg font-bold tabular-nums">{money(v)}</dd>
            </div>
          ))}
        </dl>
        <p className="text-sm">
          To remit:{" "}
          {owed.map(([k, v], i) => (
            <span key={k}>
              {i ? " · " : ""}
              {k} {money(v)}
            </span>
          ))}
        </p>
        {r.notices.length > 0 && (
          <ul className="space-y-1 rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
            {r.notices.map((n) => (
              <li key={n}>{n}</li>
            ))}
          </ul>
        )}
        <div className="flex flex-wrap gap-2">
          <CsvLink href={`${csv}/register.csv`}>Salary register</CsvLink>
          {!draft && has("bank_advice") && <CsvLink href={`${csv}/bank.csv`}>Bank list</CsvLink>}
          {!draft && has("statutory_deductions") && (
            <>
              <CsvLink href={`${csv}/pf.csv`}>PF details</CsvLink>
              <CsvLink href={`${csv}/esi.csv`}>ESI details</CsvLink>
            </>
          )}
          {!draft && has("payroll_journal") && (
            <CsvLink href={`${csv}/journal.csv`}>Accounts journal</CsvLink>
          )}
        </div>
      </Card>

      {draft && (
        <div className="flex flex-wrap items-center gap-2">
          <Btn
            busy={busy === "calculate"}
            onClick={() => void act("calculate", `payroll/runs/${r.id}/calculate`, "Recalculated")}
          >
            Recalculate
          </Btn>
          {canApprove ? (
            <Btn
              variant="success"
              busy={busy === "approve"}
              onClick={() => void act("approve", `payroll/runs/${r.id}/approve`, "Month approved")}
            >
              Approve month
            </Btn>
          ) : (
            <p className="text-ink-muted text-sm">The school administrator approves the month.</p>
          )}
          {removing ? (
            <>
              <Btn
                variant="danger"
                busy={busy === "delete"}
                onClick={async () => {
                  const ok = await run(
                    "delete",
                    async () => {
                      await sb(`payroll/runs/${r.id}`, { method: "DELETE" });
                      return true;
                    },
                    "Draft deleted",
                  );
                  if (ok) onBack();
                }}
              >
                Yes, delete this draft
              </Btn>
              <Btn variant="ghost" onClick={() => setRemoving(false)}>
                Keep it
              </Btn>
            </>
          ) : (
            <Btn variant="ghost" onClick={() => setRemoving(true)}>
              Delete draft
            </Btn>
          )}
        </div>
      )}

      {r.status === "APPROVED" && canApprove && (
        <Card className="space-y-3">
          <h3 className="font-semibold">After paying the salaries</h3>
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Paid on">
              <input
                className={inputCls}
                type="date"
                max={todayIst()}
                value={paid.paidOn}
                onChange={(e) => setPaid({ ...paid, paidOn: e.target.value })}
              />
            </Field>
            <Field label="Bank reference">
              <input
                className={inputCls}
                maxLength={80}
                value={paid.reference}
                onChange={(e) => setPaid({ ...paid, reference: e.target.value })}
              />
            </Field>
            <Btn
              variant="primary"
              busy={busy === "paid"}
              onClick={() => void act("paid", `payroll/runs/${r.id}/paid`, "Marked paid", paid)}
            >
              Mark paid
            </Btn>
          </div>
        </Card>
      )}

      {r.status !== "DRAFT" && canApprove && (
        <Card className="flex flex-wrap items-end gap-2">
          <Field label={r.status === "PAID" ? "Why was it not paid?" : "Why reopen?"}>
            <input
              className={inputCls}
              maxLength={200}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </Field>
          <Btn
            variant="danger"
            disabled={!reason.trim()}
            busy={busy === "back"}
            onClick={() =>
              void act(
                "back",
                `payroll/runs/${r.id}/${r.status === "PAID" ? "undo-paid" : "reopen"}`,
                r.status === "PAID" ? "Payment record removed" : "Reopened",
                { reason },
              )
            }
          >
            {r.status === "PAID" ? "Remove payment record" : "Reopen month"}
          </Btn>
        </Card>
      )}

      <ul className="space-y-3">
        {r.slips.map((s) => {
          const mine = r.adjustments.filter((a) => a.staffId === s.staffId);
          return (
            <li key={s.id}>
              <Card className="space-y-2 p-4">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-semibold">{s.name}</p>
                    <p className="text-ink-muted text-xs">
                      {s.employeeCode} · paid {s.basisDays - s.unpaidDays} of {s.basisDays} days
                    </p>
                  </div>
                  <div className="text-right">
                    <p className="text-lg font-bold tabular-nums">{money(s.net)}</p>
                    <p className="text-ink-muted text-xs tabular-nums">
                      {money(s.earnings)} less {money(s.deductions)}
                    </p>
                  </div>
                </div>
                {s.warnings.length > 0 && (
                  <p className="text-xs text-amber-800">{s.warnings.join(" · ")}</p>
                )}
                {mine.length > 0 && (
                  <ul className="space-y-1 text-sm">
                    {mine.map((a) => (
                      <li key={a.id} className="flex items-center gap-2">
                        <span className="flex-1">
                          {a.label}:{" "}
                          {a.kind === "UNPAID_DAYS"
                            ? `${a.days} day(s)`
                            : `${a.kind === "DEDUCTION" ? "minus " : ""}${money(a.amount)}`}
                        </span>
                        {draft && (
                          <Btn
                            size="sm"
                            variant="ghost"
                            aria-label={`Remove ${a.label} for ${s.name}`}
                            onClick={() =>
                              void act(
                                "remove",
                                `payroll/adjustments/${a.id}`,
                                "Removed",
                                undefined,
                                "DELETE",
                              )
                            }
                          >
                            <Trash2 className="size-4" aria-hidden />
                          </Btn>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
                <div className="flex flex-wrap gap-2">
                  {has("payslips") && (
                    <a
                      href={`/print/payslip?id=${s.id}`}
                      target="_blank"
                      rel="noreferrer"
                      aria-label={`Payslip of ${s.name}`}
                      className="text-primary inline-flex h-8 items-center text-xs font-semibold underline"
                    >
                      Payslip
                    </a>
                  )}
                  {draft && changing !== s.staffId && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Change this month for ${s.name}`}
                      onClick={() => setChanging(s.staffId)}
                    >
                      Change this month
                    </Btn>
                  )}
                </div>
                {draft && changing === s.staffId && (
                  <AdjustForm
                    name={s.name}
                    busy={busy === "adjust"}
                    onCancel={() => setChanging(null)}
                    onSave={async (body) => {
                      const ok = await act(
                        "adjust",
                        `payroll/runs/${r.id}/adjustments`,
                        "Recalculated",
                        { ...body, staffId: s.staffId },
                      );
                      if (ok) setChanging(null);
                    }}
                  />
                )}
              </Card>
            </li>
          );
        })}
      </ul>

      {excluded.length > 0 && (
        <Card className="space-y-2">
          <h3 className="font-semibold">Left out of this run</h3>
          <ul className="space-y-1 text-sm">
            {excluded.map((a) => (
              <li key={a.id} className="flex flex-wrap items-center gap-2">
                <span className="flex-1">
                  {a.staffName} · {a.label}
                </span>
                {draft && (
                  <Btn
                    size="sm"
                    onClick={() =>
                      void act(
                        "remove",
                        `payroll/adjustments/${a.id}`,
                        "Included again",
                        undefined,
                        "DELETE",
                      )
                    }
                  >
                    Include {a.staffName} again
                  </Btn>
                )}
              </li>
            ))}
          </ul>
        </Card>
      )}
    </div>
  );
}
