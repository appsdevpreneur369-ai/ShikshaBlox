"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import type { Home, Send } from "./types";

export function Policies({ h, send }: { h: Home; send: Send }) {
  const [editing, setEditing] = useState<string | null>(null);
  return (
    <div className="space-y-3">
      {h.policies.length === 0 && <Empty>No group policies yet.</Empty>}
      {h.policies.map((p) => {
        const mine = h.group?.id === p.groupId;
        return (
          <Card key={p.id} className="space-y-2 p-4 text-sm">
            <p className="flex flex-wrap items-center gap-2">
              <span className="font-semibold">
                {p.title} · version {p.version}
              </span>
              {mine ? (
                <Badge tone="blue">{p.adoptions} schools adopted this version</Badge>
              ) : p.adoptedVersion === p.version ? (
                <Badge tone="green">Adopted</Badge>
              ) : (
                <Badge tone="amber">{p.adoptedVersion ? "New version" : "Not yet adopted"}</Badge>
              )}
            </p>
            <details>
              <summary className="text-primary cursor-pointer font-semibold">Read</summary>
              <p className="mt-2 whitespace-pre-wrap">{p.body}</p>
            </details>
            {mine ? (
              editing === p.id ? (
                <RecordForm
                  submit="Publish new version"
                  initial={p}
                  fields={[
                    { name: "body", label: "Policy text", type: "textarea", required: true },
                  ]}
                  onSubmit={async (v) => {
                    if (await send(`group/policies/${p.id}`, "PUT", v, "Published"))
                      setEditing(null);
                  }}
                  onCancel={() => setEditing(null)}
                />
              ) : (
                <Btn size="sm" aria-label={`Revise ${p.title}`} onClick={() => setEditing(p.id)}>
                  Revise
                </Btn>
              )
            ) : (
              <RecordForm
                key={`${p.id}-${p.adoptedVersion}`}
                submit="Adopt this version"
                initial={{ note: p.localNote }}
                fields={[
                  {
                    name: "note",
                    label: "How we apply it here (optional)",
                    type: "textarea",
                    maxLength: 2000,
                  },
                ]}
                onSubmit={(v) => send(`group/policies/${p.id}/adopt`, "POST", v, "Adopted")}
              />
            )}
          </Card>
        );
      })}
      {h.group && (
        <RecordForm
          title="New group policy"
          submit="Publish"
          fields={[
            { name: "title", label: "Title", required: true, maxLength: 120, wide: true },
            { name: "body", label: "Policy text", type: "textarea", required: true },
          ]}
          onSubmit={(v) => send("group/policies", "POST", v, "Published")}
        />
      )}
    </div>
  );
}
