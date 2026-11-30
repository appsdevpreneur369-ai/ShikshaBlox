"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  day,
  money,
  todayIst,
  type Application,
  type Joining,
  type JoiningItem,
  type Offer,
} from "./types";

const OFFER_LABEL = {
  DRAFT: "Draft",
  APPROVED: "Approved",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
  WITHDRAWN: "Withdrawn",
} as const;

export function OfferPanel({
  application,
  canApprove,
  onChanged,
}: {
  application: Application;
  canApprove: boolean;
  onChanged: () => Promise<void>;
}) {
  const [j, setJ] = useState<Joining | null>(null);
  const [editing, setEditing] = useState(false);
  const [reason, setReason] = useState("");
  const [joinDate, setJoinDate] = useState("");
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const x = await run("joining", () =>
      sb<Joining>(`recruitment/applications/${application.id}/joining`),
    );
    if (x) setJ(x);
  }, [application.id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load, application.stage]);
  if (!j) return null;
  const live = j.offers.find((o) => ["DRAFT", "APPROVED", "ACCEPTED"].includes(o.status));
  const stage = application.stage;
  if (!live && j.offers.length === 0 && stage !== "SELECTED") return null;

  const act = async (key: string, path: string, body: unknown, ok: string, method = "POST") => {
    const x = await run(key, () => sb<Joining>(path, { method, body }), ok);
    if (x) {
      setJ(x);
      await onChanged();
    }
    return !!x;
  };
  const openRequired = j.items.filter(
    (i) => i.required && i.stage === "PRE_JOINING" && i.status === "OPEN",
  ).length;

  return (
    <>
      <Card className="space-y-3">
        <h3 className="font-semibold">Offer</h3>
        {j.offers
          .filter((o) => o !== live)
          .map((o) => (
            <p key={o.id} className="text-ink-muted text-sm">
              {o.designation}, joining {day(o.joiningDate)}: {OFFER_LABEL[o.status].toLowerCase()}
            </p>
          ))}
        {live && !editing && (
          <div className="space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
              <span>
                {live.designation} · joining {day(live.joiningDate)}
                {live.monthlyGross ? ` · ${money(live.monthlyGross)} a month` : ""}
              </span>
              <Badge tone={live.status === "ACCEPTED" ? "green" : "amber"}>
                {OFFER_LABEL[live.status]}
              </Badge>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <a
                href={`/print/offer-letter?id=${live.id}`}
                target="_blank"
                rel="noreferrer"
                className="text-primary text-xs font-semibold underline"
              >
                Offer letter
              </a>
              {live.status === "DRAFT" && (
                <>
                  <Btn size="sm" variant="ghost" onClick={() => setEditing(true)}>
                    Edit offer
                  </Btn>
                  {canApprove ? (
                    <Btn
                      size="sm"
                      variant="success"
                      busy={busy === "approve"}
                      onClick={() =>
                        void act(
                          "approve",
                          `recruitment/offers/${live.id}/approve`,
                          undefined,
                          "Offer approved",
                        )
                      }
                    >
                      Approve offer
                    </Btn>
                  ) : (
                    <span className="text-ink-muted text-xs">Waiting for an approver.</span>
                  )}
                </>
              )}
              {live.status === "APPROVED" && (
                <>
                  <Btn
                    size="sm"
                    variant="primary"
                    busy={busy === "accept"}
                    onClick={() =>
                      void act(
                        "accept",
                        `recruitment/offers/${live.id}/answer`,
                        { accepted: true },
                        "Acceptance recorded",
                      )
                    }
                  >
                    They accepted
                  </Btn>
                  <Btn
                    size="sm"
                    onClick={() =>
                      void act(
                        "decline",
                        `recruitment/offers/${live.id}/answer`,
                        { accepted: false },
                        "Recorded",
                      )
                    }
                  >
                    They declined
                  </Btn>
                </>
              )}
            </div>
            {stage !== "JOINED" && (live.status === "DRAFT" || canApprove) && (
              <div className="flex flex-wrap items-center gap-2">
                <input
                  aria-label="Reason to withdraw the offer"
                  placeholder="Reason to withdraw"
                  maxLength={200}
                  className={`${inputCls} max-w-xs`}
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                />
                <Btn
                  size="sm"
                  variant="danger"
                  disabled={!reason.trim()}
                  onClick={async () => {
                    if (
                      await act(
                        "withdraw",
                        `recruitment/offers/${live.id}/withdraw`,
                        { reason },
                        "Offer withdrawn",
                      )
                    )
                      setReason("");
                  }}
                >
                  Withdraw offer
                </Btn>
              </div>
            )}
          </div>
        )}
        {((!live && stage === "SELECTED") || editing) && (
          <OfferForm
            application={application}
            offer={editing ? live : undefined}
            busy={busy === "offer"}
            onCancel={editing ? () => setEditing(false) : undefined}
            onSave={async (body) => {
              const ok = await act(
                "offer",
                editing && live
                  ? `recruitment/offers/${live.id}`
                  : `recruitment/applications/${application.id}/offers`,
                body,
                "Offer saved",
                editing ? "PUT" : "POST",
              );
              if (ok) setEditing(false);
            }}
          />
        )}
      </Card>

      {j.items.length > 0 && (
        <Card className="space-y-4">
          <h3 className="font-semibold">Joining checklist</h3>
          {(["PRE_JOINING", "ONBOARDING"] as const).map((s) => (
            <div key={s} className="space-y-2">
              <h4 className="text-sm font-medium">
                {s === "PRE_JOINING" ? "Before joining" : "First days"}
              </h4>
              <ul className="space-y-2">
                {j.items
                  .filter((i) => i.stage === s)
                  .map((i) => (
                    <ItemRow
                      key={i.id}
                      item={i}
                      locked={stage === "JOINED" && s === "PRE_JOINING"}
                      canApprove={canApprove}
                      onSet={(status, note) =>
                        act("item", `recruitment/items/${i.id}`, { status, note }, "Saved")
                      }
                    />
                  ))}
              </ul>
            </div>
          ))}
          {stage === "ACCEPTED" && (
            <div className="flex flex-wrap items-end gap-2">
              <Field label="Joined on">
                <input
                  className={inputCls}
                  type="date"
                  value={joinDate || live?.joiningDate || todayIst()}
                  onChange={(e) => setJoinDate(e.target.value)}
                />
              </Field>
              <Btn
                variant="primary"
                busy={busy === "hire"}
                disabled={openRequired > 0}
                onClick={async () => {
                  const ok = await run(
                    "hire",
                    () =>
                      sb(`recruitment/applications/${application.id}/hire`, {
                        body: { joinDate: joinDate || null },
                      }),
                    "Staff record created",
                  );
                  if (ok) {
                    await load();
                    await onChanged();
                  }
                }}
              >
                Create staff record
              </Btn>
              {openRequired > 0 && (
                <p className="text-sm text-amber-800">
                  {openRequired} required check(s) still open.
                </p>
              )}
            </div>
          )}
          {stage === "JOINED" && (
            <p className="text-sm">
              Joined. The record is under <strong>Staff</strong>; set their salary under Payroll.
            </p>
          )}
        </Card>
      )}
    </>
  );
}

