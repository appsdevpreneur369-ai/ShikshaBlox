"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import { dayText, RecordForm, type FieldDef } from "@/components/forms";
import {
  BANDS,
  DOCUMENT_STATUS,
  DOCUMENTS,
  NEXT,
  STATUS,
  TESTS,
  label,
  type Home,
  type Send,
  type Student,
} from "./types";

const CHOICE: FieldDef[] = [
  { name: "university", label: "University", required: true, maxLength: 160 },
  { name: "course", label: "Course", required: true, maxLength: 160 },
  { name: "country", label: "Country", required: true, maxLength: 80 },
  { name: "band", label: "Chance", type: "select", required: true, options: BANDS },
  { name: "deadline", label: "Apply by", type: "date" },
  { name: "applyThrough", label: "Applied through", maxLength: 80 },
];

export function Applications({ s, staff, send }: { s: Student; staff: Home["staff"]; send: Send }) {
  const [editing, setEditing] = useState<string | null>(null);
  const base = `guidance/students/${s.studentId}`;
  return (
    <>
      <section aria-labelledby="places" className="space-y-2">
        <h3 id="places" className="font-semibold">
          Universities
        </h3>
        {s.choices.length === 0 && <Empty>No universities yet.</Empty>}
        {s.choices.map((c) => (
          <Card key={c.id} className="space-y-2 p-3 text-sm">
            <p className="flex flex-wrap items-center gap-2">
              <span className="font-medium">
                {c.university} · {c.course}
              </span>
              <Badge
                tone={
                  c.status === "ACCEPTED" || c.status === "OFFER"
                    ? "green"
                    : c.status === "SUBMITTED"
                      ? "blue"
                      : c.status === "CONDITIONAL" || c.status === "WAITLISTED"
                        ? "amber"
                        : "gray"
                }
              >
                {STATUS[c.status]}
              </Badge>
            </p>
            <p className="text-ink-muted text-xs">
              {[
                c.country,
                label(BANDS, c.band),
                c.deadline && `apply by ${dayText(c.deadline)}`,
                c.applyThrough,
                c.submittedOn && `submitted ${dayText(c.submittedOn)}`,
                c.decisionOn && `decision ${dayText(c.decisionOn)}`,
              ]
                .filter(Boolean)
                .join(" · ")}
            </p>
            {c.conditions && <p>Conditions: {c.conditions}</p>}
            {c.scholarship && <p>Scholarship: {c.scholarship}</p>}
            <div className="flex flex-wrap gap-2">
              {NEXT[c.status]?.map((to) => (
                <Btn
                  key={to}
                  size="sm"
                  aria-label={`${STATUS[to]}: ${c.university}`}
                  onClick={() =>
                    void send(`guidance/choices/${c.id}/status`, "POST", { status: to }, "Saved")
                  }
                >
                  {STATUS[to]}
                </Btn>
              ))}
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Change ${c.university}`}
                onClick={() => setEditing(c.id)}
              >
                Change details
              </Btn>
              {c.status === "SHORTLISTED" && (
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Remove ${c.university}`}
                  onClick={() =>
                    void send(`guidance/choices/${c.id}`, "DELETE", undefined, "Removed")
                  }
                >
                  Remove
                </Btn>
              )}
            </div>
            {editing === c.id && (
              <>
                <RecordForm
                  submit="Save details"
                  initial={c}
                  fields={CHOICE}
                  onSubmit={async (v) => {
                    if (await send(`guidance/choices/${c.id}`, "PUT", v, "Saved")) setEditing(null);
                  }}
                  onCancel={() => setEditing(null)}
                />
                {(c.status === "CONDITIONAL" || c.status === "OFFER") && (
                  <p className="text-ink-muted text-xs">
                    Conditions and scholarships are recorded with the next step.
                  </p>
                )}
              </>
            )}
          </Card>
        ))}
        <RecordForm
          title="Add a university"
          submit="Add to shortlist"
          initial={{ band: "MATCH" }}
          fields={CHOICE}
          onSubmit={(v) => send(`${base}/choices`, "POST", v, "Added")}
        />
        {s.choices.some((c) => ["SUBMITTED", "WAITLISTED", "CONDITIONAL"].includes(c.status)) && (
          <RecordForm
            title="Record a decision with its terms"
            submit="Save decision"
            fields={[
              {
                name: "id",
                label: "Application",
                type: "select",
                required: true,
                options: s.choices
                  .filter((c) => ["SUBMITTED", "WAITLISTED"].includes(c.status))
                  .map((c) => [c.id, `${c.university} · ${c.course}`]),
              },
              {
                name: "status",
                label: "Decision",
                type: "select",
                required: true,
                options: [
                  ["OFFER", "Offer"],
                  ["CONDITIONAL", "Conditional offer"],
                ],
              },
              { name: "on", label: "Date (today if empty)", type: "date" },
              { name: "conditions", label: "Conditions", maxLength: 500 },
              { name: "scholarship", label: "Scholarship", maxLength: 300 },
            ]}
            onSubmit={({ id, ...v }) => send(`guidance/choices/${id}/status`, "POST", v, "Saved")}
          />
        )}
      </section>

      <section aria-labelledby="documents" className="space-y-2">
        <h3 id="documents" className="font-semibold">
          Documents
        </h3>
        {s.documents.map((d) => (
          <Card key={d.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">
                {label(DOCUMENTS, d.kind)}
                {d.university ? ` for ${d.university}` : ""}
              </span>
              <span className="text-ink-muted block text-xs">
                {[
                  d.assignee ?? "counselling office",
                  `due ${dayText(d.dueOn)}`,
                  d.sentOn && `sent ${dayText(d.sentOn)}`,
                  d.note,
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </span>
            </span>
            <Badge tone={d.status === "SENT" ? "green" : d.status === "DECLINED" ? "red" : "amber"}>
              {label(DOCUMENT_STATUS, d.status)}
            </Badge>
            {d.status !== "SENT" && d.status !== "CANCELLED" && (
              <>
                <Btn
                  size="sm"
                  aria-label={`Sent: ${label(DOCUMENTS, d.kind)}`}
                  onClick={() =>
                    void send(
                      `guidance/documents/${d.id}/status`,
                      "POST",
                      { status: "SENT" },
                      "Marked sent",
                    )
                  }
                >
                  Mark sent
                </Btn>
                <Btn
                  size="sm"
                  variant="ghost"
                  aria-label={`Cancel ${label(DOCUMENTS, d.kind)}`}
                  onClick={() =>
                    void send(
                      `guidance/documents/${d.id}/status`,
                      "POST",
                      { status: "CANCELLED" },
                      "Cancelled",
                    )
                  }
                >
                  Cancel
                </Btn>
              </>
            )}
          </Card>
        ))}
        <RecordForm
          title="Ask for a document"
          submit="Ask"
          fields={[
            {
              name: "kind",
              label: "Document",
              type: "select",
              required: true,
              options: DOCUMENTS,
            },
            {
              name: "choiceId",
              label: "For which application",
              type: "select",
              options: s.choices.map((c) => [c.id, c.university]),
            },
            {
              name: "assignedTo",
              label: "From whom",
              type: "select",
              options: staff.map((p) => [p.id, p.name]),
            },
            { name: "dueOn", label: "Due", type: "date", required: true },
          ]}
          onSubmit={(v) => send(`${base}/documents`, "POST", v, "Asked")}
        />
      </section>

      <section aria-labelledby="tests" className="space-y-2">
        <h3 id="tests" className="font-semibold">
          Tests
        </h3>
        {s.tests.map((t) => (
          <Card key={t.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="flex-1">
              {label(TESTS, t.test)} · {dayText(t.takenOn)} · {t.score ?? "no score yet"}
            </span>
            <Btn
              size="sm"
              variant="ghost"
              aria-label={`Remove ${label(TESTS, t.test)}`}
              onClick={() => void send(`guidance/tests/${t.id}`, "DELETE", undefined, "Removed")}
            >
              Remove
            </Btn>
          </Card>
        ))}
        <RecordForm
          title="Add a test"
          submit="Add test"
          fields={[
            { name: "test", label: "Test", type: "select", required: true, options: TESTS },
            { name: "takenOn", label: "Taken or booked on", type: "date", required: true },
            { name: "score", label: "Score", maxLength: 80 },
          ]}
          onSubmit={(v) => send(`${base}/tests`, "POST", v, "Added")}
        />
      </section>
    </>
  );
}
