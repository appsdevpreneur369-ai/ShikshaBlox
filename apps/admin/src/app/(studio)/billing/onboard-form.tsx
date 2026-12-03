"use client";

import { useState, type FormEvent } from "react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import {
  AccountFields,
  TermFields,
  emptyAccount,
  emptyTerm,
  termBody,
  useStates,
  type AccountValues,
  type TermValues,
} from "./fields";
import { todayIso, type School } from "./types";

/** Onboards a school in one go: the school (new or existing), billing details and first term. */
export function OnboardForm({
  schools,
  plans,
  presetId,
  onDone,
  onCancel,
}: {
  schools: School[];
  plans: { code: string; name: string }[];
  presetId?: string;
  onDone: (organizationId: string) => void;
  onCancel: () => void;
}) {
  const states = useStates();
  const { busy, run } = useAction();
  const [mode, setMode] = useState<"existing" | "new">(presetId ? "existing" : "new");
  const [orgId, setOrgId] = useState(presetId ?? "");
  const [slug, setSlug] = useState("");
  const [name, setName] = useState("");
  const [account, setAccount] = useState<AccountValues>(emptyAccount());
  const [term, setTerm] = useState<TermValues>(emptyTerm(todayIso()));
  const candidates = schools.filter((s) => !s.hasAccount || s.organizationId === presetId);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const done = await run(
      "save",
      () =>
        sb<School>("platform/billing/onboard", {
          body: {
            organizationId: mode === "existing" ? orgId || null : null,
            newSlug: mode === "new" ? slug : null,
            newName: mode === "new" ? name : null,
            account,
            subscription: termBody(term),
          },
        }),
      "School onboarded.",
    );
    if (done) onDone(done.organizationId);
  };

  return (
    <form onSubmit={submit} className="space-y-6" aria-label="Onboard a school">
      <Card>
        <h2 className="mb-4 text-lg font-semibold">1. School</h2>
        <div className="mb-4 flex flex-wrap gap-4 text-sm">
          <label className="flex items-center gap-2">
            <input
              type="radio"
              name="mode"
              checked={mode === "existing"}
              onChange={() => setMode("existing")}
            />
            Already set up in ShikshaBlox
          </label>
          <label className="flex items-center gap-2">
            <input
              type="radio"
              name="mode"
              checked={mode === "new"}
              onChange={() => setMode("new")}
            />
            New school
          </label>
        </div>
        {mode === "existing" ? (
          <Field label="School">
            <select
              className={inputCls}
              value={orgId}
              onChange={(e) => {
                setOrgId(e.target.value);
                const s = schools.find((x) => x.organizationId === e.target.value);
                if (s && !account.legalName) setAccount({ ...account, legalName: s.name });
              }}
              required
            >
              <option value="">Choose…</option>
              {candidates.map((s) => (
                <option key={s.organizationId} value={s.organizationId}>
                  {s.name} ({s.slug})
                </option>
              ))}
            </select>
          </Field>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="School name">
              <input
                className={inputCls}
                value={name}
                onChange={(e) => {
                  setName(e.target.value);
                  if (!account.legalName || account.legalName === name)
                    setAccount({ ...account, legalName: e.target.value });
                }}
                required
                maxLength={200}
              />
            </Field>
            <Field label="Web address" hint="Lowercase letters, digits and hyphens, e.g. moriah.">
              <input
                className={inputCls}
                value={slug}
                onChange={(e) => setSlug(e.target.value.toLowerCase())}
                pattern="[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?"
                required
                maxLength={63}
              />
            </Field>
          </div>
        )}
      </Card>
      <Card>
        <h2 className="mb-4 text-lg font-semibold">2. Billing details</h2>
        <AccountFields v={account} set={(p) => setAccount({ ...account, ...p })} states={states} />
      </Card>
      <Card>
        <h2 className="mb-4 text-lg font-semibold">3. Plan and term</h2>
        <TermFields v={term} set={(p) => setTerm({ ...term, ...p })} plans={plans} />
        <p className="text-ink-muted mt-4 text-sm">
          The school moves to this plan on the start date. After the end date it keeps the plan for
          15 more days, then goes to Web Free unless a renewal has been added.
        </p>
      </Card>
      <div className="flex flex-wrap gap-2">
        <Btn type="submit" variant="primary" busy={busy === "save"}>
          Onboard school
        </Btn>
        <Btn onClick={onCancel}>Cancel</Btn>
      </div>
    </form>
  );
}
