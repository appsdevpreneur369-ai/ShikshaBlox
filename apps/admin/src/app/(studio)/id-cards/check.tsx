"use client";

import { useState } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { day, rupees, type IdCard } from "./types";

/* eslint-disable @next/next/no-img-element */

export function Check({ manage }: { manage: boolean }) {
  const [q, setQ] = useState("");
  const [card, setCard] = useState<IdCard | null>(null);
  const { busy, run } = useAction();
  return (
    <div className="space-y-4">
      <Card>
        <form
          className="flex flex-wrap items-end gap-3"
          onSubmit={async (e) => {
            e.preventDefault();
            if (!q.trim()) return;
            setCard(null);
            const c = await run("find", () =>
              sb<IdCard>(`id-cards/lookup?q=${encodeURIComponent(q.trim())}`),
            );
            if (c) {
              setCard(c);
              setQ("");
            }
          }}
        >
          <Field label="Scan the card, or type its number">
            <input className={inputCls} value={q} onChange={(e) => setQ(e.target.value)} />
          </Field>
          <Btn type="submit" variant="primary" busy={busy === "find"} disabled={!q.trim()}>
            Check
          </Btn>
        </form>
      </Card>
      {card && <Found key={card.id} card={card} manage={manage} onChange={setCard} />}
    </div>
  );
}

function Found({
  card,
  manage,
  onChange,
}: {
  card: IdCard;
  manage: boolean;
  onChange: (c: IdCard) => void;
}) {
  const [reason, setReason] = useState("");
  const [chip, setChip] = useState(card.rfid ?? "");
  const [charge, setCharge] = useState(true);
  const { busy, run } = useAction();
  const act = async (key: string, path: string, method: string, body: unknown, ok: string) => {
    const r = await run(key, () => sb<IdCard>(path, { method, body }), ok);
    if (r) onChange(r);
  };
  return (
    <Card className={`space-y-3 ring-2 ${card.problem ? "ring-red-400" : "ring-emerald-400"}`}>
      <p
        role="status"
        className={`text-lg font-bold ${card.problem ? "text-red-700" : "text-emerald-700"}`}
      >
        {card.problem ?? "✓ Current card"}
      </p>
      <div className="flex flex-wrap items-start gap-4 text-sm">
        {card.photoUrl && (
          <img
            src={card.photoUrl}
            alt={`Photograph of ${card.name}`}
            className="h-32 w-24 rounded-lg object-cover"
          />
        )}
        <div>
          <p className="text-xl font-bold">{card.name}</p>
          <p>
            {card.holderType === "STUDENT" ? "Student" : "Staff"}
            {card.group ? ` · ${card.group}` : ""}
          </p>
          <p className="text-ink-muted">
            {[
              card.serial,
              card.number,
              `issued ${day(card.issuedOn)}`,
              card.validUntil ? `valid until ${day(card.validUntil)}` : null,
              card.blockedReason,
              card.feeStatus === "DUE" ? `charge ${rupees(card.feePaise)} due` : null,
            ]
              .filter(Boolean)
              .join(" · ")}
          </p>
        </div>
      </div>
      {manage && (
        <div className="space-y-3 border-t border-black/5 pt-3">
          {card.status === "ACTIVE" && (
            <>
              <div className="flex flex-wrap items-end gap-2">
                <Field label="Chip number (RFID / NFC)">
                  <input
                    className={inputCls}
                    maxLength={40}
                    value={chip}
                    onChange={(e) => setChip(e.target.value)}
                  />
                </Field>
                <Btn
                  size="sm"
                  onClick={() =>
                    void act(
                      "chip",
                      `id-cards/cards/${card.id}/chip`,
                      "PUT",
                      { rfid: chip },
                      "Saved",
                    )
                  }
                >
                  Save chip number
                </Btn>
              </div>
              <div className="flex flex-wrap items-end gap-2">
                <Field label="Why block this card?">
                  <input
                    className={inputCls}
                    maxLength={200}
                    value={reason}
                    onChange={(e) => setReason(e.target.value)}
                  />
                </Field>
                <Btn
                  size="sm"
                  variant="danger"
                  disabled={!reason.trim()}
                  onClick={() =>
                    void act(
                      "block",
                      `id-cards/cards/${card.id}/block`,
                      "POST",
                      { reason },
                      "Blocked",
                    )
                  }
                >
                  Block card
                </Btn>
              </div>
            </>
          )}
          {card.status !== "REPLACED" && (
            <div className="flex flex-wrap items-center gap-3">
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  className="size-5"
                  checked={charge}
                  onChange={(e) => setCharge(e.target.checked)}
                />
                Charge the replacement fee
              </label>
              <Btn
                size="sm"
                variant="primary"
                busy={busy === "replace"}
                onClick={() =>
                  void act(
                    "replace",
                    `id-cards/cards/${card.id}/replace`,
                    "POST",
                    { charge },
                    "Replacement issued",
                  )
                }
              >
                Issue a replacement
              </Btn>
            </div>
          )}
          {card.status === "ACTIVE" && (
            <a
              href={`/print/id-cards?card=${card.id}`}
              target="_blank"
              rel="noreferrer"
              className="text-primary inline-block text-sm font-semibold underline"
            >
              Print this card
            </a>
          )}
        </div>
      )}
    </Card>
  );
}
