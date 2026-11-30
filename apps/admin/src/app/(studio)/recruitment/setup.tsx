"use client";

import { useState } from "react";
import { Trash2 } from "lucide-react";
import { Btn, Card, Field, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import type { ChecklistItem, Overview } from "./types";

export function Setup({ ov, onChange }: { ov: Overview; onChange: (o: Overview) => void }) {
  const s = ov.settings;
  const [criteria, setCriteria] = useState(s.criteria.join("\n"));
  const [items, setItems] = useState<ChecklistItem[]>(s.checklist);
  const [template, setTemplate] = useState(s.offerTemplate);
  const { busy, run } = useAction();
  const set = (i: number, patch: Partial<ChecklistItem>) =>
    setItems(items.map((x, j) => (j === i ? { ...x, ...patch } : x)));
  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="font-semibold">What interviewers score</h2>
        <Field label="One point per line (up to 10)">
          <textarea
            className={inputCls}
            rows={6}
            value={criteria}
            onChange={(e) => setCriteria(e.target.value)}
          />
        </Field>
      </Card>
      <Card className="space-y-3">
        <h2 className="font-semibold">Joining checklist</h2>
        <p className="text-ink-muted text-xs">
          Copied to a person when they accept an offer. Required checks before joining must be done,
          or waived by an approver.
        </p>
        <ul className="space-y-2">
          {items.map((x, i) => (
            <li key={i} className="flex flex-wrap items-center gap-2">
              <input
                aria-label={`Checklist item ${i + 1}`}
                className={`${inputCls} max-w-sm`}
                maxLength={120}
                value={x.label}
                onChange={(e) => set(i, { label: e.target.value })}
              />
              <select
                aria-label={`When for item ${i + 1}`}
                className={`${inputCls} w-auto!`}
                value={x.stage}
                onChange={(e) => set(i, { stage: e.target.value as ChecklistItem["stage"] })}
              >
                <option value="PRE_JOINING">Before joining</option>
                <option value="ONBOARDING">First days</option>
              </select>
              <label className="flex items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={x.required}
                  onChange={(e) => set(i, { required: e.target.checked })}
                />
                Required
              </label>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Remove item ${i + 1}`}
                onClick={() => setItems(items.filter((_, j) => j !== i))}
              >
                <Trash2 className="size-4" aria-hidden />
              </Btn>
            </li>
          ))}
        </ul>
        <Btn
          size="sm"
          onClick={() => setItems([...items, { label: "", stage: "ONBOARDING", required: false }])}
        >
          Add item
        </Btn>
      </Card>
      <Card className="space-y-3">
        <h2 className="font-semibold">Offer letter</h2>
        <Field
          label="Template"
          hint="Fields: {{name}}, {{designation}}, {{school}}, {{joiningDate}}, {{monthlyPay}}, {{respondBy}}, {{today}}. A line whose fields are empty is left out."
        >
          <textarea
            className={inputCls}
            rows={16}
            maxLength={8000}
            value={template}
            onChange={(e) => setTemplate(e.target.value)}
          />
        </Field>
      </Card>
      <Btn
        variant="primary"
        busy={busy === "save"}
        onClick={async () => {
          const r = await run(
            "save",
            () =>
              sb<Overview>("recruitment/settings", {
                method: "PUT",
                body: {
                  criteria: criteria.split("\n"),
                  checklist: items.filter((x) => x.label.trim()),
                  offerTemplate: template,
                },
              }),
            "Saved",
          );
          if (r) onChange(r);
        }}
      >
        Save hiring setup
      </Btn>
    </div>
  );
}
