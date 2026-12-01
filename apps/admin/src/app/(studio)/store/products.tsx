"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { options, RecordForm, rupees } from "@/components/forms";
import { sb } from "@/lib/studio";
import { CATEGORY, type Catalogue, type Product, type Variant } from "./types";

export function Products({ c, onChange }: { c: Catalogue; onChange: (c: Catalogue) => void }) {
  const [product, setProduct] = useState<Product | "new" | null>(null);
  const [size, setSize] = useState<{ product: Product; variant?: Variant } | null>(null);
  const { run } = useAction();
  const send = async (path: string, method: string, body: unknown) => {
    const r = await run(path, () => sb<Catalogue>(path, { method, body }), "Saved");
    if (r) onChange(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-3">
      {product ? (
        <RecordForm
          key={product === "new" ? "new" : product.id}
          submit="Save product"
          initial={
            product === "new" ? { category: "UNIFORM", preorder: true, active: true } : product
          }
          fields={[
            { name: "name", label: "Name", required: true, maxLength: 100 },
            {
              name: "category",
              label: "Category",
              type: "select",
              required: true,
              options: options(CATEGORY),
            },
            { name: "description", label: "Description", type: "textarea", maxLength: 300 },
            { name: "preorder", label: "Parents can pre-order it", type: "checkbox" },
            { name: "active", label: "On sale", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              product === "new" ? "store/products" : `store/products/${product.id}`,
              product === "new" ? "POST" : "PUT",
              v,
            );
            if (ok) setProduct(null);
          }}
          onCancel={() => setProduct(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setProduct("new")}>
          Add a product
        </Btn>
      )}
      {c.products.map((p) => (
        <Card key={p.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="flex-1 font-semibold">
              {p.name} · {CATEGORY[p.category]}
              {p.active ? "" : " · not on sale"}
            </span>
            <Btn size="sm" aria-label={`Change ${p.name}`} onClick={() => setProduct(p)}>
              Change
            </Btn>
            <Btn
              size="sm"
              aria-label={`Add a size of ${p.name}`}
              onClick={() => setSize({ product: p })}
            >
              Add size
            </Btn>
          </p>
          {p.variants.map((v) => (
            <p key={v.id} className="flex flex-wrap items-center gap-2">
              <span className="flex-1">
                {v.label}: {rupees(v.pricePaise)} · {v.available} in stock · uses{" "}
                {v.parts.map((x) => `${x.quantity} ${x.item}`).join(", ")}
              </span>
              <Btn
                size="sm"
                aria-label={`Change ${p.name} ${v.label}`}
                onClick={() => setSize({ product: p, variant: v })}
              >
                Change
              </Btn>
            </p>
          ))}
          {size?.product.id === p.id && (
            <SizeForm
              key={size.variant?.id ?? "new"}
              items={c.items}
              variant={size.variant}
              onCancel={() => setSize(null)}
              onSave={async (body) => {
                const base = `store/products/${p.id}/sizes`;
                const ok = await send(
                  size.variant ? `${base}/${size.variant.id}` : base,
                  size.variant ? "PUT" : "POST",
                  body,
                );
                if (ok) setSize(null);
              }}
            />
          )}
        </Card>
      ))}
    </div>
  );
}

function SizeForm({
  items,
  variant,
  onSave,
  onCancel,
}: {
  items: Catalogue["items"];
  variant?: Variant;
  onSave: (body: unknown) => Promise<void>;
  onCancel: () => void;
}) {
  const [label, setLabel] = useState(variant?.label ?? "");
  const [price, setPrice] = useState(variant ? String(variant.pricePaise / 100) : "");
  const [active, setActive] = useState(variant?.active ?? true);
  const [parts, setParts] = useState(
    variant?.parts.map((p) => ({ itemId: p.itemId, quantity: String(p.quantity) })) ?? [
      { itemId: "", quantity: "1" },
    ],
  );
  return (
    <form
      className="space-y-2 rounded-xl border border-black/10 p-3"
      aria-label="Size or pack"
      onSubmit={(e) => {
        e.preventDefault();
        void onSave({
          label,
          pricePaise: Math.round(Number(price) * 100),
          active,
          parts: parts.map((p) => ({ itemId: p.itemId, quantity: Number(p.quantity) })),
        });
      }}
    >
      <div className="grid gap-2 sm:grid-cols-2">
        <Field label="Size or pack">
          <input
            className={inputCls}
            required
            maxLength={40}
            value={label}
            onChange={(e) => setLabel(e.target.value)}
          />
        </Field>
        <Field label="Price (₹)">
          <input
            className={inputCls}
            type="number"
            min={0.01}
            step="0.01"
            required
            value={price}
            onChange={(e) => setPrice(e.target.value)}
          />
        </Field>
      </div>
      {parts.map((p, i) => (
        <div key={i} className="grid gap-2 sm:grid-cols-[3fr_1fr]">
          <Field label={`Stock item ${i + 1}`}>
            <select
              className={inputCls}
              required
              value={p.itemId}
              onChange={(e) =>
                setParts(parts.map((x, n) => (n === i ? { ...x, itemId: e.target.value } : x)))
              }
            >
              <option value="">Choose…</option>
              {items.map((x) => (
                <option key={x.id} value={x.id}>
                  {x.name}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Quantity">
            <input
              className={inputCls}
              type="number"
              min={1}
              required
              value={p.quantity}
              onChange={(e) =>
                setParts(parts.map((x, n) => (n === i ? { ...x, quantity: e.target.value } : x)))
              }
            />
          </Field>
        </div>
      ))}
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          className="size-5"
          checked={active}
          onChange={(e) => setActive(e.target.checked)}
        />
        On sale
      </label>
      <div className="flex flex-wrap gap-2">
        <Btn onClick={() => setParts([...parts, { itemId: "", quantity: "1" }])}>
          Add another item to the pack
        </Btn>
        <Btn type="submit" variant="primary">
          Save size
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}
