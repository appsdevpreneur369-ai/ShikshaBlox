"use client";

import { Badge, Card, useAction } from "@/components/kit";
import { options, RecordForm, timeText } from "@/components/forms";
import { sb } from "@/lib/studio";
import { CATEGORY, PRIORITY, TICKET, type Home, type Ticket } from "./types";

export function TicketCard({ t, children }: { t: Ticket; children?: React.ReactNode }) {
  return (
    <Card className="space-y-2 p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">
          {t.number} · {t.title}
        </span>
        <Badge tone={t.status === "RESOLVED" ? "green" : t.overdue ? "red" : "blue"}>
          {t.overdue ? "Overdue" : TICKET[t.status]}
        </Badge>
      </p>
      <p className="text-ink-muted text-xs">
        {t.location} · {CATEGORY[t.category]} · due {timeText(t.dueAt)}
        {t.raisedBy ? ` · from ${t.raisedBy}` : ""}
        {t.assignee ? ` · ${t.assignee}` : ""}
        {t.vendor ? ` · ${t.vendor}` : ""}
      </p>
      {t.detail && <p>{t.detail}</p>}
      {t.notes.map((n) => (
        <p key={n.writtenAt} className="border-l-2 border-black/10 pl-2">
          {n.body}
          <span className="text-ink-muted block text-xs">
            {n.author} · {timeText(n.writtenAt)}
          </span>
        </p>
      ))}
      {children}
    </Card>
  );
}

export function Report({ home, onChange }: { home: Home; onChange: (h: Home) => void }) {
  const { run } = useAction();
  return (
    <div className="space-y-3">
      <RecordForm
        title="Report something broken or unsafe"
        submit="Send"
        initial={{ priority: "NORMAL" }}
        fields={[
          { name: "title", label: "What is wrong?", required: true, maxLength: 120 },
          { name: "location", label: "Where?", required: true, maxLength: 120 },
          {
            name: "category",
            label: "Kind",
            type: "select",
            required: true,
            options: options(CATEGORY),
          },
          {
            name: "priority",
            label: "How soon?",
            type: "select",
            required: true,
            options: options(PRIORITY),
          },
          { name: "detail", label: "Detail", type: "textarea", maxLength: 1000 },
        ]}
        onSubmit={async (v) => {
          const r = await run("report", () => sb<Home>("facilities/requests", { body: v }), "Sent");
          if (r) onChange(r);
          return r !== undefined;
        }}
      />
      {home.mine.map((t) => (
        <TicketCard key={t.id} t={t} />
      ))}
    </div>
  );
}
