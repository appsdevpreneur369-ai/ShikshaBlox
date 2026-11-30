"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";

type Watch = {
  id: string;
  name: string;
  phone?: string | null;
  reason: string;
  active: boolean;
  addedBy?: string | null;
};

export function WatchList() {
  const [rows, setRows] = useState<Watch[] | null>(null);
  const [f, setF] = useState({ name: "", phone: "", reason: "" });
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () => void run("watch", () => sb<Watch[]>("gate/watch-list")).then((r) => setRows(r ?? [])),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);
  const change = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Watch[]>(path, { method, body }), ok);
    if (r) setRows(r);
    return !!r;
  };
  if (!rows) return <Loading />;
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <p className="text-sm">
          The gate is stopped from letting in a visitor with the same mobile number or the same full
          name. Keep only what the school has a clear reason to record, and remove entries that no
          longer apply.
        </p>
        <div className="grid gap-3 sm:grid-cols-3">
          {(
            [
              ["name", "Full name"],
              ["phone", "Mobile number"],
              ["reason", "Reason"],
            ] as const
          ).map(([k, label]) => (
            <Field key={k} label={label}>
              <input
                className={inputCls}
                maxLength={k === "reason" ? 300 : 120}
                value={f[k]}
                onChange={(e) => setF({ ...f, [k]: e.target.value })}
              />
            </Field>
          ))}
        </div>
        <Btn
          variant="primary"
          busy={busy === "gate/watch-list"}
          disabled={!f.name.trim() || !f.reason.trim()}
          onClick={async () => {
            if (await change("gate/watch-list", "POST", f, "Added"))
              setF({ name: "", phone: "", reason: "" });
          }}
        >
          Add to watch list
        </Btn>
      </Card>
      {rows.length === 0 ? (
        <Empty>The watch list is empty.</Empty>
      ) : (
        <ul className="space-y-2">
          {rows.map((w) => (
            <li key={w.id}>
              <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
                <span className="min-w-44 flex-1">
                  <span className="font-semibold">{w.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {w.phone ? `${w.phone} · ` : ""}
                    {w.reason}
                    {w.addedBy ? ` · added by ${w.addedBy}` : ""}
                  </span>
                </span>
                {!w.active && <Badge>Paused</Badge>}
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`${w.active ? "Pause" : "Resume"} ${w.name}`}
                  onClick={() =>
                    void change(
                      `gate/watch-list/${w.id}`,
                      "PUT",
                      { ...w, active: !w.active },
                      "Saved",
                    )
                  }
                >
                  {w.active ? "Pause" : "Resume"}
                </Btn>
                <Btn
                  size="sm"
                  variant="danger"
                  aria-label={`Remove ${w.name}`}
                  onClick={() =>
                    void change(`gate/watch-list/${w.id}`, "DELETE", undefined, "Removed")
                  }
                >
                  Remove
                </Btn>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
