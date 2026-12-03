"use client";

import { useState } from "react";
import { Printer } from "lucide-react";
import { Badge, Btn, Card, Empty, Loading, PageHeader } from "@/components/kit";
import { Problem, Tabs, Tiles, rupees, useLoad } from "@/components/forms";
import { OnboardForm } from "./onboard-form";
import { SchoolView } from "./school-view";
import { SellerForm } from "./seller-form";
import { STATE_LABEL, STATE_TONE, day, type Invoice, type School, type Seller } from "./types";

type View =
  { kind: "list" } | { kind: "onboard"; presetId?: string } | { kind: "school"; id: string };
type Tab = "schools" | "invoices" | "seller";

export function BillingPage() {
  const [view, setView] = useState<View>({ kind: "list" });
  const [tab, setTab] = useState<Tab>("schools");
  const schools = useLoad<School[]>("platform/billing/schools");
  const plans = useLoad<{ code: string; name: string }[]>("platform/plans").data ?? [];
  const seller = useLoad<Seller>("platform/billing/seller");

  if (view.kind === "onboard") {
    if (!schools.data) return <Loading />;
    return (
      <div>
        <PageHeader
          title="Onboard a school"
          subtitle="Billing details, plan, start and end date in one step."
        />
        <OnboardForm
          schools={schools.data}
          plans={plans}
          presetId={view.presetId}
          onDone={(id) => {
            schools.reload();
            setView({ kind: "school", id });
          }}
          onCancel={() => setView({ kind: "list" })}
        />
      </div>
    );
  }
  if (view.kind === "school") {
    return (
      <SchoolView
        id={view.id}
        plans={plans}
        seller={seller.data}
        onBack={() => {
          schools.reload();
          setView({ kind: "list" });
        }}
      />
    );
  }

  return (
    <div>
      <PageHeader
        title="Schools & billing"
        subtitle="Our customers: plans, terms, GST invoices and payments."
        actions={
          <Btn variant="primary" onClick={() => setView({ kind: "onboard" })}>
            Onboard a school
          </Btn>
        }
      />
      {seller.data && seller.data.missing.length > 0 && (
        <p role="status" className="mb-4 rounded-xl bg-amber-50 p-3 text-sm text-amber-900">
          Invoices can be issued once our invoice details are filled in (missing:{" "}
          {seller.data.missing.join(", ")}).{" "}
          <button type="button" className="underline" onClick={() => setTab("seller")}>
            Fill them in
          </button>
        </p>
      )}
      <Tabs
        tabs={[
          ["schools", "Schools"],
          ["invoices", "Invoices"],
          ["seller", "Our invoice details"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "schools" ? (
        schools.data ? (
          <SchoolList
            schools={schools.data}
            plans={plans}
            open={(id) => setView({ kind: "school", id })}
            onboard={(id) => setView({ kind: "onboard", presetId: id })}
          />
        ) : schools.error ? (
          <Problem text={schools.error} />
        ) : (
          <Loading />
        )
      ) : tab === "invoices" ? (
        <AllInvoices schools={schools.data ?? []} open={(id) => setView({ kind: "school", id })} />
      ) : seller.data ? (
        <SellerForm seller={seller.data} onSaved={(s) => seller.setData(s)} />
      ) : (
        <Loading />
      )}
    </div>
  );
}

function SchoolList({
  schools,
  plans,
  open,
  onboard,
}: {
  schools: School[];
  plans: { code: string; name: string }[];
  open: (id: string) => void;
  onboard: (id: string) => void;
}) {
  const planName = (c?: string | null) => plans.find((p) => p.code === c)?.name ?? c ?? "—";
  const attention = schools.filter(
    (s) => s.current && ["ENDING_SOON", "GRACE"].includes(s.current.state) && !s.next,
  ).length;
  return (
    <div className="space-y-4">
      <Tiles
        items={[
          ["Schools", schools.length],
          [
            "With a running term",
            schools.filter((s) => s.current && s.current.state !== "ENDED").length,
          ],
          ["Renewal due", attention],
          ["Unpaid", rupees(schools.reduce((a, s) => a + s.outstandingPaise, 0))],
        ]}
      />
      <Card className="p-0!">
        <ul className="divide-y divide-black/5" aria-label="Schools">
          {schools.map((s) => (
            <li
              key={s.organizationId}
              className="grid gap-3 p-4 text-sm sm:grid-cols-[1.3fr_0.8fr_1.4fr_0.6fr_auto] sm:items-center"
            >
              <div>
                <p className="font-medium">{s.name}</p>
                <p className="text-ink-muted text-xs">{s.slug}</p>
              </div>
              <p>
                <span className="text-ink-muted sm:hidden">Plan now: </span>
                {planName(s.plan)}
              </p>
              <div>
                {s.current ? (
                  <>
                    <p>
                      {day(s.current.startsOn)} to {day(s.current.endsOn)}{" "}
                      <Badge tone={STATE_TONE[s.current.state]}>
                        {STATE_LABEL[s.current.state]}
                      </Badge>
                    </p>
                    {s.next && (
                      <p className="text-ink-muted text-xs">
                        Then {s.next.planName} from {day(s.next.startsOn)}
                      </p>
                    )}
                  </>
                ) : s.next ? (
                  <p>
                    {s.next.planName} from {day(s.next.startsOn)}
                  </p>
                ) : (
                  <span className="text-ink-muted">No term recorded</span>
                )}
              </div>
              <p className="tabular-nums">
                <span className="text-ink-muted sm:hidden">Unpaid: </span>
                {s.outstandingPaise ? rupees(s.outstandingPaise) : "—"}
              </p>
              <div className="flex gap-2 sm:justify-end">
                {!s.hasAccount && (
                  <Btn size="sm" variant="primary" onClick={() => onboard(s.organizationId)}>
                    Onboard
                  </Btn>
                )}
                <Btn size="sm" onClick={() => open(s.organizationId)}>
                  Open
                </Btn>
              </div>
            </li>
          ))}
        </ul>
      </Card>
    </div>
  );
}

function AllInvoices({ schools, open }: { schools: School[]; open: (id: string) => void }) {
  const { data, error } = useLoad<Invoice[]>("platform/billing/invoices");
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  if (data.length === 0) return <Empty>No invoices yet.</Empty>;
  const name = (id: string) => schools.find((s) => s.organizationId === id)?.name ?? "";
  return (
    <Card className="p-0!">
      <ul className="divide-y divide-black/5" aria-label="Invoices">
        {data.map((inv) => (
          <li
            key={inv.id}
            className="flex flex-wrap items-center justify-between gap-3 p-4 text-sm"
          >
            <div className="min-w-0">
              <p className="font-medium">
                {inv.invoiceNo} · {day(inv.issuedOn)}
              </p>
              <button
                type="button"
                className="text-ink-muted text-left underline"
                onClick={() => open(inv.organizationId)}
              >
                {name(inv.organizationId) || String(inv.buyer.legalName ?? "")}
              </button>
            </div>
            <div className="text-right tabular-nums">
              <p className="font-medium">{rupees(inv.totalPaise)}</p>
              <p className="text-ink-muted text-xs">
                {rupees(inv.taxablePaise)} + GST{" "}
                {rupees(inv.cgstPaise + inv.sgstPaise + inv.igstPaise)}
              </p>
            </div>
            <div className="flex items-center gap-3">
              {inv.status === "CANCELLED" ? (
                <Badge tone="gray">Cancelled</Badge>
              ) : inv.balancePaise === 0 ? (
                <Badge tone="green">Paid</Badge>
              ) : (
                <Badge tone="red">{rupees(inv.balancePaise)} due</Badge>
              )}
              <a
                href={`/print/tax-invoice?id=${inv.id}&scope=platform`}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 text-xs underline"
              >
                <Printer className="size-3.5" aria-hidden /> Print
              </a>
            </div>
          </li>
        ))}
      </ul>
    </Card>
  );
}
