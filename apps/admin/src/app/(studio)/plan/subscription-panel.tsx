"use client";

import { Printer } from "lucide-react";
import { Badge } from "@/components/kit";
import { rupees, useLoad } from "@/components/forms";
import { STATE_LABEL, STATE_TONE, day, type Invoice, type Subscription } from "../billing/types";

type MyBilling = { subscriptions: Subscription[]; invoices: Invoice[] };

/** The school's own terms and our invoices to it (school administrators). */
export function SubscriptionPanel() {
  const { data } = useLoad<MyBilling>("billing");
  if (!data || (data.subscriptions.length === 0 && data.invoices.length === 0)) return null;
  const terms = data.subscriptions
    .filter((s) => s.status === "ACTIVE")
    .sort((a, b) => a.startsOn.localeCompare(b.startsOn));
  return (
    <section
      aria-labelledby="subscription-heading"
      className="rounded-2xl bg-white p-6 shadow-sm ring-1 ring-black/5"
    >
      <h2 id="subscription-heading" className="text-lg font-semibold">
        Subscription
      </h2>
      <ul className="mt-3 space-y-2 text-sm">
        {terms.map((s) => (
          <li key={s.id}>
            <span className="font-medium">{s.planName}</span>: {day(s.startsOn)} to {day(s.endsOn)}{" "}
            <Badge tone={STATE_TONE[s.state]}>{STATE_LABEL[s.state]}</Badge>
            {(s.state === "ACTIVE" || s.state === "ENDING_SOON") && (
              <span className="text-ink-muted"> · {s.daysLeft} days left</span>
            )}
            {s.state === "GRACE" && (
              <span className="text-red-700">
                {" "}
                · Renew within {15 + s.daysLeft} days to keep this plan.
              </span>
            )}
          </li>
        ))}
      </ul>
      {data.invoices.length > 0 && (
        <>
          <h3 className="mt-5 font-semibold">Invoices</h3>
          <ul className="mt-2 divide-y divide-black/5 text-sm">
            {data.invoices.map((inv) => (
              <li key={inv.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                <span>
                  {inv.invoiceNo} · {day(inv.issuedOn)} · {rupees(inv.totalPaise)}{" "}
                  {inv.status === "CANCELLED" ? (
                    <Badge tone="gray">Cancelled</Badge>
                  ) : inv.balancePaise === 0 ? (
                    <Badge tone="green">Paid</Badge>
                  ) : (
                    <Badge tone="amber">{rupees(inv.balancePaise)} due</Badge>
                  )}
                </span>
                <a
                  href={`/print/tax-invoice?id=${inv.id}`}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 underline"
                >
                  <Printer className="size-3.5" aria-hidden /> Download
                </a>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
