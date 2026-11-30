"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { FineActions } from "./fine-actions";
import { LoanRow } from "./loan-row";
import { day, rupees, type Account, type Loan, type Person } from "./types";

/** The issue desk. Accession numbers can be typed or read by a keyboard scanner. */
export function Desk({ billing, onChanged }: { billing: boolean; onChanged: () => Promise<void> }) {
  const [back, setBack] = useState("");
  const [damaged, setDamaged] = useState(false);
  const [returned, setReturned] = useState<{ loan: Loan; heldFor?: string | null } | null>(null);
  const [q, setQ] = useState("");
  const [people, setPeople] = useState<Person[]>([]);
  const [account, setAccount] = useState<Account | null>(null);
  const [code, setCode] = useState("");
  const { busy, run } = useAction();

  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("people", () =>
          sb<Person[]>(`library/borrowers?q=${encodeURIComponent(q.trim())}`),
        ).then((r) => setPeople(r ?? [])),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);

  const open = async (type: string, id: string) => {
    const a = await run("account", () => sb<Account>(`library/borrowers/${type}/${id}`));
    if (a) setAccount(a);
  };
  const refresh = async () => {
    if (account) await open(account.person.type, account.person.id);
    await onChanged();
  };

  return (
    <div className="space-y-5">
      <Card className="space-y-3">
        <h2 className="font-semibold">Take a book back</h2>
        <form
          className="flex flex-wrap items-end gap-3"
          onSubmit={async (e) => {
            e.preventDefault();
            if (!back.trim()) return;
            const r = await run("return", () =>
              sb<{ loan: Loan; heldFor?: string | null }>("library/returns", {
                body: { accessionNo: back.trim(), damaged },
              }),
            );
            if (r) {
              setReturned(r);
              setBack("");
              setDamaged(false);
              await refresh();
            }
          }}
        >
          <Field label="Accession number being returned">
            <input
              className={`${inputCls} uppercase`}
              maxLength={30}
              value={back}
              onChange={(e) => setBack(e.target.value)}
            />
          </Field>
          <label className="flex items-center gap-2 pb-2.5 text-sm">
            <input
              type="checkbox"
              className="size-5"
              checked={damaged}
              onChange={(e) => setDamaged(e.target.checked)}
            />
            Damaged
          </label>
          <Btn type="submit" variant="primary" busy={busy === "return"} disabled={!back.trim()}>
            Return
          </Btn>
        </form>
        {returned && (
          <div role="status" className="rounded-xl bg-emerald-50 p-3 text-sm">
            <p className="font-semibold">
              {returned.loan.title} returned by {returned.loan.borrower}
              {returned.loan.finePaise > 0
                ? ` · fine ${rupees(returned.loan.finePaise)} (${returned.loan.daysLate} days late)`
                : ""}
            </p>
            {returned.heldFor && (
              <p className="font-semibold text-amber-800">
                Keep it aside: reserved by {returned.heldFor}.
              </p>
            )}
            {returned.loan.fineStatus === "DUE" && (
              <FineActions
                loan={returned.loan}
                billing={billing}
                onDone={async (loan) => {
                  setReturned({ ...returned, loan });
                  await refresh();
                }}
              />
            )}
          </div>
        )}
      </Card>

      {!account ? (
        <Card className="space-y-3">
          <h2 className="font-semibold">Lend a book</h2>
          <Field label="Borrower's name, admission number or employee code">
            <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
          </Field>
          {q.trim().length >= 2 && (
            <ul className="divide-y divide-black/5 text-sm">
              {people.map((p) => (
                <li key={`${p.type}-${p.id}`}>
                  <button
                    type="button"
                    className="flex w-full flex-wrap items-center justify-between gap-2 py-2.5 text-left hover:bg-black/[0.02]"
                    onClick={() => {
                      setQ("");
                      void open(p.type, p.id);
                    }}
                  >
                    <span>
                      <span className="font-medium">{p.name}</span>{" "}
                      <span className="text-ink-muted">{p.group}</span>
                    </span>
                    {p.type === "STAFF" && <Badge>Staff</Badge>}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Card>
      ) : (
        <Card className="space-y-3">
          <div className="flex flex-wrap items-start justify-between gap-2">
            <h2 className="text-lg font-bold">
              {account.person.name}{" "}
              <span className="text-ink-muted text-sm font-normal">{account.person.group}</span>
            </h2>
            <Btn size="sm" variant="ghost" onClick={() => setAccount(null)}>
              Another borrower
            </Btn>
          </div>
          <p className="text-sm">
            {account.loans.length} of {account.limit} books out
          </p>
          {account.blocked && (
            <p role="alert" className="rounded-xl bg-amber-50 p-3 text-sm font-semibold">
              {account.blocked}
            </p>
          )}
          {!account.blocked && (
            <form
              className="flex flex-wrap items-end gap-3"
              onSubmit={async (e) => {
                e.preventDefault();
                if (!code.trim()) return;
                const a = await run(
                  "issue",
                  () =>
                    sb<Account>("library/loans", {
                      body: {
                        accessionNo: code.trim(),
                        borrowerType: account.person.type,
                        borrowerId: account.person.id,
                      },
                    }),
                  "Lent",
                );
                if (a) {
                  setAccount(a);
                  setCode("");
                  await onChanged();
                }
              }}
            >
              <Field label="Accession number to lend">
                <input
                  className={`${inputCls} uppercase`}
                  maxLength={30}
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                />
              </Field>
              <Btn type="submit" variant="success" busy={busy === "issue"} disabled={!code.trim()}>
                Lend
              </Btn>
            </form>
          )}
          <ul className="space-y-2">
            {account.loans.map((l) => (
              <LoanRow key={l.id} l={l} onChanged={refresh} />
            ))}
          </ul>
          {account.fines.map((l) => (
            <div key={l.id} className="rounded-xl bg-amber-50 p-3 text-sm">
              <p>
                Fine {rupees(l.finePaise)} · {l.title}
              </p>
              <FineActions loan={l} billing={billing} onDone={refresh} />
            </div>
          ))}
          {account.reservations.map((r) => (
            <div key={r.id} className="flex flex-wrap items-center justify-between gap-2 text-sm">
              <span>
                Reserved: {r.title} ·{" "}
                {r.status === "READY" && r.readyUntil
                  ? `ready (${r.accessionNo}) until ${day(r.readyUntil)}`
                  : "waiting"}
              </span>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Cancel reservation of ${r.title}`}
                onClick={async () => {
                  const x = await run(
                    r.id,
                    () => sb(`library/reservations/${r.id}/cancel`, { method: "POST" }),
                    "Cancelled",
                  );
                  if (x !== undefined) await refresh();
                }}
              >
                Cancel
              </Btn>
            </div>
          ))}
          <ReserveFor account={account} onDone={setAccount} />
        </Card>
      )}
    </div>
  );
}

function ReserveFor({ account, onDone }: { account: Account; onDone: (a: Account) => void }) {
  const [q, setQ] = useState("");
  const [found, setFound] = useState<{ id: string; title: string; available: number }[]>([]);
  const { run } = useAction();
  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("titles", () =>
          sb<{ id: string; title: string; available: number; kind: string }[]>(
            `library/titles?q=${encodeURIComponent(q.trim())}`,
          ),
        ).then((r) => setFound((r ?? []).filter((t) => t.kind !== "ONLINE").slice(0, 8))),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  return (
    <div className="space-y-2">
      <Field label="Reserve a title for this borrower">
        <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {q.trim().length >= 2 && (
        <ul className="divide-y divide-black/5 text-sm">
          {found.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>
                {t.title} <span className="text-ink-muted">({t.available} on the shelf)</span>
              </span>
              <Btn
                size="sm"
                aria-label={`Reserve ${t.title}`}
                onClick={async () => {
                  const a = await run(
                    t.id,
                    () =>
                      sb<Account>("library/reservations", {
                        body: {
                          titleId: t.id,
                          borrowerType: account.person.type,
                          borrowerId: account.person.id,
                        },
                      }),
                    "Reserved",
                  );
                  if (a) {
                    onDone(a);
                    setQ("");
                  }
                }}
              >
                Reserve
              </Btn>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
