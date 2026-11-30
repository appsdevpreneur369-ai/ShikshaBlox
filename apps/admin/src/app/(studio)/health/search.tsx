"use client";

import { useEffect, useState } from "react";
import { Badge, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import type { Pupil } from "./types";

export function Search({ label, onPick }: { label: string; onPick: (p: Pupil) => void }) {
  const [q, setQ] = useState("");
  const [found, setFound] = useState<Pupil[]>([]);
  const { run } = useAction();
  useEffect(() => {
    if (q.trim().length < 2) return;
    const t = setTimeout(
      () =>
        void run("search", () =>
          sb<Pupil[]>(`health/students?q=${encodeURIComponent(q.trim())}`),
        ).then((r) => setFound(r ?? [])),
      300,
    );
    return () => clearTimeout(t);
  }, [q, run]);
  return (
    <Card className="space-y-3">
      <Field label={label}>
        <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {q.trim().length >= 2 && (
        <ul className="divide-y divide-black/5 text-sm">
          {found.map((p) => (
            <li key={p.id}>
              <button
                type="button"
                className="flex w-full flex-wrap items-center justify-between gap-2 py-2.5 text-left hover:bg-black/[0.02]"
                onClick={() => {
                  setQ("");
                  onPick(p);
                }}
              >
                <span>
                  <span className="font-medium">{p.name}</span>{" "}
                  <span className="text-ink-muted">{p.classLabel}</span>
                </span>
                {p.flagged && <Badge tone="amber">Health alert</Badge>}
              </button>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
