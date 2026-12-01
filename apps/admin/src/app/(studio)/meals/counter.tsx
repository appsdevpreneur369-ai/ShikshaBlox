"use client";

import { useState } from "react";
import { Badge, Btn, Card, inputCls, Loading, useAction } from "@/components/kit";
import { Problem, PupilPicker, RecordForm, rupees, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { allergenName, DIET, ENTRY, type Wallet } from "./types";

export function Counter({ manager, allergens }: { manager: boolean; allergens: string[] }) {
  const [student, setStudent] = useState<string | null>(null);
  return (
    <div className="space-y-4">
      <Card>
        <PupilPicker onPick={(p) => setStudent(p.id)} />
      </Card>
      {student && <WalletView key={student} id={student} manager={manager} allergens={allergens} />}
    </div>
  );
}

type Panel = "topup" | "refund" | "profile" | null;

function WalletView({
  id,
  manager,
  allergens,
}: {
  id: string;
  manager: boolean;
  allergens: string[];
}) {
  const { data: w, error, setData } = useLoad<Wallet>(`meals/students/${id}`);
  const [basket, setBasket] = useState<Record<string, number>>({});
  const [panel, setPanel] = useState<Panel>(null);
  const [undo, setUndo] = useState<string | null>(null);
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const { busy, run } = useAction();
  if (!w) return error ? <Problem text={error} /> : <Loading />;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(
      path,
      () => sb<Wallet>(`meals/students/${id}/${path}`, { method, body }),
      ok,
    );
    if (r) {
      setData(r);
      setRequestId(crypto.randomUUID());
    }
    return r !== undefined;
  };
  const chosen = w.offers.filter((o) => (basket[o.item.id] ?? 0) > 0);
  const total = chosen.reduce((n, o) => n + o.item.pricePaise * basket[o.item.id]!, 0);
  return (
    <div className="space-y-3">
      <Card className="space-y-1 p-4">
        <h2 className="text-xl font-semibold">
          {w.name} {w.classLabel ? `· ${w.classLabel}` : ""}
        </h2>
        <p className="text-2xl font-bold" role="status">
          {rupees(w.balancePaise)}
        </p>
        <p className="text-ink-muted text-sm">
          Spent today {rupees(w.spentTodayPaise)}
          {w.profile.dailyLimitPaise != null
            ? ` of ${rupees(w.profile.dailyLimitPaise)} allowed`
            : ""}{" "}
          · {DIET[w.profile.diet]}
        </p>
        {(w.profile.allergens.length > 0 || w.healthAllergies) && (
          <p className="font-semibold text-red-700">
            Avoid: {w.profile.allergens.map(allergenName).join(", ")}
            {w.healthAllergies ? ` · Health room: ${w.healthAllergies}` : ""}
          </p>
        )}
        {w.profile.note && <p className="text-sm">{w.profile.note}</p>}
        <div className="flex flex-wrap gap-2 pt-2">
          <Btn size="sm" variant="primary" onClick={() => setPanel("topup")}>
            Top up
          </Btn>
          <Btn size="sm" onClick={() => setPanel("profile")}>
            Diet &amp; allergies
          </Btn>
          {manager && w.balancePaise > 0 && (
            <Btn size="sm" onClick={() => setPanel("refund")}>
              Pay money back
            </Btn>
          )}
        </div>
      </Card>
      {(panel === "topup" || panel === "refund") && (
        <RecordForm
          key={panel}
          title={panel === "topup" ? "Top up the wallet" : "Pay money back"}
          submit={panel === "topup" ? "Take money" : "Pay back"}
          initial={{ payment: "CASH" }}
          fields={[
            { name: "amountPaise", label: "Amount (₹)", type: "money", required: true },
            {
              name: "payment",
              label: "By",
              type: "select",
              required: true,
              options: [
                ["CASH", "Cash"],
                ["UPI", "UPI"],
                ["CARD", "Card"],
              ],
            },
            {
              name: "note",
              label: panel === "topup" ? "Reference" : "Reason",
              required: panel === "refund",
              maxLength: 200,
              wide: true,
            },
          ]}
          onSubmit={async (v) => {
            if (
              await send(
                panel === "topup" ? "topups" : "refunds",
                "POST",
                { ...v, requestId },
                "Saved",
              )
            )
              setPanel(null);
          }}
          onCancel={() => setPanel(null)}
        />
      )}
      {panel === "profile" && (
        <RecordForm
          title="Diet and allergies"
          submit="Save"
          initial={{
            diet: w.profile.diet,
            note: w.profile.note,
            dailyLimitPaise: w.profile.dailyLimitPaise,
            ...Object.fromEntries(w.profile.allergens.map((a) => [a, true])),
          }}
          fields={[
            {
              name: "diet",
              label: "Diet",
              type: "select",
              required: true,
              options: Object.entries(DIET),
            },
            { name: "dailyLimitPaise", label: "Daily limit (₹, empty for none)", type: "money" },
            ...allergens.map((a) => ({
              name: a,
              label: `Must avoid ${allergenName(a).toLowerCase()}`,
              type: "checkbox" as const,
            })),
            { name: "note", label: "Note", maxLength: 300, wide: true },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              "profile",
              "PUT",
              {
                diet: v.diet,
                note: v.note,
                dailyLimitPaise: v.dailyLimitPaise,
                allergens: allergens.filter((a) => v[a] === true),
              },
              "Saved",
            );
            if (ok) setPanel(null);
          }}
          onCancel={() => setPanel(null)}
        />
      )}
      <ul className="grid gap-2 sm:grid-cols-2">
        {w.offers.map((o) => (
          <li key={o.item.id}>
            <Card className="flex items-center gap-2 p-3 text-sm">
              <span className="flex-1">
                <span className="font-medium">{o.item.name}</span>{" "}
                <span className="text-ink-muted">{rupees(o.item.pricePaise)}</span>
                {o.clashes.length > 0 ? (
                  <Badge tone="red">
                    Contains {o.clashes.map(allergenName).join(", ").toLowerCase()}
                  </Badge>
                ) : (
                  !o.suitsDiet && <Badge tone="amber">Not their diet</Badge>
                )}
              </span>
              <input
                className={`${inputCls} w-16!`}
                type="number"
                min={0}
                max={20}
                aria-label={`How many: ${o.item.name}`}
                disabled={o.clashes.length > 0}
                value={basket[o.item.id] ?? ""}
                onChange={(e) => setBasket({ ...basket, [o.item.id]: Number(e.target.value) })}
              />
            </Card>
          </li>
        ))}
      </ul>
      {chosen.length > 0 && (
        <Btn
          variant="success"
          busy={busy === "purchases"}
          onClick={async () => {
            const ok = await send(
              "purchases",
              "POST",
              {
                requestId,
                lines: chosen.map((o) => ({ itemId: o.item.id, quantity: basket[o.item.id] })),
              },
              "Paid from the wallet",
            );
            if (ok) setBasket({});
          }}
        >
          Take {rupees(total)} from the wallet
        </Btn>
      )}
      <h3 className="font-semibold">Recent</h3>
      {w.entries.map((e) => (
        <Card key={e.id} className="space-y-2 p-3 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-40 flex-1">
              <span className={`font-medium ${e.reversed ? "line-through" : ""}`}>
                {ENTRY[e.kind]} {e.detail}
              </span>
              <span className="text-ink-muted block text-xs">
                {timeText(e.at)}
                {e.payment ? ` · ${e.payment}` : ""}
              </span>
            </span>
            <span className="font-semibold">{rupees(e.amountPaise)}</span>
            {e.kind === "PURCHASE" && !e.reversed && (
              <Btn size="sm" aria-label={`Undo ${e.detail}`} onClick={() => setUndo(e.id)}>
                Undo
              </Btn>
            )}
          </div>
          {undo === e.id && (
            <RecordForm
              submit="Undo this purchase"
              fields={[{ name: "reason", label: "Why?", required: true, wide: true }]}
              onSubmit={async (v) => {
                if (await send(`entries/${e.id}/reverse`, "POST", v, "Undone")) setUndo(null);
              }}
              onCancel={() => setUndo(null)}
            />
          )}
        </Card>
      ))}
    </div>
  );
}
