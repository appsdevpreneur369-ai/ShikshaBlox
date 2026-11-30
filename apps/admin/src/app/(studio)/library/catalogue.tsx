"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { toTitles } from "./csv";
import { TitleForm } from "./title-form";
import { TitleView } from "./title-view";
import { KIND_LABEL, type Detail, type Title } from "./types";

export function Catalogue({ onChanged }: { onChanged: () => Promise<void> }) {
  const [q, setQ] = useState("");
  const [rows, setRows] = useState<Title[] | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const [mode, setMode] = useState<"" | "add" | "import">("");
  const [imported, setImported] = useState<string | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows(
      (await run("titles", () =>
        sb<Title[]>(`library/titles?q=${encodeURIComponent(q.trim())}`),
      )) ?? [],
    );
  }, [q, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 300);
    return () => clearTimeout(t);
  }, [load]);
  const changed = async () => {
    await load();
    await onChanged();
  };

  if (open)
    return (
      <TitleView
        key={open}
        id={open}
        onClose={async () => {
          setOpen(null);
          await changed();
        }}
      />
    );
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <Field label="Search by title, author, subject, ISBN or accession number">
          <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
        </Field>
        <div className="flex flex-wrap gap-2">
          <Btn variant="primary" onClick={() => setMode(mode === "add" ? "" : "add")}>
            Add a title
          </Btn>
          <Btn onClick={() => setMode(mode === "import" ? "" : "import")}>Import a spreadsheet</Btn>
        </div>
        {mode === "add" && (
          <TitleForm
            busy={busy === "add"}
            withCopies
            saveLabel="Add to catalogue"
            onCancel={() => setMode("")}
            onSave={async (body) => {
              const d = await run("add", () => sb<Detail>("library/titles", { body }), "Added");
              if (d) {
                setMode("");
                setOpen(d.title.id);
              }
            }}
          />
        )}
        {mode === "import" && (
          <div className="space-y-2">
            <Field
              label="CSV file"
              hint="First line: title, authors, isbn, publisher, year, category, language, shelf, copies. Only title is required. Up to 500 rows."
            >
              <input
                className={inputCls}
                type="file"
                accept=".csv,text/csv"
                onChange={async (e) => {
                  const file = e.target.files?.[0];
                  if (!file) return;
                  const list = toTitles(await file.text());
                  e.target.value = "";
                  const r = await run("import", () =>
                    sb<{ titles: number; copies: number; errors: string[] }>("library/import", {
                      body: { rows: list },
                    }),
                  );
                  if (r) {
                    setImported(
                      `Added ${r.titles} titles and ${r.copies} copies.${r.errors.length ? ` Not added: ${r.errors.slice(0, 10).join(" · ")}` : ""}`,
                    );
                    await changed();
                  }
                }}
              />
            </Field>
            {imported && (
              <p role="status" className="text-sm font-medium">
                {imported}
              </p>
            )}
          </div>
        )}
      </Card>
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>No titles found.</Empty>
      ) : (
        <ul className="space-y-2">
          {rows.map((t) => (
            <li key={t.id}>
              <button type="button" className="w-full text-left" onClick={() => setOpen(t.id)}>
                <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm hover:ring-2 hover:ring-indigo-200">
                  <span className="min-w-44 flex-1">
                    <span className="font-semibold">{t.title}</span>
                    <span className="text-ink-muted block text-xs">
                      {[t.authors, t.category, t.shelf ? `shelf ${t.shelf}` : null]
                        .filter(Boolean)
                        .join(" · ")}
                    </span>
                  </span>
                  {t.kind === "ONLINE" ? (
                    <Badge>{KIND_LABEL.ONLINE}</Badge>
                  ) : (
                    <Badge tone={t.available ? "green" : "amber"}>
                      {t.available} of {t.copies} on the shelf
                    </Badge>
                  )}
                  {t.waiting > 0 && <Badge tone="amber">{t.waiting} waiting</Badge>}
                </Card>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
