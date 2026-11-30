"use client";

import { useEffect, useState } from "react";
import { Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { Scorecards } from "./interview-panel";
import { KIND_LABEL, when, type Interview } from "./types";

export function Interviews({ onOpen }: { onOpen: (applicationId: string) => void }) {
  const [rows, setRows] = useState<Interview[] | null>(null);
  const { run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("list", () => sb<Interview[]>("recruitment/interviews")).then((r) =>
          setRows(r ?? []),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  if (!rows) return <Loading />;
  if (rows.length === 0) return <Empty>No interviews in the last month or coming up.</Empty>;
  return (
    <ul className="space-y-3">
      {rows.map((i) => (
        <li key={i.id}>
          <Card className="space-y-2">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div className="text-sm">
                <p className="font-semibold">{i.applicant}</p>
                <p className="text-ink-muted text-xs">
                  {i.vacancy} · {when(i.startsAt)} · {KIND_LABEL[i.kind]}
                  {i.place ? ` · ${i.place}` : ""}
                </p>
              </div>
              <Btn
                size="sm"
                aria-label={`Open ${i.applicant}`}
                onClick={() => onOpen(i.applicationId)}
              >
                Open
              </Btn>
            </div>
            <Scorecards interview={i} />
          </Card>
        </li>
      ))}
    </ul>
  );
}
