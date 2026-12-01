"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Field, inputCls, Loading, useAction } from "@/components/kit";
import {
  options,
  Problem,
  PupilPicker,
  RecordForm,
  rupees,
  timeText,
  useLoad,
  type Option,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { DayOf } from "./day-of";
import { TripForm } from "./trip-form";
import { CONSENT, LEVEL, STATUS, type Detail, type Overview } from "./types";

export function TripView({
  id,
  colleagues,
  onBack,
}: {
  id: string;
  colleagues: Overview["colleagues"];
  onBack: () => void;
}) {
  const { data: d, error, setData } = useLoad<Detail>(`trips/${id}`);
  const [editing, setEditing] = useState(false);
  const [paper, setPaper] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [section, setSection] = useState("");
  const [head, setHead] = useState("");
  const { data: sections } = useLoad<Option[]>("lookup/sections");
  const { data: fees } = useLoad<{ heads: { id: string; name: string; active: boolean }[] }>(
    d?.canBill && d.trip.feePaise > 0 ? "fees/overview" : null,
  );
  const { run } = useAction();
  if (!d) return error ? <Problem text={error} /> : <Loading />;
  const t = d.trip;
  const open = t.status === "PROPOSED" || t.status === "APPROVED";
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Detail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const base = `trips/${id}`;
  return (
    <div className="space-y-5">
      <Btn size="sm" onClick={onBack}>
        ← All trips
      </Btn>
      {editing ? (
        <TripForm
          trip={t}
          onCancel={() => setEditing(false)}
          onSubmit={async (v) => {
            if (await send(base, "PUT", v, "Saved")) setEditing(false);
          }}
        />
      ) : (
        <Card className="space-y-2 p-4 text-sm">
          <h2 className="text-xl font-semibold">{t.title}</h2>
          <p className="flex flex-wrap gap-2">
            <Badge tone={t.status === "APPROVED" ? "green" : "amber"}>{STATUS[t.status]}</Badge>
            <span>
              {t.number} · {t.destination} · {timeText(t.startsAt)} to {timeText(t.endsAt)}
            </span>
          </p>
          <p className="text-ink-muted">
            {t.feePaise ? `${rupees(t.feePaise)} per student · ` : ""}answers by {t.consentBy}
            {t.emergencyPhone ? ` · emergency ${t.emergencyPhone}` : ""}
            {t.approvedBy ? ` · approved by ${t.approvedBy}` : ""}
          </p>
          {t.closingNote && <p>{t.closingNote}</p>}
          {open && (
            <div className="flex flex-wrap gap-2">
              <Btn size="sm" onClick={() => setEditing(true)}>
                Change
              </Btn>
              {t.status === "PROPOSED" && d.approver && (
                <Btn
                  size="sm"
                  variant="success"
                  onClick={() => void send(`${base}/approve`, "POST", {}, "Approved")}
                >
                  Approve
                </Btn>
              )}
              {t.status === "APPROVED" && (
                <>
                  <a
                    href={`/print/trip-pack?id=${id}`}
                    target="_blank"
                    rel="noreferrer"
                    className="text-primary self-center font-semibold underline"
                  >
                    Contact &amp; medical pack
                  </a>
                  <Btn
                    size="sm"
                    onClick={() =>
                      void send(`${base}/close`, "POST", { cancelled: false }, "Completed")
                    }
                  >
                    Mark as completed
                  </Btn>
                </>
              )}
              <Btn size="sm" variant="danger" onClick={() => setCancelling(true)}>
                Cancel the trip
              </Btn>
            </div>
          )}
          {cancelling && (
            <RecordForm
              submit="Cancel this trip"
              fields={[{ name: "note", label: "Why?", required: true, wide: true }]}
              onSubmit={async (v) => {
                if (await send(`${base}/close`, "POST", { cancelled: true, ...v }, "Cancelled"))
                  setCancelling(false);
              }}
              onCancel={() => setCancelling(false)}
            />
          )}
        </Card>
      )}

      {t.status === "APPROVED" && <DayOf d={d} send={send} />}

      <section aria-labelledby="risk" className="space-y-2">
        <h3 id="risk" className="font-semibold">
          Risk assessment
        </h3>
        {d.risks.length === 0 && <Empty>No risks recorded. Approval needs at least one.</Empty>}
        {d.risks.map((r) => (
          <Card key={r.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <Badge tone={r.level === "HIGH" ? "red" : r.level === "MEDIUM" ? "amber" : "gray"}>
              {LEVEL[r.level]}
            </Badge>
            <span className="min-w-40 flex-1">
              <span className="font-medium">{r.hazard}</span>
              <span className="block">{r.control}</span>
            </span>
            {t.status === "PROPOSED" && (
              <Btn
                size="sm"
                aria-label={`Remove risk ${r.hazard}`}
                onClick={() => void send(`${base}/risks/${r.id}`, "DELETE", undefined, "Removed")}
              >
                Remove
              </Btn>
            )}
          </Card>
        ))}
        {open && (
          <RecordForm
            submit="Add risk"
            initial={{ level: "LOW" }}
            fields={[
              { name: "hazard", label: "What could go wrong", required: true, maxLength: 200 },
              {
                name: "level",
                label: "Level",
                type: "select",
                required: true,
                options: options(LEVEL),
              },
              {
                name: "control",
                label: "How it is controlled",
                required: true,
                maxLength: 500,
                wide: true,
              },
            ]}
            onSubmit={(v) => send(`${base}/risks`, "POST", v, "Risk added")}
          />
        )}
      </section>

      <section aria-labelledby="crew" className="space-y-2">
        <h3 id="crew" className="font-semibold">
          Staff going
        </h3>
        {d.staff.map((m) => (
          <Card key={m.userId} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              {m.name} · {m.duty === "LEAD" ? "Trip leader" : "Staff"}
            </span>
            {open && (
              <Btn
                size="sm"
                aria-label={`Remove ${m.name}`}
                onClick={() =>
                  void send(`${base}/staff/${m.userId}`, "DELETE", undefined, "Removed")
                }
              >
                Remove
              </Btn>
            )}
          </Card>
        ))}
        {open && (
          <RecordForm
            submit="Add staff"
            initial={{ duty: "STAFF" }}
            fields={[
              {
                name: "userId",
                label: "Person",
                type: "select",
                required: true,
                options: colleagues.map((c) => [c.id, c.name]),
              },
              {
                name: "duty",
                label: "Duty",
                type: "select",
                required: true,
                options: [
                  ["LEAD", "Trip leader"],
                  ["STAFF", "Staff"],
                ],
              },
            ]}
            onSubmit={(v) => send(`${base}/staff`, "POST", v, "Added")}
          />
        )}
      </section>

      <section aria-labelledby="who" className="space-y-2">
        <h3 id="who" className="font-semibold">
          Students · {t.given} of {t.invited} consented
        </h3>
        {open && (
          <Card className="space-y-3">
            <div className="flex flex-wrap items-end gap-2">
              <Field label="Invite a whole class">
                <select
                  className={inputCls}
                  value={section}
                  onChange={(e) => setSection(e.target.value)}
                >
                  <option value="">Choose a class…</option>
                  {(sections ?? []).map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.label}
                    </option>
                  ))}
                </select>
              </Field>
              <Btn
                disabled={!section}
                onClick={() =>
                  void send(`${base}/students`, "POST", { sectionId: section }, "Class invited")
                }
              >
                Invite class
              </Btn>
            </div>
            <PupilPicker
              label="Or invite one student"
              onPick={(p) => void send(`${base}/students`, "POST", { studentId: p.id }, "Invited")}
            />
          </Card>
        )}
        {d.canBill &&
          t.feePaise > 0 &&
          d.students.some((s) => s.consent === "GIVEN" && !s.billed) && (
            <Card className="flex flex-wrap items-end gap-2">
              <Field label="Add the charge to fees under">
                <select className={inputCls} value={head} onChange={(e) => setHead(e.target.value)}>
                  <option value="">Choose a fee head…</option>
                  {(fees?.heads ?? [])
                    .filter((h) => h.active)
                    .map((h) => (
                      <option key={h.id} value={h.id}>
                        {h.name}
                      </option>
                    ))}
                </select>
              </Field>
              <Btn
                disabled={!head}
                onClick={() => void send(`${base}/bill`, "POST", { headId: head }, "Added to fees")}
              >
                Charge those who consented
              </Btn>
            </Card>
          )}
        {d.students.map((s) => (
          <Card key={s.studentId} className="space-y-2 p-3 text-sm">
            <div className="flex flex-wrap items-center gap-2">
              <span className="min-w-40 flex-1">
                <span className="font-medium">{s.name}</span>
                <span className="text-ink-muted block text-xs">
                  {s.classLabel}
                  {s.signedName ? ` · signed ${s.signedName}` : ""}
                  {s.source === "PAPER" ? " (paper)" : ""}
                </span>
              </span>
              <Badge
                tone={s.consent === "GIVEN" ? "green" : s.consent === "REFUSED" ? "red" : "amber"}
              >
                {CONSENT[s.consent]}
              </Badge>
              {s.billed && <Badge tone="blue">Charged</Badge>}
              {t.status === "APPROVED" && (
                <Btn
                  size="sm"
                  aria-label={`Paper slip for ${s.name}`}
                  onClick={() => setPaper(paper === s.studentId ? null : s.studentId)}
                >
                  Paper slip
                </Btn>
              )}
              {open && !s.billed && (
                <Btn
                  size="sm"
                  aria-label={`Take ${s.name} off the list`}
                  onClick={() =>
                    void send(`${base}/students/${s.studentId}`, "DELETE", undefined, "Removed")
                  }
                >
                  Remove
                </Btn>
              )}
            </div>
            {paper === s.studentId && (
              <RecordForm
                submit="Record slip"
                initial={{ given: true }}
                fields={[
                  { name: "signedName", label: "Name signed on the slip", required: true },
                  { name: "given", label: "Permission was given", type: "checkbox" },
                ]}
                onSubmit={async (v) => {
                  if (await send(`${base}/students/${s.studentId}/consent`, "POST", v, "Recorded"))
                    setPaper(null);
                }}
                onCancel={() => setPaper(null)}
              />
            )}
          </Card>
        ))}
      </section>

      <section aria-labelledby="log" className="space-y-2">
        <h3 id="log" className="font-semibold">
          Trip log
        </h3>
        <RecordForm
          submit="Add to the log"
          fields={[
            { name: "note", label: "What happened", type: "textarea", required: true },
            { name: "incident", label: "This was an incident", type: "checkbox" },
          ]}
          onSubmit={(v) => send(`${base}/log`, "POST", v, "Noted")}
        />
        {d.log.map((l) => (
          <Card key={l.id} className="p-3 text-sm">
            <p className="text-ink-muted text-xs">
              {timeText(l.writtenAt)} · {l.by}
              {l.incident ? " · incident" : ""}
            </p>
            <p className="whitespace-pre-wrap">{l.note}</p>
          </Card>
        ))}
      </section>
    </div>
  );
}
