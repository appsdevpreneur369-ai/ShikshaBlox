"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import {
  dayText,
  options,
  Problem,
  RecordForm,
  rupees,
  useLoad,
  type FieldDef,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { ASSET_STATUS, type Asset, type AssetDetail, type Vendor } from "./types";

export function Assets() {
  const { data, error, reload } = useLoad<Asset[]>("inventory/assets");
  const { data: vendors } = useLoad<Vendor[]>("inventory/vendors");
  const [open, setOpen] = useState<string | "new" | null>(null);
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  if (open)
    return (
      <AssetView
        key={open}
        id={open === "new" ? null : open}
        vendors={vendors ?? []}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-3">
      <Btn variant="primary" onClick={() => setOpen("new")}>
        Register an asset
      </Btn>
      {data.length === 0 && <Empty>The register is empty.</Empty>}
      {data.map((a) => (
        <button
          key={a.id}
          type="button"
          className="block w-full text-left"
          onClick={() => setOpen(a.id)}
        >
          <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">
                {a.tag} · {a.name}
              </span>
              <span className="text-ink-muted block text-xs">
                {[a.location, a.custodian].filter(Boolean).join(" · ")}
                {a.serviceDue ? ` · maintenance due ${dayText(a.serviceDue)}` : ""}
              </span>
            </span>
            {a.dueSoon && <Badge tone="amber">Due soon</Badge>}
            <Badge tone={a.status === "IN_USE" ? "green" : "gray"}>{ASSET_STATUS[a.status]}</Badge>
          </Card>
        </button>
      ))}
    </div>
  );
}

function AssetView({
  id,
  vendors,
  onBack,
}: {
  id: string | null;
  vendors: Vendor[];
  onBack: () => void;
}) {
  const { data: d, error, setData } = useLoad<AssetDetail>(id ? `inventory/assets/${id}` : null);
  const { run } = useAction();
  if (id && !d) return error ? <Problem text={error} /> : <Loading />;
  const a = d?.asset;
  const fields: FieldDef[] = [
    { name: "tag", label: "Tag number", required: true, maxLength: 30 },
    { name: "name", label: "Name", required: true, maxLength: 120 },
    { name: "category", label: "Category", maxLength: 60 },
    { name: "location", label: "Location", maxLength: 80 },
    { name: "custodian", label: "In whose care", maxLength: 120 },
    {
      name: "vendorId",
      label: "Vendor",
      type: "select",
      options: vendors.map((v) => [v.id, v.name]),
    },
    { name: "purchasedOn", label: "Bought on", type: "date" },
    { name: "costPaise", label: "Cost (₹)", type: "money" },
    { name: "warrantyUntil", label: "Warranty until", type: "date" },
    {
      name: "status",
      label: "Status",
      type: "select",
      required: true,
      options: options(ASSET_STATUS),
    },
    { name: "serviceEveryDays", label: "Maintenance every (days)", type: "number" },
    { name: "serviceDue", label: "Next maintenance", type: "date" },
    { name: "note", label: "Note (needed when disposed)", type: "textarea", maxLength: 500 },
  ];
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← All assets
      </Btn>
      <RecordForm
        key={a ? `${a.id}-${a.serviceDue}` : "new"}
        title={a ? `${a.tag} · ${a.name} · ${rupees(a.costPaise)}` : "New asset"}
        submit="Save asset"
        initial={a ?? { status: "IN_USE" }}
        fields={fields}
        onSubmit={async (v) => {
          const r = await run(
            "asset",
            () =>
              sb<AssetDetail>(id ? `inventory/assets/${id}` : "inventory/assets", {
                method: id ? "PUT" : "POST",
                body: v,
              }),
            "Asset saved",
          );
          if (r) {
            if (id) setData(r);
            else onBack();
          }
        }}
      />
      {id && (
        <>
          <RecordForm
            title="Record maintenance"
            submit="Add record"
            fields={[
              { name: "doneOn", label: "Date (empty for today)", type: "date" },
              { name: "costPaise", label: "Cost (₹)", type: "money" },
              { name: "note", label: "What was done", required: true, wide: true },
            ]}
            onSubmit={async (v) => {
              const r = await run(
                "service",
                () => sb<AssetDetail>(`inventory/assets/${id}/service`, { body: v }),
                "Recorded",
              );
              if (r) setData(r);
              return r !== undefined;
            }}
          />
          {d?.services.map((s) => (
            <Card key={s.id} className="p-3 text-sm">
              <p className="font-medium">
                {dayText(s.doneOn)} · {rupees(s.costPaise)}
              </p>
              <p>{s.note}</p>
            </Card>
          ))}
        </>
      )}
    </div>
  );
}