function ItemRow({
  item,
  locked,
  canApprove,
  onSet,
}: {
  item: JoiningItem;
  locked: boolean;
  canApprove: boolean;
  onSet: (status: string, note?: string) => Promise<boolean>;
}) {
  const [why, setWhy] = useState<string | null>(null);
  const guarded = item.required && item.stage === "PRE_JOINING";
  return (
    <li className="space-y-1 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className="min-w-40 flex-1">
          {item.label}
          {!item.required && <span className="text-ink-muted"> (optional)</span>}
          {item.status !== "OPEN" && (
            <span className="text-ink-muted block text-xs">
              {item.status === "DONE" ? "Done" : "Waived"}
              {item.doneBy ? ` by ${item.doneBy}` : ""}
              {item.note ? ` · ${item.note}` : ""}
            </span>
          )}
        </span>
        {!locked &&
          (item.status === "OPEN" ? (
            <>
              <Btn size="sm" aria-label={`Done: ${item.label}`} onClick={() => void onSet("DONE")}>
                Done
              </Btn>
              {(!guarded || canApprove) && (
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Waive: ${item.label}`}
                  onClick={() => setWhy("")}
                >
                  Waive
                </Btn>
              )}
            </>
          ) : (
            (item.status === "DONE" || !guarded || canApprove) && (
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Reopen: ${item.label}`}
                onClick={() => void onSet("OPEN")}
              >
                Reopen
              </Btn>
            )
          ))}
        {item.status !== "OPEN" && (
          <Badge tone={item.status === "DONE" ? "green" : "amber"}>
            {item.status === "DONE" ? "Done" : "Waived"}
          </Badge>
        )}
      </div>
      {why !== null && item.status === "OPEN" && (
        <div className="flex flex-wrap items-center gap-2">
          <input
            aria-label={`Why waive ${item.label}`}
            placeholder="Why is it waived?"
            maxLength={200}
            className={`${inputCls} max-w-xs`}
            value={why}
            onChange={(e) => setWhy(e.target.value)}
          />
          <Btn
            size="sm"
            variant="danger"
            disabled={!why.trim()}
            onClick={async () => {
              if (await onSet("WAIVED", why)) setWhy(null);
            }}
          >
            Confirm waiver
          </Btn>
        </div>
      )}
    </li>
  );
}

