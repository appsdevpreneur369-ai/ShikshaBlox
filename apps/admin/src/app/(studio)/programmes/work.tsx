"use client";

import { useState } from "react";
import { Badge, Btn, Card } from "@/components/kit";
import { dayText, RecordForm, type FieldDef, type Values } from "@/components/forms";
import {
  OUTCOMES,
  PROJECT_KINDS,
  PROJECT_STATUS,
  STRANDS,
  type Activity,
  type Home,
  type Profile,
  type Send,
} from "./types";

const label = (list: [string, string][], code: string) =>
  list.find(([k]) => k === code)?.[1] ?? code;

const staff = (home: Home): FieldDef => ({
  name: "supervisorId",
  label: "Supervisor",
  type: "select",
  options: home.teachers.map((t) => [t.id, t.name]),
});

export function Projects({ p, home, send }: { p: Profile; home: Home; send: Send }) {
  const [noting, setNoting] = useState<string | null>(null);
  return (
    <section aria-labelledby="projects" className="space-y-2">
      <h3 id="projects" className="font-semibold">
        Projects
      </h3>
      {p.projects.map((x) => (
        <Card key={x.id} className="space-y-2 p-3 text-sm">
          <p className="font-medium">
            {label(PROJECT_KINDS, x.kind)}: {x.title}
          </p>
          <p className="text-ink-muted text-xs">
            {[x.supervisor, x.dueOn && `due ${dayText(x.dueOn)}`, x.grade && `grade ${x.grade}`]
              .filter(Boolean)
              .join(" · ")}
          </p>
          {x.notes.map((n, i) => (
            <p key={i} className="text-xs">
              {dayText(n.notedOn)} · {n.by ?? "Staff"}: {n.note}
            </p>
          ))}
          <RecordForm
            key={`${x.status}-${x.grade}`}
            title={`Progress of ${x.title}`}
            submit="Save progress"
            initial={x}
            fields={[
              {
                name: "status",
                label: "Status",
                type: "select",
                required: true,
                options: PROJECT_STATUS,
              },
              { name: "grade", label: "Grade (when assessed)", maxLength: 20 },
            ]}
            onSubmit={async (v) => {
              await send(`programmes/projects/${x.id}/status`, "POST", v, "Saved");
            }}
          />
          {noting === x.id ? (
            <RecordForm
              submit="Save note"
              fields={[
                {
                  name: "note",
                  label: "Meeting or reflection note",
                  type: "textarea",
                  required: true,
                  maxLength: 2000,
                },
              ]}
              onSubmit={async (v) => {
                if (await send(`programmes/projects/${x.id}/notes`, "POST", v, "Note saved"))
                  setNoting(null);
              }}
              onCancel={() => setNoting(null)}
            />
          ) : (
            <Btn size="sm" aria-label={`Add a note to ${x.title}`} onClick={() => setNoting(x.id)}>
              Add a note
            </Btn>
          )}
        </Card>
      ))}
      {home.coordinator && (
        <RecordForm
          title="New project"
          submit="Add project"
          fields={[
            { name: "kind", label: "Kind", type: "select", required: true, options: PROJECT_KINDS },
            { name: "title", label: "Title or question", required: true, maxLength: 200 },
            staff(home),
            { name: "dueOn", label: "Due", type: "date" },
          ]}
          onSubmit={(v) =>
            send("programmes/projects", "POST", { ...v, studentId: p.learner.studentId }, "Added")
          }
        />
      )}
    </section>
  );
}

const flags = (a?: Activity) => ({
  ...Object.fromEntries(STRANDS.map(([k]) => [k, a?.strands.includes(k) ?? false])),
  ...Object.fromEntries(
    OUTCOMES.map((_, i) => [`o${i + 1}`, a?.outcomes.includes(i + 1) ?? false]),
  ),
});

