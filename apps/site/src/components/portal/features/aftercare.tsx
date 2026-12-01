"use client";

import { dayLong, money, Section, useFeature } from "./shared";

type View = {
  studentId: string;
  name: string;
  programs: {
    id: string;
    name: string;
    description?: string | null;
    meets?: string | null;
    venue?: string | null;
    provider?: string | null;
    feePaise: number;
    feeBasis: string;
    allocation: string;
    bookingCloses: string;
    open: boolean;
    status?: "REQUESTED" | "BOOKED" | "WAITING" | null;
    position?: number | null;
    arrived?: string | null;
    left?: string | null;
    collectedBy?: string | null;
  }[];
}[];

const BASIS: Record<string, string> = { TERM: "a term", MONTH: "a month", HOUR: "an hour" };

export function AftercareFeature() {
  const { data, error, busy, act } = useFeature<View>("aftercare");
  if (!data) return null;
  return (
    <Section id="aftercare" title="After school and day-care" error={error}>
      {data.map((c) => (
        <div key={c.studentId} className="sb-card grid gap-3 p-5 text-sm">
          <p className="text-base font-bold">{c.name}</p>
          {c.programs.map((p) => (
            <div key={p.id} className="grid gap-1">
              <p className="font-semibold">{p.name}</p>
              <p className="sb-muted">
                {[p.meets, p.venue, p.provider].filter(Boolean).join(" · ")}
                {p.feePaise ? ` · ${money(p.feePaise)} ${BASIS[p.feeBasis]}` : ""}
              </p>
              {p.description && <p className="sb-muted">{p.description}</p>}
              {p.arrived && (
                <p>
                  Today: arrived {p.arrived.slice(0, 5)}
                  {p.left ? `, collected ${p.left.slice(0, 5)} by ${p.collectedBy}` : ""}
                </p>
              )}
              {p.status && (
                <p className="font-medium">
                  {p.status === "BOOKED"
                    ? "Your child has a place."
                    : p.status === "WAITING"
                      ? `On the waiting list, number ${p.position}.`
                      : `In the draw. Places are drawn after ${dayLong(p.bookingCloses)}.`}
                </p>
              )}
              {p.open && (
                <button
                  type="button"
                  disabled={busy}
                  className="text-primary justify-self-start font-semibold underline"
                  aria-label={`${p.status ? "Cancel" : "Book"} ${p.name} for ${c.name}`}
                  onClick={() =>
                    void act(p.status ? "cancel" : "book", {
                      studentId: c.studentId,
                      programId: p.id,
                    })
                  }
                >
                  {p.status
                    ? "Cancel booking"
                    : p.allocation === "LOTTERY"
                      ? "Enter the draw"
                      : "Book a place"}
                </button>
              )}
            </div>
          ))}
        </div>
      ))}
    </Section>
  );
}