function OfferForm({
  application,
  offer,
  busy,
  onSave,
  onCancel,
}: {
  application: Application;
  offer?: Offer;
  busy: boolean;
  onSave: (body: unknown) => Promise<void>;
  onCancel?: () => void;
}) {
  const [f, setF] = useState({
    designation: offer?.designation ?? application.vacancy.replace(/\s*\(.*\)$/, ""),
    joiningDate: offer?.joiningDate ?? "",
    monthly: offer?.monthlyGross ? String(offer.monthlyGross / 100) : "",
    respondBy: offer?.respondBy ?? "",
  });
  const [letter, setLetter] = useState(offer?.letter ?? "");
  const [rewrite, setRewrite] = useState(!offer);
  const gross = Number(f.monthly.replace(/,/g, ""));
  const invalidPay = f.monthly.trim() !== "" && !(gross > 0);
  return (
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-4">
        <Field label="Designation">
          <input
            className={inputCls}
            maxLength={80}
            value={f.designation}
            onChange={(e) => setF({ ...f, designation: e.target.value })}
          />
        </Field>
        <Field label="Joining date">
          <input
            className={inputCls}
            type="date"
            value={f.joiningDate}
            onChange={(e) => setF({ ...f, joiningDate: e.target.value })}
          />
        </Field>
        <Field label="Monthly salary (rupees)">
          <input
            className={inputCls}
            inputMode="decimal"
            value={f.monthly}
            onChange={(e) => setF({ ...f, monthly: e.target.value })}
          />
        </Field>
        <Field label="Reply needed by">
          <input
            className={inputCls}
            type="date"
            value={f.respondBy}
            onChange={(e) => setF({ ...f, respondBy: e.target.value })}
          />
        </Field>
      </div>
      {offer && (
        <>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={rewrite}
              onChange={(e) => setRewrite(e.target.checked)}
            />
            Write the letter again from the template
          </label>
          {!rewrite && (
            <Field label="Letter">
              <textarea
                className={inputCls}
                rows={12}
                maxLength={10000}
                value={letter}
                onChange={(e) => setLetter(e.target.value)}
              />
            </Field>
          )}
        </>
      )}
      <div className="flex gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy}
          disabled={!f.designation.trim() || !f.joiningDate || invalidPay}
          onClick={() =>
            void onSave({
              designation: f.designation,
              joiningDate: f.joiningDate,
              monthlyGross: f.monthly.trim() ? Math.round(gross * 100) : null,
              respondBy: f.respondBy || null,
              letter: rewrite ? null : letter,
            })
          }
        >
          Save offer
        </Btn>
        {onCancel && (
          <Btn size="sm" variant="ghost" onClick={onCancel}>
            Cancel
          </Btn>
        )}
      </div>
    </div>
  );
}
