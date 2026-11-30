"use client";

import { useEffect, useState } from "react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { TitleForm } from "./title-form";
import { KIND_LABEL, STATE_LABEL, day, toPaise, type Detail } from "./types";

export function TitleView({ id, onClose }: { id: string; onClose: () => Promise<void> }) {
  const [d, setD] = useState<Detail | null>(null);
  const [editing, setEditing] = useState(false);
  const [more, setMore] = useState({ count: "1", price: "" });
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () => void run("title", () => sb<Detail>(`library/titles/${id}`)).then((x) => x && setD(x)),
      0,
    );
    return () => clearTimeout(t);
  }, [id, run]);
  if (!d) return <Loading />;
  const t = d.title;
  const online = t.kind === "ONLINE";
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div>
            <h2 className="text-xl font-bold">{t.title}</h2>
            <p className="text-ink-muted text-sm">
              {[
                KIND_LABEL[t.kind],
                t.authors,
                t.publisher,
                t.publishedYear,
                t.isbn ? `ISBN ${t.isbn}` : null,
                t.category,
                t.shelf ? `shelf ${t.shelf}` : null,
              ]
                .filter(Boolean)
                .join(" · ")}
            </p>
            {t.resourceUrl && (
              <a
                className="text-primary text-sm font-semibold underline"
                href={t.resourceUrl}
                target="_blank"
                rel="noreferrer"
              >
                Open the resource
              </a>
            )}
          </div>
          <Btn size="sm" variant="ghost" onClick={() => void onClose()}>
            Back to the catalogue
          </Btn>
        </div>
        {editing ? (
          <TitleForm
            title={t}
            busy={busy === "save"}
            saveLabel="Save"
            onCancel={() => setEditing(false)}
            onSave={async (body) => {
              const x = await run(
                "save",
                () => sb<Detail>(`library/titles/${id}`, { method: "PUT", body }),
                "Saved",
              );
              if (x) {
                setD(x);
                setEditing(false);
              }
            }}
          />
        ) : (
          <div className="flex flex-wrap gap-2">
            <Btn size="sm" onClick={() => setEditing(true)}>
              Change details
            </Btn>
            {!online && d.copies.length > 0 && (
              <a
                href={`/print/library-labels?title=${id}`}
                target="_blank"
                rel="noreferrer"
                className="text-primary self-center text-sm font-semibold underline"
              >
                Print labels
              </a>
            )}
            <Btn
              size="sm"
              variant="ghost"
              onClick={async () => {
                const x = await run(
                  "delete",
                  () => sb(`library/titles/${id}`, { method: "DELETE" }),
                  "Removed",
                );
                if (x !== undefined) await onClose();
              }}
            >
              Remove title
            </Btn>
          </div>
        )}
      </Card>

      {!online && (
        <Card className="space-y-3">
          <h3 className="font-semibold">Copies</h3>
          <ul className="space-y-2">
            {d.copies.map((c) => (
              <li
                key={c.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-black/[0.03] p-3 text-sm"
              >
                <span className="min-w-36 flex-1">
                  <span className="font-medium">{c.accessionNo}</span>
                  <span className="text-ink-muted block text-xs">
                    {c.borrower
                      ? `${c.borrower}, due ${c.dueOn ? day(c.dueOn) : ""}`
                      : STATE_LABEL[c.state]}
                  </span>
                </span>
                <Badge
                  tone={c.state === "AVAILABLE" ? "green" : c.state === "OUT" ? "amber" : "gray"}
                >
                  {STATE_LABEL[c.state]}
                </Badge>
                {c.state !== "OUT" && (
                  <select
                    aria-label={`Condition of ${c.accessionNo}`}
                    className={`${inputCls} w-auto!`}
                    value={c.condition}
                    onChange={async (e) => {
                      const x = await run(
                        c.id,
                        () =>
                          sb<Detail>(`library/copies/${c.id}`, {
                            method: "PUT",
                            body: { condition: e.target.value },
                          }),
                        "Saved",
                      );
                      if (x) setD(x);
                    }}
                  >
                    {(["GOOD", "DAMAGED", "LOST", "WITHDRAWN"] as const).map((k) => (
                      <option key={k} value={k}>
                        {k === "GOOD" ? "Good" : STATE_LABEL[k]}
                      </option>
                    ))}
                  </select>
                )}
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap items-end gap-3">
            <Field label="More copies">
              <input
                className={inputCls}
                type="number"
                min={1}
                max={200}
                value={more.count}
                onChange={(e) => setMore({ ...more, count: e.target.value })}
              />
            </Field>
            <Field label="Price each (₹)">
              <input
                className={inputCls}
                type="number"
                min={0}
                value={more.price}
                onChange={(e) => setMore({ ...more, price: e.target.value })}
              />
            </Field>
            <Btn
              size="sm"
              busy={busy === "copies"}
              onClick={async () => {
                const x = await run(
                  "copies",
                  () =>
                    sb<Detail>(`library/titles/${id}/copies`, {
                      body: {
                        count: Number(more.count),
                        pricePaise: more.price ? toPaise(more.price) : null,
                      },
                    }),
                  "Copies added",
                );
                if (x) setD(x);
              }}
            >
              Add copies
            </Btn>
          </div>
        </Card>
      )}

      {d.reservations.length > 0 && (
        <Card className="space-y-2">
          <h3 className="font-semibold">Reservations, in order</h3>
          <ol className="list-decimal pl-5 text-sm">
            {d.reservations.map((r) => (
              <li key={r.id}>
                {r.borrower} ·{" "}
                {r.status === "READY" && r.readyUntil
                  ? `held until ${day(r.readyUntil)}`
                  : "waiting"}
              </li>
            ))}
          </ol>
        </Card>
      )}
    </div>
  );
}