function body(v: Values, studentId: string) {
  return {
    studentId,
    title: v.title,
    startsOn: v.startsOn,
    endsOn: v.endsOn,
    supervisorId: v.supervisorId ?? null,
    reflection: v.reflection,
    strands: STRANDS.map(([k]) => k).filter((k) => v[k]),
    outcomes: OUTCOMES.map((_, i) => i + 1).filter((n) => v[`o${n}`]),
  };
}

export function Activities({ p, home, send }: { p: Profile; home: Home; send: Send }) {
  const [editing, setEditing] = useState<Activity | "new" | null>(null);
  const fields: FieldDef[] = [
    { name: "title", label: "Activity", required: true, maxLength: 200, wide: true },
    { name: "startsOn", label: "From", type: "date", required: true },
    { name: "endsOn", label: "To", type: "date" },
    ...STRANDS.map(([k, l]) => ({ name: k, label: l, type: "checkbox" as const })),
    ...OUTCOMES.map((l, i) => ({
      name: `o${i + 1}`,
      label: `Outcome: ${l}`,
      type: "checkbox" as const,
    })),
    ...(home.coordinator ? [staff(home)] : []),
    { name: "reflection", label: "Student's reflection", type: "textarea", maxLength: 4000 },
  ];
  return (
    <section aria-labelledby="service" className="space-y-2">
      <h3 id="service" className="font-semibold">
        Creativity, activity and service
      </h3>
      {p.activities.map((a) => (
        <Card key={a.id} className="space-y-1 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">{a.title}</span>
            <Badge
              tone={a.status === "COMPLETED" ? "green" : a.status === "APPROVED" ? "blue" : "amber"}
            >
              {a.status === "COMPLETED"
                ? "Signed off"
                : a.status === "APPROVED"
                  ? "Approved"
                  : "Proposed"}
            </Badge>
          </p>
          <p className="text-ink-muted text-xs">
            {a.strands.map((s) => label(STRANDS, s)).join(", ")} · from {dayText(a.startsOn)}
            {a.supervisor ? ` · ${a.supervisor}` : ""}
          </p>
          {a.outcomes.length > 0 && (
            <p className="text-xs">Outcomes: {a.outcomes.map((n) => OUTCOMES[n - 1]).join(", ")}</p>
          )}
          {a.reflection && <p className="whitespace-pre-wrap">{a.reflection}</p>}
          <div className="flex flex-wrap gap-2">
            {a.status !== "COMPLETED" && (
              <>
                <Btn size="sm" aria-label={`Change ${a.title}`} onClick={() => setEditing(a)}>
                  Change
                </Btn>
                <Btn
                  size="sm"
                  variant="success"
                  aria-label={`${a.status === "PROPOSED" ? "Approve" : "Sign off"} ${a.title}`}
                  onClick={() =>
                    void send(
                      `programmes/activities/${a.id}/${a.status === "PROPOSED" ? "approve" : "complete"}`,
                      "POST",
                      {},
                      "Saved",
                    )
                  }
                >
                  {a.status === "PROPOSED" ? "Approve" : "Sign off"}
                </Btn>
              </>
            )}
            {a.status === "COMPLETED" && home.coordinator && (
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Reopen ${a.title}`}
                onClick={() =>
                  void send(`programmes/activities/${a.id}/reopen`, "POST", {}, "Reopened")
                }
              >
                Reopen
              </Btn>
            )}
          </div>
        </Card>
      ))}
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save activity"
          initial={editing === "new" ? flags() : { ...editing, ...flags(editing) }}
          fields={fields}
          onSubmit={async (v) => {
            const ok = await send(
              editing === "new" ? "programmes/activities" : `programmes/activities/${editing.id}`,
              editing === "new" ? "POST" : "PUT",
              body(v, p.learner.studentId),
              "Saved",
            );
            if (ok) setEditing(null);
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn size="sm" onClick={() => setEditing("new")}>
          Add an activity
        </Btn>
      )}
    </section>
  );
}
