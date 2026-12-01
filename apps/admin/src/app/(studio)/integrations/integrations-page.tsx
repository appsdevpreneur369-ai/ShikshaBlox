"use client";

import { useState } from "react";
import {
  Badge,
  Btn,
  Card,
  Empty,
  Field,
  inputCls,
  Loading,
  PageHeader,
  useAction,
} from "@/components/kit";
import { Problem, Tabs, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";

type Home = {
  api: boolean;
  webhooks: boolean;
  export: boolean;
  scopes: Record<string, string>;
  events: string[];
  keys: {
    id: string;
    name: string;
    prefix: string;
    scopes: string[];
    createdAt: string;
    lastUsedAt?: string | null;
    revoked: boolean;
  }[];
  hooks: { id: string; url: string; events: string[]; active: boolean }[];
  deliveries: {
    id: string;
    url: string;
    event: string;
    status: string;
    attempts: number;
    error?: string | null;
    createdAt: string;
  }[];
  connectors: { name: string; use: string; state: string }[];
};
type Issued = { secret: string; home: Home };
type Tab = "keys" | "hooks" | "export" | "connectors";

export function IntegrationsPage() {
  const [tab, setTab] = useState<Tab>("keys");
  const { data, error, setData, reload } = useLoad<Home>("integrations");
  const [secret, setSecret] = useState<{ what: string; value: string } | null>(null);
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  return (
    <div>
      <PageHeader
        title="Integrations"
        subtitle="Connect the school's other systems. Keys and secrets open real school data."
      />
      <Tabs
        tabs={[
          ["keys", "API keys"],
          ["hooks", "Webhooks"],
          ["export", "Export"],
          ["connectors", "Connectors"],
        ]}
        value={tab}
        onChange={(t) => {
          setTab(t);
          setSecret(null);
          reload();
        }}
      />
      {secret && (
        <Card className="mb-4 space-y-2 border-l-4 border-amber-500 p-4 text-sm">
          <p className="font-semibold">Copy this {secret.what} now. It will not be shown again.</p>
          <p data-testid="secret" className="font-mono break-all select-all">
            {secret.value}
          </p>
          <Btn size="sm" onClick={() => setSecret(null)}>
            I have copied it
          </Btn>
        </Card>
      )}
      {tab === "keys" ? (
        <Keys
          d={data}
          onChange={setData}
          onIssued={(r) => {
            setData(r.home);
            setSecret({ what: "key", value: r.secret });
          }}
        />
      ) : tab === "hooks" ? (
        <Hooks
          d={data}
          onChange={setData}
          onIssued={(r) => {
            setData(r.home);
            setSecret({ what: "signing secret", value: r.secret });
          }}
        />
      ) : tab === "export" ? (
        <Export allowed={data.export} />
      ) : (
        <ul className="space-y-2">
          {data.connectors.map((c) => (
            <li key={c.name}>
              <Card className="p-3 text-sm">
                <p className="font-medium">
                  {c.name} · {c.use}
                </p>
                <p className="text-ink-muted">{c.state}</p>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function Checks({
  legend,
  choices,
  value,
  onChange,
}: {
  legend: string;
  choices: [string, string][];
  value: string[];
  onChange: (v: string[]) => void;
}) {
  return (
    <fieldset className="grid gap-1 sm:grid-cols-2">
      <legend className="mb-1 text-sm font-medium">{legend}</legend>
      {choices.map(([k, label]) => (
        <label key={k} className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="size-5"
            checked={value.includes(k)}
            onChange={(e) =>
              onChange(e.target.checked ? [...value, k] : value.filter((x) => x !== k))
            }
          />
          {label}
        </label>
      ))}
    </fieldset>
  );
}

function Keys({
  d,
  onChange,
  onIssued,
}: {
  d: Home;
  onChange: (h: Home) => void;
  onIssued: (r: Issued) => void;
}) {
  const [name, setName] = useState("");
  const [scopes, setScopes] = useState<string[]>([]);
  const { busy, run } = useAction();
  return (
    <div className="space-y-3">
      <Card>
        <form
          className="space-y-3"
          aria-label="New API key"
          onSubmit={async (e) => {
            e.preventDefault();
            const r = await run("key", () =>
              sb<Issued>("integrations/keys", { body: { name, scopes } }),
            );
            if (r) {
              onIssued(r);
              setName("");
              setScopes([]);
            }
          }}
        >
          <Field label="What is the key for?">
            <input
              className={inputCls}
              required
              maxLength={80}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>
          <Checks
            legend="It may read"
            choices={Object.entries(d.scopes)}
            value={scopes}
            onChange={setScopes}
          />
          <Btn type="submit" variant="primary" busy={busy === "key"} disabled={!scopes.length}>
            Create key
          </Btn>
        </form>
      </Card>
      <p className="text-ink-muted text-sm">
        Send the key in the <code>X-Api-Key</code> header to{" "}
        <code>/api/public/v1/integrations/me</code>, <code>students</code>, <code>guardians</code>,{" "}
        <code>attendance?date=</code> or <code>receipts?from=&amp;to=</code>.
      </p>
      {d.keys.map((k) => (
        <Card key={k.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium">{k.name}</span>
            <span className="text-ink-muted block text-xs">
              {k.prefix}… · {k.scopes.join(", ")} ·{" "}
              {k.lastUsedAt ? `last used ${timeText(k.lastUsedAt)}` : "never used"}
            </span>
          </span>
          {k.revoked ? (
            <Badge>Revoked</Badge>
          ) : (
            <Btn
              size="sm"
              variant="danger"
              aria-label={`Revoke ${k.name}`}
              onClick={async () => {
                const r = await run(
                  k.id,
                  () => sb<Home>(`integrations/keys/${k.id}/revoke`, { body: {} }),
                  "Key revoked",
                );
                if (r) onChange(r);
              }}
            >
              Revoke
            </Btn>
          )}
        </Card>
      ))}
    </div>
  );
}

function Hooks({
  d,
  onChange,
  onIssued,
}: {
  d: Home;
  onChange: (h: Home) => void;
  onIssued: (r: Issued) => void;
}) {
  const [url, setUrl] = useState("");
  const [events, setEvents] = useState<string[]>([]);
  const { busy, run } = useAction();
  const change = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Home>(path, { method, body }), ok);
    if (r) onChange(r);
  };
  return (
    <div className="space-y-3">
      <Card>
        <form
          className="space-y-3"
          aria-label="New webhook"
          onSubmit={async (e) => {
            e.preventDefault();
            const r = await run("hook", () =>
              sb<Issued>("integrations/webhooks", { body: { url, events } }),
            );
            if (r) {
              onIssued(r);
              setUrl("");
              setEvents([]);
            }
          }}
        >
          <Field label="Send to (https address)">
            <input
              className={inputCls}
              required
              type="url"
              maxLength={500}
              value={url}
              onChange={(e) => setUrl(e.target.value)}
            />
          </Field>
          <Checks
            legend="When"
            choices={d.events.map((x) => [x, x])}
            value={events}
            onChange={setEvents}
          />
          <Btn type="submit" variant="primary" busy={busy === "hook"} disabled={!events.length}>
            Add webhook
          </Btn>
        </form>
      </Card>
      <p className="text-ink-muted text-sm">
        Each message holds the event and the record&apos;s id, no personal details, and is signed in{" "}
        <code>X-ShikshaBlox-Signature</code>.
      </p>
      {d.hooks.map((h) => (
        <Card key={h.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
          <span className="min-w-40 flex-1">
            <span className="font-medium break-all">{h.url}</span>
            <span className="text-ink-muted block text-xs">{h.events.join(", ")}</span>
          </span>
          <Badge tone={h.active ? "green" : "gray"}>{h.active ? "On" : "Off"}</Badge>
          <Btn
            size="sm"
            aria-label={`${h.active ? "Switch off" : "Switch on"} ${h.url}`}
            onClick={() =>
              void change(`integrations/webhooks/${h.id}`, "PUT", { active: !h.active }, "Saved")
            }
          >
            {h.active ? "Switch off" : "Switch on"}
          </Btn>
          <Btn
            size="sm"
            variant="danger"
            aria-label={`Remove ${h.url}`}
            onClick={() =>
              void change(`integrations/webhooks/${h.id}`, "DELETE", undefined, "Removed")
            }
          >
            Remove
          </Btn>
        </Card>
      ))}
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">Recent deliveries</h2>
        <Btn
          size="sm"
          onClick={() => void change("integrations/webhooks/send", "POST", {}, "Done")}
        >
          Send waiting now
        </Btn>
      </div>
      {d.deliveries.length === 0 && <Empty>Nothing sent yet.</Empty>}
      {d.deliveries.map((x) => (
        <Card key={x.id} className="p-3 text-sm">
          <p className="flex flex-wrap items-center gap-2">
            <span className="font-medium">{x.event}</span>
            <Badge tone={x.status === "SENT" ? "green" : x.status === "FAILED" ? "red" : "amber"}>
              {x.status === "PENDING" ? "Waiting" : x.status === "SENT" ? "Sent" : "Given up"}
            </Badge>
            <span className="text-ink-muted text-xs">
              {timeText(x.createdAt)} · {x.attempts} tries
            </span>
          </p>
          <p className="text-ink-muted text-xs break-all">{x.url}</p>
          {x.error && <p>{x.error}</p>}
        </Card>
      ))}
    </div>
  );
}

function Export({ allowed }: { allowed: boolean }) {
  const [files, setFiles] = useState<Record<string, string> | null>(null);
  const { busy, run } = useAction();
  const save = (name: string, text: string) => {
    const url = URL.createObjectURL(new Blob([text], { type: "text/csv;charset=utf-8" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = name;
    a.click();
    URL.revokeObjectURL(url);
  };
  if (!allowed) return <Empty>The export is available on the Global plan.</Empty>;
  return (
    <Card className="space-y-3 text-sm">
      <p>
        Class lists in the OneRoster 1.1 CSV layout, for learning systems. Check the files against
        the receiving system&apos;s instructions. They contain students&apos; names.
      </p>
      <Btn
        variant="primary"
        busy={busy === "export"}
        onClick={async () => {
          const r = await run("export", () => sb<Record<string, string>>("integrations/oneroster"));
          if (r) setFiles(r);
        }}
      >
        Prepare files
      </Btn>
      {files && (
        <ul className="space-y-1">
          {Object.entries(files).map(([name, text]) => (
            <li key={name} className="flex items-center justify-between gap-2">
              <span>
                {name} · {Math.max(0, text.split("\r\n").length - 2)} rows
              </span>
              <Btn size="sm" aria-label={`Download ${name}`} onClick={() => save(name, text)}>
                Download
              </Btn>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
