"use client";

import { Field, inputCls } from "@/components/kit";
import { useLoad } from "@/components/forms";
import { PLAN_PRICES, defaultEnd, fromPaise, type Account, type Subscription } from "./types";

export type AccountValues = {
  legalName: string;
  address: string;
  stateCode: string;
  pincode: string;
  gstin: string;
  contactName: string;
  contactEmail: string;
  contactPhone: string;
  notes: string;
};

export const emptyAccount = (a?: Account | null): AccountValues => ({
  legalName: a?.legalName ?? "",
  address: a?.address ?? "",
  stateCode: a?.stateCode ?? "",
  pincode: a?.pincode ?? "",
  gstin: a?.gstin ?? "",
  contactName: a?.contactName ?? "",
  contactEmail: a?.contactEmail ?? "",
  contactPhone: a?.contactPhone ?? "",
  notes: a?.notes ?? "",
});

/** GST state codes, loaded once per screen. */
export function useStates() {
  return useLoad<Record<string, string>>("platform/billing/states").data ?? {};
}

export function StateSelect({
  value,
  onChange,
  states,
  id,
}: {
  value: string;
  onChange: (v: string) => void;
  states: Record<string, string>;
  id?: string;
}) {
  return (
    <select
      id={id}
      className={inputCls}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      required
    >
      <option value="">Choose…</option>
      {Object.entries(states)
        .sort((a, b) => a[1].localeCompare(b[1]))
        .map(([code, name]) => (
          <option key={code} value={code}>
            {name} ({code})
          </option>
        ))}
    </select>
  );
}

export function AccountFields({
  v,
  set,
  states,
}: {
  v: AccountValues;
  set: (patch: Partial<AccountValues>) => void;
  states: Record<string, string>;
}) {
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <Field
        label="Legal name (as on the invoice)"
        hint="The trust or society that runs the school, if it pays."
      >
        <input
          className={inputCls}
          value={v.legalName}
          onChange={(e) => set({ legalName: e.target.value })}
          required
          maxLength={200}
        />
      </Field>
      <Field label="Contact person">
        <input
          className={inputCls}
          value={v.contactName}
          onChange={(e) => set({ contactName: e.target.value })}
          required
          maxLength={120}
        />
      </Field>
      <div className="sm:col-span-2">
        <Field label="Billing address">
          <textarea
            className={inputCls}
            rows={2}
            value={v.address}
            onChange={(e) => set({ address: e.target.value })}
            required
            maxLength={500}
          />
        </Field>
      </div>
      <Field label="State" hint="Decides CGST + SGST (same state as us) or IGST.">
        <StateSelect value={v.stateCode} onChange={(s) => set({ stateCode: s })} states={states} />
      </Field>
      <Field label="PIN code">
        <input
          className={inputCls}
          value={v.pincode}
          onChange={(e) => set({ pincode: e.target.value })}
          inputMode="numeric"
          maxLength={6}
        />
      </Field>
      <Field
        label="School's GSTIN (if registered)"
        hint="Leave empty if the school has no GST registration."
      >
        <input
          className={`${inputCls} uppercase`}
          value={v.gstin}
          onChange={(e) => set({ gstin: e.target.value })}
          maxLength={15}
          autoCapitalize="characters"
        />
      </Field>
      <Field label="Contact email">
        <input
          type="email"
          className={inputCls}
          value={v.contactEmail}
          onChange={(e) => set({ contactEmail: e.target.value })}
          maxLength={200}
        />
      </Field>
      <Field label="Contact phone">
        <input
          type="tel"
          className={inputCls}
          value={v.contactPhone}
          onChange={(e) => set({ contactPhone: e.target.value })}
          maxLength={30}
        />
      </Field>
      <Field label="Notes (only we see these)">
        <input
          className={inputCls}
          value={v.notes}
          onChange={(e) => set({ notes: e.target.value })}
          maxLength={1000}
        />
      </Field>
    </div>
  );
}

export type TermValues = {
  planCode: string;
  billingCycle: "YEARLY" | "MONTHLY";
  startsOn: string;
  endsOn: string;
  listPrice: string;
  price: string;
  onboardingFee: string;
  discountNote: string;
  notes: string;
};

export const emptyTerm = (start: string, previous?: Subscription | null): TermValues => {
  const plan = previous?.planCode ?? "WEB_PRO";
  const cycle = previous?.billingCycle ?? "YEARLY";
  const p = PLAN_PRICES[plan];
  return {
    planCode: plan,
    billingCycle: cycle,
    startsOn: start,
    endsOn: defaultEnd(start, cycle),
    listPrice: previous ? fromPaise(previous.listPricePaise) : String(p?.yearly ?? 0),
    price: previous ? fromPaise(previous.listPricePaise) : String(p?.yearly ?? 0),
    onboardingFee: "0",
    discountNote: "",
    notes: "",
  };
};

