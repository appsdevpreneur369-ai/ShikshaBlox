"use client";

import { useState, type FormEvent } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { StateSelect, useStates } from "./fields";
import type { Seller } from "./types";

/** Our own details as they appear on every tax invoice. */
export function SellerForm({ seller, onSaved }: { seller: Seller; onSaved: (s: Seller) => void }) {
  const states = useStates();
  const { busy, run } = useAction();
  const [v, setV] = useState({
    legalName: seller.legalName ?? "",
    tradeName: seller.tradeName ?? "",
    gstin: seller.gstin ?? "",
    pan: seller.pan ?? "",
    stateCode: seller.stateCode ?? "",
    address: seller.address ?? "",
    email: seller.email ?? "",
    phone: seller.phone ?? "",
    sacCode: seller.sacCode ?? "",
    gstRate: String(seller.gstRateBp / 100),
    invoicePrefix: seller.invoicePrefix,
    paymentTerms: seller.paymentTerms ?? "",
    bankDetails: seller.bankDetails ?? "",
  });
  const set = (patch: Partial<typeof v>) => setV({ ...v, ...patch });
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const s = await run(
      "save",
      () =>
        sb<Seller>("platform/billing/seller", {
          method: "PUT",
          body: { ...v, gstRateBp: Math.round(Number(v.gstRate || "0") * 100) },
        }),
      "Invoice details saved.",
    );
    if (s) onSaved(s);
  };
  return (
    <Card>
      <form onSubmit={submit} className="space-y-4" aria-label="Our invoice details">
        <p className="text-ink-muted text-sm">
          These appear as the supplier on every tax invoice. Invoices already issued keep the
          details they were issued with.
        </p>
        {seller.missing.length > 0 && (
          <p role="status" className="rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
            Needed before the first invoice: {seller.missing.join(", ")}.
          </p>
        )}
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Legal name (as registered for GST)">
            <input
              className={inputCls}
              value={v.legalName}
              onChange={(e) => set({ legalName: e.target.value })}
              maxLength={200}
            />
          </Field>
          <Field label="Trade name (optional)">
            <input
              className={inputCls}
              value={v.tradeName}
              onChange={(e) => set({ tradeName: e.target.value })}
              maxLength={200}
            />
          </Field>
          <Field label="GSTIN">
            <input
              className={`${inputCls} uppercase`}
              value={v.gstin}
              onChange={(e) => set({ gstin: e.target.value })}
              maxLength={15}
            />
          </Field>
          <Field label="PAN (optional)">
            <input
              className={`${inputCls} uppercase`}
              value={v.pan}
              onChange={(e) => set({ pan: e.target.value })}
              maxLength={10}
            />
          </Field>
          <Field label="Registered state">
            <StateSelect
              value={v.stateCode}
              onChange={(s) => set({ stateCode: s })}
              states={states}
            />
          </Field>
          <Field
            label="SAC code"
            hint="Confirm with your CA (e.g. 998314 or 998315 for software services)."
          >
            <input
              className={inputCls}
              value={v.sacCode}
              onChange={(e) => set({ sacCode: e.target.value })}
              inputMode="numeric"
              maxLength={8}
            />
          </Field>
          <div className="sm:col-span-2">
            <Field label="Registered address">
              <textarea
                className={inputCls}
                rows={2}
                value={v.address}
                onChange={(e) => set({ address: e.target.value })}
                maxLength={500}
              />
            </Field>
          </div>
          <Field label="Email on invoices">
            <input
              type="email"
              className={inputCls}
              value={v.email}
              onChange={(e) => set({ email: e.target.value })}
              maxLength={200}
            />
          </Field>
          <Field label="Phone on invoices">
            <input
              type="tel"
              className={inputCls}
              value={v.phone}
              onChange={(e) => set({ phone: e.target.value })}
              maxLength={30}
            />
          </Field>
          <Field label="GST rate (%)">
            <input
              type="number"
              min={0}
              max={28}
              step="0.01"
              className={inputCls}
              value={v.gstRate}
              onChange={(e) => set({ gstRate: e.target.value })}
            />
          </Field>
          <Field
            label="Invoice number prefix"
            hint="Up to 5 letters or digits: SB gives SB/26-27/0001."
          >
            <input
              className={`${inputCls} uppercase`}
              value={v.invoicePrefix}
              onChange={(e) => set({ invoicePrefix: e.target.value.toUpperCase() })}
              maxLength={5}
            />
          </Field>
          <div className="sm:col-span-2">
            <Field label="Bank details for payment (printed on invoices)">
              <textarea
                className={inputCls}
                rows={3}
                value={v.bankDetails}
                onChange={(e) => set({ bankDetails: e.target.value })}
                maxLength={500}
              />
            </Field>
          </div>
          <div className="sm:col-span-2">
            <Field label="Payment terms (printed on invoices)">
              <input
                className={inputCls}
                value={v.paymentTerms}
                onChange={(e) => set({ paymentTerms: e.target.value })}
                maxLength={500}
              />
            </Field>
          </div>
        </div>
        <Btn type="submit" variant="primary" busy={busy === "save"}>
          Save
        </Btn>
      </form>
    </Card>
  );
}
