"use client";

import { dayLong, Section, useFeature } from "./shared";

type View = {
  houses: { id: string; name: string; colour: string; points: number }[];
  children: {
    studentId: string;
    name: string;
    house: {
      house?: string | null;
      points: number;
      recent: { id: string; points: number; reason: string }[];
      achievements: { id: string; title: string; award?: string | null; achievedOn: string }[];
    };
    clubs: {
      id: string;
      name: string;
      meets?: string | null;
      venue?: string | null;
      description?: string | null;
      status?: "ENROLLED" | "WAITING" | null;
      full: boolean;
    }[];
    fixtures: {
      id: string;
      club: string;
      title: string;
      venue?: string | null;
      startsAt: string;
      note?: string | null;
    }[];
  }[];
};

export function ActivitiesFeature() {
  const { data, error, busy, act } = useFeature<View>("activities");
  if (!data) return null;
  return (
    <Section id="activities" title="Activities and houses" error={error}>
      {data.houses.length > 0 && (
        <div className="sb-card flex flex-wrap gap-4 p-5 text-sm">
          {data.houses.map((h) => (
            <p key={h.id} className="flex items-center gap-2">
              <span className="size-3 rounded-full" style={{ background: h.colour }} />
              <span className="font-medium">{h.name}</span> {h.points}
            </p>
          ))}
        </div>
      )}
      {data.children.map((c) => (
        <div key={c.studentId} className="sb-card grid gap-2 p-5 text-sm">
          <p className="text-base font-bold">
            {c.name}
            {c.house.house ? ` · ${c.house.house} house · ${c.house.points} points` : ""}
          </p>
          {c.house.recent.map((p) => (
            <p key={p.id} className="sb-muted">
              {p.points > 0 ? "+" : ""}
              {p.points} {p.reason}
            </p>
          ))}
          {c.house.achievements.map((a) => (
            <p key={a.id}>
              🏅 <span className="font-medium">{a.title}</span>
              {a.award ? ` · ${a.award}` : ""} · {dayLong(a.achievedOn)}
            </p>
          ))}
          {c.fixtures.map((f) => (
            <p key={f.id}>
              <span className="font-medium">{f.title}</span> ({f.club}) ·{" "}
              {new Date(f.startsAt).toLocaleString("en-IN", {
                day: "numeric",
                month: "short",
                hour: "numeric",
                minute: "2-digit",
              })}
              {f.venue ? ` · ${f.venue}` : ""}
              {f.note ? ` · ${f.note}` : ""}
            </p>
          ))}
          {c.clubs.map((k) => (
            <div key={k.id} className="flex flex-wrap items-center justify-between gap-2">
              <p className="min-w-40 flex-1">
                <span className="font-medium">{k.name}</span>
                <span className="sb-muted block">
                  {[k.meets, k.venue].filter(Boolean).join(" · ")}
                  {k.status === "ENROLLED"
                    ? " · joined"
                    : k.status === "WAITING"
                      ? " · on the waiting list"
                      : k.full
                        ? " · full"
                        : ""}
                </span>
              </p>
              <button
                type="button"
                disabled={busy}
                className="text-primary font-semibold underline"
                aria-label={`${k.status ? "Leave" : "Join"} ${k.name} for ${c.name}`}
                onClick={() =>
                  void act(k.status ? "leave" : "join", { studentId: c.studentId, clubId: k.id })
                }
              >
                {k.status ? "Leave" : k.full ? "Join waiting list" : "Join"}
              </button>
            </div>
          ))}
        </div>
      ))}
    </Section>
  );
}
