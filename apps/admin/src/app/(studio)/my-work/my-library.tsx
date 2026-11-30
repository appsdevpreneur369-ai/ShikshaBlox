"use client";

import { useEffect, useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, type Loan, type Reservation } from "../library/types";

type Mine = { loans: Loan[]; fines: Loan[]; reservations: Reservation[] };
type Found = {
  id: string;
  kind: string;
  title: string;
  authors?: string | null;
  resourceUrl?: string | null;
  available: number;
};

/** The signed-in person's books and a catalogue search. Hidden without the library module. */
export function MyLibrary() {
  const [mine, setMine] = useState<Mine | null>(null);
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Found[]>([]);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void sb<Mine>("my-library")
          .then(setMine)
          .catch(() => setMine(null)),
      0,
    );
    return () => clearTimeout(t);
  }, []);
  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("search", () =>
          sb<Found[]>(`my-library/search?q=${encodeURIComponent(q.trim())}`),
        ).then((r) => setFound(r ?? [])),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  if (!mine) return null;
  const change = async (path: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Mine>(path, { method: "POST", body }), ok);
    if (r) setMine(r);
  };
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">My library</h2>
      {mine.loans.length === 0 && mine.reservations.length === 0 && (
        <p className="text-ink-muted text-sm">No books with you.</p>
      )}
      <ul className="divide-y divide-black/5 text-sm">
        {mine.loans.map((l) => (
          <li key={l.id} className="py-2">
            {l.title}
            <span className={`block text-xs ${l.daysLate ? "text-red-700" : "text-ink-muted"}`}>
              {l.accessionNo} · due {day(l.dueOn)}
              {l.daysLate ? " · overdue" : ""}
            </span>
          </li>
        ))}
        {mine.reservations.map((r) => (
          <li key={r.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <span>
              {r.title}
              <span className="text-ink-muted block text-xs">
                {r.status === "READY" && r.readyUntil
                  ? `Ready for you until ${day(r.readyUntil)}`
                  : "Reserved, waiting"}
              </span>
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Cancel my reservation of ${r.title}`}
              onClick={() => void change(`my-library/reservations/${r.id}/cancel`, {}, "Cancelled")}
            >
              Cancel
            </Btn>
          </li>
        ))}
      </ul>
      <Field label="Find a book in the library">
        <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {q.trim().length >= 2 && (
        <ul className="divide-y divide-black/5 text-sm">
          {found.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>
                {t.title}
                <span className="text-ink-muted block text-xs">
                  {t.authors ? `${t.authors} · ` : ""}
                  {t.kind === "ONLINE" ? "Online" : `${t.available} on the shelf`}
                </span>
              </span>
              {t.resourceUrl ? (
                <a
                  className="text-primary font-semibold underline"
                  href={t.resourceUrl}
                  target="_blank"
                  rel="noreferrer"
                >
                  Open
                </a>
              ) : (
                <Btn
                  size="sm"
                  aria-label={`Reserve ${t.title} for me`}
                  onClick={() =>
                    void change("my-library/reservations", { titleId: t.id }, "Reserved")
                  }
                >
                  Reserve
                </Btn>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
