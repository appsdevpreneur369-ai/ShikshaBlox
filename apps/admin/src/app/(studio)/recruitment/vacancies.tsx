"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { TYPE_LABEL, VACANCY_LABEL, VACANCY_TONE, day, todayIst, type Vacancy } from "./types";

export function Vacancies({
  canApprove,
  onApplicants,
}: {
  canApprove: boolean;
  onApplicants: (vacancyId: string) => void;
}) {
  const [rows, setRows] = useState<Vacancy[] | null>(null);
  const [editing, setEditing] = useState<Vacancy | "new" | null>(null);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("list", () => sb<Vacancy[]>("recruitment/vacancies"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  const act = async (v: Vacancy, action: string, ok: string, body?: unknown) => {
    const r = await run(
      `${action}-${v.id}`,
      () => sb(`recruitment/vacancies/${v.id}/${action}`, { method: "POST", body }),
      ok,
    );
    if (r !== undefined) await load();
  };

  if (editing)
    return (
      <VacancyForm
        vacancy={editing === "new" ? null : editing}
        onDone={() => {
          setEditing(null);
          void load();
        }}
      />
    );
  if (!rows) return <Loading />;
  return (
    <div className="space-y-4">
      <Btn variant="primary" onClick={() => setEditing("new")}>
        New vacancy
      </Btn>
      {rows.length === 0 ? (
        <Empty>No vacancies yet.</Empty>
      ) : (
        <ul className="space-y-3">
          {rows.map((v) => (
            <li key={v.id}>
              <Card className="space-y-3">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <h2 className="font-semibold">{v.title}</h2>
                    <p className="text-ink-muted text-xs">
                      {[
                        v.reference,
                        v.department,
                        TYPE_LABEL[v.employmentType],
                        `${v.joined} of ${v.openings} filled`,
                        v.closesOn ? `closes ${day(v.closesOn)}` : null,
                        v.onWebsite ? "on the website" : "not on the website",
                      ]
                        .filter(Boolean)
                        .join(" · ")}
                    </p>
                    {v.status === "DRAFT" && v.reviewNote && (
                      <p className="text-xs text-amber-800">Sent back: {v.reviewNote}</p>
                    )}
                  </div>
                  <Badge tone={VACANCY_TONE[v.status]}>{VACANCY_LABEL[v.status]}</Badge>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <Btn
                    size="sm"
                    aria-label={`Applications for ${v.title}`}
                    onClick={() => onApplicants(v.id)}
                  >
                    {v.applications} application(s){v.fresh ? `, ${v.fresh} new` : ""}
                  </Btn>
                  {(v.status !== "OPEN" || canApprove) && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Edit ${v.title}`}
                      onClick={() => setEditing(v)}
                    >
                      Edit
                    </Btn>
                  )}
                  {(v.status === "DRAFT" || v.status === "CLOSED") && (
                    <Btn
                      size="sm"
                      variant="primary"
                      busy={busy === `submit-${v.id}`}
                      aria-label={`Send ${v.title} for approval`}
                      onClick={() => void act(v, "submit", "Sent for approval")}
                    >
                      Send for approval
                    </Btn>
                  )}
                  {(v.status === "OPEN" || v.status === "PENDING") && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Close ${v.title}`}
                      onClick={() => void act(v, "close", "Closed")}
                    >
                      Close
                    </Btn>
                  )}
                  {(v.status === "DRAFT" || v.status === "CLOSED") && v.applications === 0 && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Delete ${v.title}`}
                      onClick={async () => {
                        const ok = await run(
                          "delete",
                          async () => {
                            await sb(`recruitment/vacancies/${v.id}`, { method: "DELETE" });
                            return true;
                          },
                          "Deleted",
                        );
                        if (ok) await load();
                      }}
                    >
                      Delete
                    </Btn>
                  )}
                </div>
                {v.status === "PENDING" && canApprove && (
                  <div className="flex flex-wrap items-center gap-2">
                    <Btn
                      size="sm"
                      variant="success"
                      busy={busy === `approve-${v.id}`}
                      aria-label={`Approve ${v.title}`}
                      onClick={() => void act(v, "approve", "Approved and published")}
                    >
                      Approve
                    </Btn>
                    <input
                      aria-label={`Reason to send ${v.title} back`}
                      placeholder="Reason to send back"
                      maxLength={200}
                      className={`${inputCls} max-w-xs`}
                      value={notes[v.id] ?? ""}
                      onChange={(e) => setNotes({ ...notes, [v.id]: e.target.value })}
                    />
                    <Btn
                      size="sm"
                      variant="danger"
                      disabled={!notes[v.id]?.trim()}
                      aria-label={`Send ${v.title} back`}
                      onClick={() => void act(v, "reject", "Sent back", { note: notes[v.id] })}
                    >
                      Send back
                    </Btn>
                  </div>
                )}
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function VacancyForm({ vacancy, onDone }: { vacancy: Vacancy | null; onDone: () => void }) {
  const [f, setF] = useState({
    title: vacancy?.title ?? "",
    department: vacancy?.department ?? "",
    location: vacancy?.location ?? "",
    employmentType: vacancy?.employmentType ?? "PERMANENT",
    teaching: vacancy?.teaching ?? true,
    openings: String(vacancy?.openings ?? 1),
    description: vacancy?.description ?? "",
    requirements: vacancy?.requirements ?? "",
    closesOn: vacancy?.closesOn ?? "",
    onWebsite: vacancy?.onWebsite ?? true,
  });
  const { busy, run } = useAction();
  const text = (k: "title" | "department" | "location", label: string, max: number) => (
    <Field label={label}>
      <input
        className={inputCls}
        maxLength={max}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">{vacancy ? "Edit vacancy" : "New vacancy"}</h2>
      <div className="grid gap-3 sm:grid-cols-3">
        {text("title", "Job title", 120)}
        {text("department", "Department", 80)}
        {text("location", "Location", 120)}
        <Field label="Employment">
          <select
            className={inputCls}
            value={f.employmentType}
            onChange={(e) => setF({ ...f, employmentType: e.target.value })}
          >
            {Object.entries(TYPE_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Openings">
          <input
            className={inputCls}
            type="number"
            min={1}
            max={100}
            value={f.openings}
            onChange={(e) => setF({ ...f, openings: e.target.value })}
          />
        </Field>
        <Field label="Last date to apply">
          <input
            className={inputCls}
            type="date"
            min={todayIst()}
            value={f.closesOn}
            onChange={(e) => setF({ ...f, closesOn: e.target.value })}
          />
        </Field>
      </div>
      <Field label="Description">
        <textarea
          className={inputCls}
          rows={4}
          maxLength={5000}
          value={f.description}
          onChange={(e) => setF({ ...f, description: e.target.value })}
        />
      </Field>
      <Field label="What we look for">
        <textarea
          className={inputCls}
          rows={3}
          maxLength={3000}
          value={f.requirements}
          onChange={(e) => setF({ ...f, requirements: e.target.value })}
        />
      </Field>
      <div className="flex flex-wrap gap-4 text-sm">
        <label className="flex items-center gap-1.5">
          <input
            type="checkbox"
            checked={f.teaching}
            onChange={(e) => setF({ ...f, teaching: e.target.checked })}
          />
          Teaching post
        </label>
        <label className="flex items-center gap-1.5">
          <input
            type="checkbox"
            checked={f.onWebsite}
            onChange={(e) => setF({ ...f, onWebsite: e.target.checked })}
          />
          Show on the school website once approved
        </label>
      </div>
      <div className="flex flex-wrap gap-2">
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={!f.title.trim() || !f.description.trim()}
          onClick={async () => {
            const r = await run(
              "save",
              () =>
                sb(vacancy ? `recruitment/vacancies/${vacancy.id}` : "recruitment/vacancies", {
                  method: vacancy ? "PUT" : "POST",
                  body: { ...f, openings: Number(f.openings), closesOn: f.closesOn || null },
                }),
              "Saved",
            );
            if (r !== undefined) onDone();
          }}
        >
          Save vacancy
        </Btn>
        <Btn variant="ghost" onClick={onDone}>
          Cancel
        </Btn>
      </div>
    </Card>
  );
}
