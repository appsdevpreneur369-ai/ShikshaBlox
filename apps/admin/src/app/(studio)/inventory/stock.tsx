"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, inputCls, Loading, useAction } from "@/components/kit";
import { Problem, RecordForm, timeText, useLoad, type FieldDef } from "@/components/forms";
import { sb } from "@/lib/studio";
import { MOVEMENT, type Item, type ItemDetail } from "./types";

const FIELDS: FieldDef[] = [
  { name: "code", label: "Code", required: true, maxLength: 30 },
  { name: "name", label: "Name", required: true, maxLength: 120 },
  { name: "category", label: "Category", maxLength: 60 },
  { name: "unit", label: "Unit (piece, ream, litre)", required: true, maxLength: 20 },
  { name: "reorderLevel", label: "Reorder when stock falls to", type: "number" },
];

export function Stock() {
  const { data: items, error, reload } = useLoad<Item[]>("inventory/items");
  const [open, setOpen] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const [q, setQ] = useState("");
  const { run } = useAction();
  if (!items) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <ItemView
        key={open}
        id={open}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  const low = items.filter((i) => i.low);
  const shown = items.filter((i) =>
    `${i.code} ${i.name} ${i.category ?? ""}`.toLowerCase().includes(q.toLowerCase()),
  );
  return (
    <div className="space-y-3">
      {low.length > 0 && (
        <Card className="p-3 text-sm font-medium text-amber-800">
          Reorder: {low.map((i) => `${i.name} (${i.inStock})`).join(", ")}
        </Card>
      )}
      {adding ? (
        <RecordForm
          title="New item"
          submit="Save item"
          fields={[...FIELDS, { name: "opening", label: "In stock now", type: "number" }]}
          onSubmit={async (v) => {
            const r = await run(
              "add",
              () => sb<ItemDetail>("inventory/items", { body: v }),
              "Item added",
            );
            if (r) {
              setAdding(false);
              reload();
            }
          }}
          onCancel={() => setAdding(false)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setAdding(true)}>
          Add an item
        </Btn>
      )}
      <input
        className={inputCls}
        type="search"
        aria-label="Find an item"
        placeholder="Find an item"
        value={q}
        onChange={(e) => setQ(e.target.value)}
      />
      {shown.length === 0 && <Empty>No items.</Empty>}
      {shown.map((i) => (
        <button
          key={i.id}
          type="button"
          className="block w-full text-left"
          onClick={() => setOpen(i.id)}
        >
          <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">{i.name}</span>
              <span className="text-ink-muted block text-xs">
                {i.code}
                {i.category ? ` · ${i.category}` : ""}
              </span>
            </span>
            {i.low && <Badge tone="amber">Low</Badge>}
            {!i.active && <Badge>Not in use</Badge>}
            <span className="font-semibold">
              {i.inStock} {i.unit}
            </span>
          </Card>
        </button>
      ))}
    </div>
  );
}

function ItemView({ id, onBack }: { id: string; onBack: () => void }) {
  const { data: d, error, setData } = useLoad<ItemDetail>(`inventory/items/${id}`);
  const [editing, setEditing] = useState(false);
  const { run } = useAction();
  if (!d) return error ? <Problem text={error} /> : <Loading />;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<ItemDetail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const i = d.item;
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← All items
      </Btn>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-xl font-semibold">
          {i.name}: {i.inStock} {i.unit}
        </h2>
        <Btn size="sm" onClick={() => setEditing(true)}>
          Change item
        </Btn>
      </div>
      {editing && (
        <RecordForm
          submit="Save item"
          initial={i}
          fields={[...FIELDS, { name: "active", label: "In use", type: "checkbox" }]}
          onSubmit={async (v) => {
            if (await send(`inventory/items/${id}`, "PUT", v, "Saved")) setEditing(false);
          }}
          onCancel={() => setEditing(false)}
        />
      )}
      <RecordForm
        title="Issue, return or correct"
        submit="Record"
        initial={{ kind: "ISSUE" }}
        fields={[
          {
            name: "kind",
            label: "What",
            type: "select",
            required: true,
            options: [
              ["ISSUE", "Issue from store"],
              ["RETURN", "Return to store"],
              ["ADJUST", "Correction after counting (+ or -)"],
            ],
          },
          { name: "quantity", label: "Quantity", type: "number", required: true },
          { name: "party", label: "To or from whom", maxLength: 120 },
          { name: "note", label: "Note", maxLength: 300 },
        ]}
        onSubmit={(v) => send(`inventory/items/${id}/movements`, "POST", v, "Recorded")}
      />
      <h3 className="font-semibold">Movements</h3>
      {d.movements.map((m) => (
        <Card key={m.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">{MOVEMENT[m.kind]}</span>
            <span className="text-ink-muted block text-xs">
              {timeText(m.at)}
              {m.party ? ` · ${m.party}` : ""}
              {m.reference ? ` · ${m.reference}` : ""}
              {m.note ? ` · ${m.note}` : ""}
              {m.by ? ` · by ${m.by}` : ""}
            </span>
          </span>
          <span className="font-semibold">
            {m.quantity > 0 ? "+" : ""}
            {m.quantity}
          </span>
        </Card>
      ))}
    </div>
  );
}
