"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import {
  dayText,
  options,
  Problem,
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { CONDITION, KIND, PERSONAL, TICKET, type Desk as Data, type Device } from "./types";

type Send = (path: string, body: unknown, ok: string, method?: string) => Promise<boolean>;

export function Desk({ view }: { view: "requests" | "devices" | "personal" | "rules" }) {
  const { data, error, setData } = useLoad<Data>("it");
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, body, ok, method) => {
    const r = await run(path, () => sb<Data>(path, { method: method ?? "POST", body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  if (view === "requests") return <Requests data={data} send={send} />;
  if (view === "devices") return <Devices data={data} send={send} />;
  if (view === "personal")
    return (
      <div className="space-y-2">
        {data.personal.length === 0 && <Empty>No personal devices registered.</Empty>}
        {data.personal.map((p) => (
          <Card key={p.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">
                {p.owner} · {p.model}
              </span>
              <span className="text-ink-muted block text-xs">
                {p.student ? "Student" : "Staff"} · {KIND[p.kind]} {p.mac} · rules accepted by{" "}
                {p.acceptedBy}
              </span>
            </span>
            <Badge tone={p.status === "APPROVED" ? "green" : "amber"}>{PERSONAL[p.status]}</Badge>
            {p.status !== "APPROVED" && (
              <Btn
                size="sm"
                aria-label={`Allow ${p.model} of ${p.owner}`}
                onClick={() => void send(`it/personal/${p.id}`, { status: "APPROVED" }, "Allowed")}
              >
                Allow
              </Btn>
            )}
            {p.status !== "BLOCKED" && (
              <Btn
                size="sm"
                aria-label={`Block ${p.model} of ${p.owner}`}
                onClick={() => void send(`it/personal/${p.id}`, { status: "BLOCKED" }, "Blocked")}
              >
                Block
              </Btn>
            )}
          </Card>
        ))}
      </div>
    );
  return (
    <RecordForm
      key={data.policy?.version ?? 0}
      title={data.policy ? `Device rules, version ${data.policy.version}` : "Device rules"}
      submit="Publish as a new version"
      initial={{ body: data.policy?.body }}
      fields={[{ name: "body", label: "Rules", type: "textarea", required: true }]}
      onSubmit={async (v) => {
        await send("it/policy", v, "Published");
      }}
    />
  );
}

function Requests({ data, send }: { data: Data; send: Send }) {
  const [answering, setAnswering] = useState<string | null>(null);
  if (data.tickets.length === 0) return <Empty>No requests.</Empty>;
  return (
    <div className="space-y-2">
      {data.tickets.map((t) => (
        <Card key={t.id} className="space-y-2 p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">
              {t.number} · {t.title}
            </span>
            {t.urgent && t.status !== "RESOLVED" && <Badge tone="red">Urgent</Badge>}
            <Badge tone={t.status === "RESOLVED" ? "green" : "blue"}>{TICKET[t.status]}</Badge>
          </p>
          <p className="text-ink-muted text-xs">
            {t.raisedBy} · {timeText(t.raisedAt)}
          </p>
          {t.detail && <p>{t.detail}</p>}
          {t.reply && <p>Reply: {t.reply}</p>}
          {answering === t.id ? (
            <RecordForm
              submit="Save"
              initial={{ status: "RESOLVED" }}
              fields={[
                {
                  name: "status",
                  label: "Status",
                  type: "select",
                  required: true,
                  options: options(TICKET),
                },
                { name: "reply", label: "Reply", maxLength: 1000, wide: true },
              ]}
              onSubmit={async (v) => {
                if (await send(`it/requests/${t.id}`, v, "Saved")) setAnswering(null);
              }}
              onCancel={() => setAnswering(null)}
            />
          ) : (
            t.status !== "RESOLVED" && (
              <Btn size="sm" aria-label={`Answer ${t.number}`} onClick={() => setAnswering(t.id)}>
                Answer
              </Btn>
            )
          )}
        </Card>
      ))}
    </div>
  );
}

function Devices({ data, send }: { data: Data; send: Send }) {
  const [editing, setEditing] = useState<Device | "new" | null>(null);
  const [lending, setLending] = useState<Device | null>(null);
  const [student, setStudent] = useState<{ id: string; name: string } | null>(null);
  const [returning, setReturning] = useState<string | null>(null);
  return (
    <div className="space-y-3">
      {editing ? (
        <RecordForm
          key={editing === "new" ? "new" : editing.id}
          submit="Save device"
          initial={editing === "new" ? { kind: "TABLET", condition: "WORKING" } : editing}
          fields={[
            { name: "tag", label: "Tag number", required: true, maxLength: 30 },
            { name: "kind", label: "Kind", type: "select", required: true, options: options(KIND) },
            { name: "model", label: "Make and model", required: true, maxLength: 120 },
            { name: "serial", label: "Serial number", maxLength: 80 },
            { name: "warrantyUntil", label: "Warranty until", type: "date" },
            {
              name: "condition",
              label: "Condition",
              type: "select",
              required: true,
              options: options(CONDITION),
            },
            { name: "note", label: "Note", maxLength: 500, wide: true },
          ]}
          onSubmit={async (v) => {
            const ok = await send(
              editing === "new" ? "it/devices" : `it/devices/${editing.id}`,
              v,
              "Saved",
              editing === "new" ? "POST" : "PUT",
            );
            if (ok) setEditing(null);
          }}
          onCancel={() => setEditing(null)}
        />
      ) : (
        <Btn variant="primary" onClick={() => setEditing("new")}>
          Register a device
        </Btn>
      )}
      {data.devices.map((d) => {
        const loan = data.openLoans.find((l) => l.deviceId === d.id);
        return (
          <Card key={d.id} className="space-y-2 p-3 text-sm">
            <div className="flex flex-wrap items-center gap-2">
              <span className="min-w-40 flex-1">
                <span className="font-medium">
                  {d.tag} · {d.model}
                </span>
                <span className="text-ink-muted block text-xs">
                  {loan
                    ? `With ${loan.borrower}${loan.dueOn ? ` until ${dayText(loan.dueOn)}` : ""}${loan.acceptedBy ? " · accepted" : " · not yet accepted"}`
                    : CONDITION[d.condition]}
                </span>
              </span>
              {loan?.overdue && <Badge tone="red">Overdue</Badge>}
              <Btn size="sm" aria-label={`Change ${d.tag}`} onClick={() => setEditing(d)}>
                Change
              </Btn>
              {loan ? (
                <Btn
                  size="sm"
                  variant="success"
                  aria-label={`Return ${d.tag}`}
                  onClick={() => setReturning(loan.id)}
                >
                  Returned
                </Btn>
              ) : (
                d.condition === "WORKING" && (
                  <Btn
                    size="sm"
                    variant="primary"
                    aria-label={`Lend ${d.tag}`}
                    onClick={() => {
                      setStudent(null);
                      setLending(d);
                    }}
                  >
                    Lend
                  </Btn>
                )
              )}
            </div>
            {loan && returning === loan.id && (
              <RecordForm
                submit="Record return"
                initial={{ condition: "WORKING" }}
                fields={[
                  { name: "conditionIn", label: "How it came back", required: true },
                  {
                    name: "condition",
                    label: "Device is now",
                    type: "select",
                    required: true,
                    options: options(CONDITION),
                  },
                ]}
                onSubmit={async (v) => {
                  if (await send(`it/loans/${loan.id}/return`, v, "Returned")) setReturning(null);
                }}
                onCancel={() => setReturning(null)}
              />
            )}
            {lending?.id === d.id && !loan && (
              <div className="space-y-2">
                <PupilPicker label="Lend to a student" onPick={setStudent} />
                {student && <p className="font-medium">To {student.name}</p>}
                <RecordForm
                  key={student?.id ?? "staff"}
                  submit="Lend device"
                  fields={[
                    ...(student
                      ? []
                      : [
                          {
                            name: "userId",
                            label: "Or a staff member",
                            type: "select" as const,
                            required: true,
                            options: data.staff.map((s) => [s.userId, s.name] as const),
                          },
                        ]),
                    { name: "dueOn", label: "Return by", type: "date" },
                    { name: "conditionOut", label: "Condition and accessories", required: true },
                  ]}
                  onSubmit={async (v) => {
                    if (
                      await send(
                        `it/devices/${d.id}/lend`,
                        { ...v, studentId: student?.id ?? null },
                        "Lent",
                      )
                    )
                      setLending(null);
                  }}
                  onCancel={() => setLending(null)}
                />
              </div>
            )}
          </Card>
        );
      })}
    </div>
  );
}