export const termBody = (t: TermValues) => ({
  planCode: t.planCode,
  billingCycle: t.billingCycle,
  startsOn: t.startsOn,
  endsOn: t.endsOn || null,
  listPricePaise: Math.round(Number(t.listPrice || "0") * 100),
  pricePaise: Math.round(Number(t.price || "0") * 100),
  onboardingFeePaise: Math.round(Number(t.onboardingFee || "0") * 100),
  discountNote: t.discountNote,
  notes: t.notes,
});

export function TermFields({
  v,
  set,
  plans,
}: {
  v: TermValues;
  set: (patch: Partial<TermValues>) => void;
  plans: { code: string; name: string }[];
}) {
  const p = PLAN_PRICES[v.planCode];
  const suggest = (plan: string, cycle: "YEARLY" | "MONTHLY") => {
    const price = PLAN_PRICES[plan];
    const list = cycle === "MONTHLY" ? (price?.monthly ?? price?.yearly) : price?.yearly;
    return list === undefined ? {} : { listPrice: String(list), price: String(list) };
  };
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <Field label="Plan">
        <select
          className={inputCls}
          value={v.planCode}
          onChange={(e) =>
            set({ planCode: e.target.value, ...suggest(e.target.value, v.billingCycle) })
          }
        >
          {plans.map((pl) => (
            <option key={pl.code} value={pl.code}>
              {pl.name}
            </option>
          ))}
        </select>
      </Field>
      <Field label="Billed">
        <select
          className={inputCls}
          value={v.billingCycle}
          onChange={(e) => {
            const cycle = e.target.value as "YEARLY" | "MONTHLY";
            set({
              billingCycle: cycle,
              endsOn: defaultEnd(v.startsOn, "YEARLY"),
              ...suggest(v.planCode, cycle),
            });
          }}
        >
          <option value="YEARLY">Yearly</option>
          <option value="MONTHLY">Monthly</option>
        </select>
      </Field>
      <Field label="Start date">
        <input
          type="date"
          className={inputCls}
          value={v.startsOn}
          onChange={(e) =>
            set({ startsOn: e.target.value, endsOn: defaultEnd(e.target.value, "YEARLY") })
          }
          required
        />
      </Field>
      <Field label="End date" hint="The last day of the term. Defaults to one year less a day.">
        <input
          type="date"
          className={inputCls}
          value={v.endsOn}
          min={v.startsOn}
          onChange={(e) => set({ endsOn: e.target.value })}
          required
        />
      </Field>
      <Field
        label={`List price per ${v.billingCycle === "MONTHLY" ? "month" : "year"} (₹, excl. GST)`}
      >
        <input
          type="number"
          min={0}
          step="0.01"
          className={inputCls}
          value={v.listPrice}
          onChange={(e) => set({ listPrice: e.target.value })}
        />
      </Field>
      <Field
        label={`Price agreed per ${v.billingCycle === "MONTHLY" ? "month" : "year"} (₹, excl. GST)`}
        hint={
          p?.founding && v.billingCycle === "YEARLY" ? (
            <button
              type="button"
              className="text-primary underline"
              onClick={() =>
                set({ price: String(p.founding), discountNote: "Founding school offer, year 1" })
              }
            >
              Use founding price ₹{p.founding.toLocaleString("en-IN")}
            </button>
          ) : undefined
        }
      >
        <input
          type="number"
          min={0}
          step="0.01"
          className={inputCls}
          value={v.price}
          onChange={(e) => set({ price: e.target.value })}
          required
        />
      </Field>
      <Field
        label="One-time onboarding fee (₹, excl. GST)"
        hint="Added to the first invoice of this term."
      >
        <input
          type="number"
          min={0}
          step="0.01"
          className={inputCls}
          value={v.onboardingFee}
          onChange={(e) => set({ onboardingFee: e.target.value })}
        />
      </Field>
      <Field label="Discount note (shown on the invoice)">
        <input
          className={inputCls}
          value={v.discountNote}
          onChange={(e) => set({ discountNote: e.target.value })}
          maxLength={200}
        />
      </Field>
      <div className="sm:col-span-2">
        <Field label="Notes (only we see these)">
          <input
            className={inputCls}
            value={v.notes}
            onChange={(e) => set({ notes: e.target.value })}
            maxLength={1000}
          />
        </Field>
      </div>
    </div>
  );
}
