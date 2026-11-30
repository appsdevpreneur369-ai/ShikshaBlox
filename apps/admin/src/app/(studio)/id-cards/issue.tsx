"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, vendorCsv, type Batch, type Person, type Sheet } from "./types";

/* eslint-disable @next/next/no-img-element */

/** Splits a large selection so that no single upload is too big for the server. */
function inParts(files: File[]) {
  const parts: File[][] = [[]];
  let size = 0;
  for (const f of files) {
    const last = parts[parts.length - 1]!;
    if (last.length && (last.length >= 20 || size + f.size > 20 * 1024 * 1024)) {
      parts.push([f]);
      size = f.size;
    } else {
      last.push(f);
      size += f.size;
    }
  }
  return parts;
}

export function Issue() {
  const [groups, setGroups] = useState<{ id: string; label: string }[]>([]);
  const [group, setGroup] = useState("");
  const [people, setPeople] = useState<Person[] | null>(null);
  const [chosen, setChosen] = useState<string[]>([]);
  const [label, setLabel] = useState("");
  const [bare, setBare] = useState(false);
  const [batches, setBatches] = useState<Batch[]>([]);
  const [report, setReport] = useState<string | null>(null);
  const { busy, run } = useAction();
  const staff = group === "STAFF";
  const type = staff ? "STAFF" : "STUDENT";

  const loadBatches = useCallback(async () => {
    setBatches((await run("batches", () => sb<Batch[]>("id-cards/batches"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => {
      void run("groups", () => sb<{ id: string; label: string }[]>("id-cards/groups")).then((g) =>
        setGroups(g ?? []),
      );
      void loadBatches();
    }, 0);
    return () => clearTimeout(t);
  }, [run, loadBatches]);
  const load = useCallback(async () => {
    if (!group) return;
    const path = staff
      ? "id-cards/roster?type=STAFF"
      : `id-cards/roster?type=STUDENT&sectionId=${group}`;
    setPeople((await run("roster", () => sb<Person[]>(path))) ?? []);
  }, [group, staff, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  const without = (people ?? []).filter((p) => !p.cardId);
  const upload = async (person: Person, file: File) => {
    const form = new FormData();
    form.set("photo", file);
    const r = await run(
      person.id,
      () => sb(`id-cards/photos/${type}/${person.id}`, { method: "POST", form }),
      "Photograph saved",
    );
    if (r !== undefined) await load();
  };
  const download = async (b: Batch) => {
    const sheet = await run(b.id, () => sb<Sheet>(`id-cards/batches/${b.id}`));
    if (!sheet) return;
    const url = URL.createObjectURL(
      new Blob(["﻿", vendorCsv(sheet.cards)], { type: "text/csv;charset=utf-8" }),
    );
    const a = document.createElement("a");
    a.href = url;
    a.download = `id-cards-${b.createdAt.slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="space-y-5">
      <Card className="space-y-3">
        <Field label="Whose cards?">
          <select
            className={inputCls}
            value={group}
            onChange={(e) => {
              setGroup(e.target.value);
              setPeople(null);
              setChosen([]);
              setReport(null);
              const name = e.target.selectedOptions[0]?.text ?? "";
              setLabel(e.target.value ? `${name} ID cards` : "");
            }}
          >
            <option value="">Choose a class or staff…</option>
            <option value="STAFF">Staff</option>
            {groups.map((g) => (
              <option key={g.id} value={g.id}>
                {g.label}
              </option>
            ))}
          </select>
        </Field>
        {group && (
          <Field
            label="Upload many photographs"
            hint={`Name each file with the ${staff ? "employee code" : "admission number"} (use - for /). JPG or PNG, up to 5 MB each.`}
          >
            <input
              className={inputCls}
              type="file"
              accept="image/jpeg,image/png"
              multiple
              onChange={async (e) => {
                const files = [...(e.target.files ?? [])];
                e.target.value = "";
                if (!files.length) return;
                const r = await run("bulk", async () => {
                  const total = { saved: 0, problems: [] as string[] };
                  for (const group of inParts(files)) {
                    const form = new FormData();
                    group.forEach((f) => form.append("photos", f));
                    const part = await sb<typeof total>(`id-cards/photos/${type}`, {
                      method: "POST",
                      form,
                    });
                    total.saved += part.saved;
                    total.problems.push(...part.problems);
                  }
                  return total;
                });
                if (r) {
                  setReport(
                    `Saved ${r.saved} photographs.${r.problems.length ? ` Not saved: ${r.problems.join(" · ")}` : ""}`,
                  );
                  await load();
                }
              }}
            />
          </Field>
        )}
        {report && (
          <p role="status" className="text-sm font-medium">
            {report}
          </p>
        )}
      </Card>

      {group &&
        (!people ? (
          <Loading />
        ) : people.length === 0 ? (
          <Empty>Nobody is in this group.</Empty>
        ) : (
          <Card className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="font-semibold">
                {people.length - without.length} of {people.length} hold a card
              </h2>
              {without.length > 0 && (
                <Btn
                  size="sm"
                  onClick={() =>
                    setChosen(chosen.length === without.length ? [] : without.map((p) => p.id))
                  }
                >
                  {chosen.length === without.length ? "Clear choice" : "Choose all without a card"}
                </Btn>
              )}
            </div>
            <ul className="divide-y divide-black/5">
              {people.map((p) => (
                <li key={p.id} className="flex flex-wrap items-center gap-3 py-2.5 text-sm">
                  <input
                    type="checkbox"
                    className="size-5"
                    aria-label={`Choose ${p.name}`}
                    disabled={!!p.cardId}
                    checked={chosen.includes(p.id)}
                    onChange={(e) =>
                      setChosen(
                        e.target.checked ? [...chosen, p.id] : chosen.filter((x) => x !== p.id),
                      )
                    }
                  />
                  {p.photoUrl ? (
                    <img src={p.photoUrl} alt="" className="h-12 w-10 rounded object-cover" />
                  ) : (
                    <span className="flex h-12 w-10 items-center justify-center rounded bg-black/5 text-[10px]">
                      none
                    </span>
                  )}
                  <span className="min-w-32 flex-1">
                    <span className="font-medium">{p.name}</span>
                    <span className="text-ink-muted block text-xs">{p.number}</span>
                  </span>
                  {p.cardId ? (
                    <a
                      href={`/print/id-cards?card=${p.cardId}`}
                      target="_blank"
                      rel="noreferrer"
                      aria-label={`Print card of ${p.name}`}
                      className="text-primary text-xs font-semibold underline"
                    >
                      {p.serial}
                    </a>
                  ) : p.cardStatus === "BLOCKED" ? (
                    <Badge tone="red">Card blocked</Badge>
                  ) : (
                    <Badge>No card</Badge>
                  )}
                  <label className="text-primary cursor-pointer text-xs font-semibold underline">
                    {p.photoUrl ? "Change photo" : "Add photo"}
                    <input
                      type="file"
                      accept="image/jpeg,image/png"
                      capture="environment"
                      className="sr-only"
                      aria-label={`Photograph of ${p.name}`}
                      onChange={(e) => {
                        const f = e.target.files?.[0];
                        e.target.value = "";
                        if (f) void upload(p, f);
                      }}
                    />
                  </label>
                </li>
              ))}
            </ul>
            {without.length > 0 && (
              <div className="space-y-2">
                <Field label="Name of this print batch">
                  <input
                    className={inputCls}
                    maxLength={120}
                    value={label}
                    onChange={(e) => setLabel(e.target.value)}
                  />
                </Field>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="size-5"
                    checked={bare}
                    onChange={(e) => setBare(e.target.checked)}
                  />
                  Also issue cards to people without a photograph
                </label>
                <Btn
                  variant="primary"
                  busy={busy === "issue"}
                  disabled={!chosen.length || !label.trim()}
                  onClick={async () => {
                    const r = await run("issue", () =>
                      sb<{ issued: number; skipped: string[] }>("id-cards/batches", {
                        body: {
                          holderType: type,
                          holderIds: chosen,
                          label,
                          withoutPhoto: bare,
                        },
                      }),
                    );
                    if (r) {
                      setReport(
                        `Issued ${r.issued} cards.${r.skipped.length ? ` Skipped: ${r.skipped.join(" · ")}` : ""}`,
                      );
                      setChosen([]);
                      await load();
                      await loadBatches();
                    }
                  }}
                >
                  Issue {chosen.length || ""} cards
                </Btn>
              </div>
            )}
          </Card>
        ))}

      <section aria-labelledby="bat" className="space-y-2">
        <h2 id="bat" className="text-lg font-semibold">
          Print batches
        </h2>
        {batches.length === 0 ? (
          <Empty>No cards have been issued yet.</Empty>
        ) : (
          <ul className="space-y-2">
            {batches.map((b) => (
              <li key={b.id}>
                <Card className="flex flex-wrap items-center justify-between gap-2 p-4 text-sm">
                  <span className="min-w-40 flex-1">
                    <span className="font-medium">{b.label}</span>
                    <span className="text-ink-muted block text-xs">
                      {day(b.createdAt.slice(0, 10))} · {b.cards} {b.cards === 1 ? "card" : "cards"}
                    </span>
                  </span>
                  <a
                    href={`/print/id-cards?batch=${b.id}`}
                    target="_blank"
                    rel="noreferrer"
                    aria-label={`Print ${b.label}`}
                    className="text-primary font-semibold underline"
                  >
                    Print
                  </a>
                  <Btn
                    size="sm"
                    busy={busy === b.id}
                    aria-label={`Spreadsheet of ${b.label}`}
                    onClick={() => void download(b)}
                  >
                    Spreadsheet for a printer
                  </Btn>
                </Card>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
