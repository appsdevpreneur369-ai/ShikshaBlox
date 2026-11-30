"use client";

import { useEffect, useState } from "react";
import { ArrowLeft, Plus } from "lucide-react";
import { Badge, Btn, Card, Empty, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { Profile } from "./profile";
import { StaffForm } from "./staff-form";
import { TYPE_LABEL, type Detail, type Overview, type Row } from "./types";

export function Directory({
  ov,
  openId,
  onOpen,
  onChanged,
}: {
  ov: Overview;
  openId: string | null;
  onOpen: (id: string | null) => void;
  onChanged: () => Promise<void>;
}) {
  const [q, setQ] = useState("");
  const [left, setLeft] = useState(false);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [adding, setAdding] = useState(false);
  const { run } = useAction();
  useEffect(() => {
    if (openId) return;
    const t = setTimeout(
      () =>
        void run("list", () =>
          sb<Row[]>(`hr/staff?q=${encodeURIComponent(q)}&includeExited=${String(left)}`),
        ).then((r) => setRows(r ?? [])),
      250,
    );
    return () => clearTimeout(t);
  }, [q, left, openId, adding, run]);

  if (openId)
    return (
      <div className="space-y-4">
        <Btn
          variant="ghost"
          size="sm"
          onClick={() => {
            onOpen(null);
            void onChanged();
          }}
        >
          <ArrowLeft className="size-4" aria-hidden /> All staff
        </Btn>
        <Profile key={openId} id={openId} ov={ov} onGone={() => onOpen(null)} />
      </div>
    );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <input
          aria-label="Find staff"
          className={`${inputCls} max-w-xs`}
          placeholder="Name, code or department"
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <label className="flex items-center gap-1.5 text-sm">
          <input type="checkbox" checked={left} onChange={(e) => setLeft(e.target.checked)} />
          Include people who left
        </label>
        {!adding && (
          <Btn variant="primary" onClick={() => setAdding(true)}>
            <Plus className="size-4" aria-hidden /> Add staff member
          </Btn>
        )}
      </div>
      {adding && (
        <StaffForm
          ov={ov}
          onCancel={() => setAdding(false)}
          onSaved={(d: Detail) => {
            setAdding(false);
            void onChanged();
            onOpen(d.id);
          }}
        />
      )}
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>No staff found.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((r) => (
            <li key={r.id}>
              <button
                type="button"
                onClick={() => onOpen(r.id)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left hover:bg-black/[0.02]"
              >
                <span>
                  <span className="block font-medium">{r.name}</span>
                  <span className="text-ink-muted text-xs">
                    {r.employeeCode}
                    {r.designation ? ` · ${r.designation}` : ""}
                    {r.department ? ` · ${r.department}` : ""}
                  </span>
                </span>
                <span className="flex flex-wrap items-center gap-1.5">
                  {r.status === "EXITED" && <Badge tone="gray">Left</Badge>}
                  {r.employmentType !== "PERMANENT" && (
                    <Badge tone="blue">{TYPE_LABEL[r.employmentType]}</Badge>
                  )}
                  {r.alerts > 0 && <Badge tone="amber">{r.alerts} to check</Badge>}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      <Card className="text-ink-muted text-xs">
        Staff records hold personal data. Only the HR office and school admins can open them.
      </Card>
    </div>
  );
}
