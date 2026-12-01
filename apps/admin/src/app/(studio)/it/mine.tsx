"use client";

import { Badge, Btn, Card, Loading, useAction } from "@/components/kit";
import { dayText, options, Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { KIND, PERSONAL, TICKET, type Mine } from "./types";

export function MyIt() {
  const { data, error, setData } = useLoad<Mine>("it/mine");
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Mine>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-4">
      <RecordForm
        title="Ask IT for help"
        submit="Send request"
        fields={[
          { name: "title", label: "What is the problem?", required: true, maxLength: 120 },
          { name: "urgent", label: "It is stopping a lesson or an office task", type: "checkbox" },
          { name: "detail", label: "Detail", type: "textarea", maxLength: 1000 },
        ]}
        onSubmit={(v) => send("it/mine/requests", "POST", v, "Request sent")}
      />
      {data.tickets.map((t) => (
        <Card key={t.id} className="p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">
              {t.number} · {t.title}
            </span>
            <Badge tone={t.status === "RESOLVED" ? "green" : "blue"}>{TICKET[t.status]}</Badge>
          </p>
          {t.reply && <p>{t.reply}</p>}
        </Card>
      ))}
      <h2 className="text-lg font-semibold">School devices with me</h2>
      {data.loans.filter((l) => !l.returnedOn).length === 0 && (
        <p className="text-ink-muted text-sm">None.</p>
      )}
      {data.loans
        .filter((l) => !l.returnedOn)
        .map((l) => (
          <Card key={l.id} className="space-y-2 p-3 text-sm">
            <p className="font-medium">
              {l.tag} · {l.model}
            </p>
            <p className="text-ink-muted text-xs">
              Lent {dayText(l.lentOn)}
              {l.dueOn ? ` · return by ${dayText(l.dueOn)}` : ""} · {l.conditionOut}
            </p>
            {l.acceptedBy ? (
              <Badge tone="green">Accepted</Badge>
            ) : (
              <Btn
                size="sm"
                variant="primary"
                onClick={() => void send(`it/mine/loans/${l.id}/accept`, "POST", {}, "Accepted")}
              >
                I have it and accept the rules
              </Btn>
            )}
          </Card>
        ))}
      <h2 className="text-lg font-semibold">My own devices on the school network</h2>
      {data.personal.map((p) => (
        <Card key={p.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            {p.model} {p.mac}
          </span>
          <Badge tone={p.status === "APPROVED" ? "green" : "amber"}>{PERSONAL[p.status]}</Badge>
          <Btn
            size="sm"
            aria-label={`Remove ${p.model}`}
            onClick={() => void send(`it/mine/personal/${p.id}`, "DELETE", undefined, "Removed")}
          >
            Remove
          </Btn>
        </Card>
      ))}
      {data.policy ? (
        <>
          <Card className="p-3 text-sm">
            <details>
              <summary className="cursor-pointer font-semibold">Device rules</summary>
              <p className="mt-2 whitespace-pre-wrap">{data.policy.body}</p>
            </details>
          </Card>
          <RecordForm
            title="Register my own device"
            submit="Register"
            initial={{ kind: "LAPTOP" }}
            fields={[
              {
                name: "kind",
                label: "Kind",
                type: "select",
                required: true,
                options: options(KIND).filter(([k]) =>
                  ["LAPTOP", "TABLET", "PHONE", "OTHER"].includes(k),
                ),
              },
              { name: "model", label: "Make and model", required: true, maxLength: 120 },
              { name: "mac", label: "MAC address (optional)", maxLength: 17 },
              { name: "accept", label: "I accept the device rules", type: "checkbox" },
            ]}
            onSubmit={(v) => send("it/mine/personal", "POST", v, "Registered")}
          />
        </>
      ) : (
        <p className="text-ink-muted text-sm">The school has not published device rules yet.</p>
      )}
    </div>
  );
}
