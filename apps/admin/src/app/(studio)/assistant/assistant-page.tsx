"use client";

import { useState } from "react";
import { Badge, Btn, Card, inputCls, Loading, PageHeader, useAction } from "@/components/kit";
import {
  Problem,
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
  type Pupil,
} from "@/components/forms";
import { sb } from "@/lib/studio";

type Draft = {
  id: string;
  task: string;
  student?: string | null;
  evidence: string[];
  draft: string;
  finalText?: string | null;
  status: "DRAFT" | "APPROVED" | "DISCARDED";
  provider: string;
  createdAt: string;
};
type Home = {
  settings: { enabled: boolean; monthlyLimit: number };
  usedThisMonth: number;
  provider: string;
  tasks: string[];
  mine: Draft[];
};

const TASK: Record<string, string> = {
  NOTICE: "Notice to families",
  PARENT_MESSAGE: "Message to a parent",
  REPORT_COMMENT: "Report card comment",
  LESSON_OUTLINE: "Lesson outline",
};

export function AssistantPage({ manage }: { manage: boolean }) {
  const { data, error, setData } = useLoad<Home>("assistant");
  const [task, setTask] = useState("NOTICE");
  const [pupil, setPupil] = useState<Pupil | null>(null);
  const { run } = useAction();
  if (!data) return error ? <Problem text={error} /> : <Loading />;
  const comment = task === "REPORT_COMMENT";
  return (
    <div className="space-y-4">
      <PageHeader
        title="Drafting help"
        subtitle="A draft is a starting point. You check it, change it and approve it; nothing is sent from here."
      />
      <Card className="space-y-1 p-3 text-sm">
        <p>
          Writer in use: <strong>{data.provider}</strong>. No outside AI service is connected.
        </p>
        <p className="text-ink-muted">
          {data.usedThisMonth} of {data.settings.monthlyLimit} drafts used this month
          {data.settings.enabled ? "" : " · switched off by the school"}
        </p>
      </Card>
      <Card className="space-y-3">
        <label className="block text-sm font-medium">
          What do you need?
          <select
            className={`${inputCls} mt-1`}
            value={task}
            onChange={(e) => setTask(e.target.value)}
          >
            {data.tasks.map((k) => (
              <option key={k} value={k}>
                {TASK[k]}
              </option>
            ))}
          </select>
        </label>
        {comment && (
          <>
            <PupilPicker onPick={setPupil} />
            {pupil && <p className="text-sm font-medium">About {pupil.name}</p>}
          </>
        )}
      </Card>
      <RecordForm
        key={task}
        submit="Write a draft"
        initial={{ tone: "FRIENDLY" }}
        fields={[
          {
            name: "points",
            label:
              task === "LESSON_OUTLINE"
                ? "Topic on the first line, then the points to teach"
                : comment
                  ? "Your own points (optional)"
                  : "Your points, one per line",
            type: "textarea",
            required: !comment,
            maxLength: 2000,
          },
          {
            name: "tone",
            label: "Tone",
            type: "select",
            required: true,
            options: [
              ["FRIENDLY", "Friendly"],
              ["FORMAL", "Formal"],
            ],
          },
        ]}
        onSubmit={async (v) => {
          const r = await run("ask", () =>
            sb<Home>("assistant/drafts", {
              body: { ...v, task, studentId: comment ? (pupil?.id ?? null) : null },
            }),
          );
          if (r) setData(r);
          return r !== undefined;
        }}
      />
      {data.mine.map((d) => (
        <DraftCard key={d.id} d={d} onChange={setData} />
      ))}
      {manage && (
        <RecordForm
          key={`${data.settings.enabled}-${data.settings.monthlyLimit}`}
          title="School settings"
          submit="Save settings"
          initial={data.settings}
          fields={[
            {
              name: "monthlyLimit",
              label: "Drafts allowed each month",
              type: "number",
              required: true,
            },
            { name: "enabled", label: "Staff may use drafting help", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            const r = await run(
              "settings",
              () => sb<Home>("assistant/settings", { method: "PUT", body: v }),
              "Saved",
            );
            if (r) setData(r);
          }}
        />
      )}
    </div>
  );
}

function DraftCard({ d, onChange }: { d: Draft; onChange: (h: Home) => void }) {
  const [text, setText] = useState(d.finalText ?? d.draft);
  const [copied, setCopied] = useState(false);
  const { busy, run } = useAction();
  const decide = async (approve: boolean) => {
    const r = await run(
      d.id,
      () => sb<Home>(`assistant/drafts/${d.id}`, { body: { approve, text } }),
      approve ? "Approved" : "Discarded",
    );
    if (r) onChange(r);
  };
  return (
    <Card className="space-y-2 p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-medium">
          {TASK[d.task]}
          {d.student ? ` · ${d.student}` : ""}
        </span>
        <Badge tone={d.status === "APPROVED" ? "green" : d.status === "DRAFT" ? "amber" : "gray"}>
          {d.status === "DRAFT" ? "To check" : d.status === "APPROVED" ? "Approved" : "Discarded"}
        </Badge>
        <span className="text-ink-muted text-xs">{timeText(d.createdAt)}</span>
      </p>
      {d.evidence.length > 0 && (
        <div className="text-ink-muted text-xs">
          Based on these records:
          <ul className="list-disc pl-5">
            {d.evidence.map((e) => (
              <li key={e}>{e}</li>
            ))}
          </ul>
        </div>
      )}
      {d.status === "DRAFT" ? (
        <>
          <textarea
            className={inputCls}
            rows={8}
            aria-label={`Draft: ${TASK[d.task]}`}
            maxLength={8000}
            value={text}
            onChange={(e) => setText(e.target.value)}
          />
          <div className="flex gap-2">
            <Btn
              size="sm"
              variant="success"
              busy={busy === d.id}
              disabled={!text.trim()}
              onClick={() => void decide(true)}
            >
              Approve this wording
            </Btn>
            <Btn size="sm" onClick={() => void decide(false)}>
              Discard
            </Btn>
          </div>
        </>
      ) : (
        d.status === "APPROVED" && (
          <>
            <p className="whitespace-pre-wrap">{d.finalText}</p>
            <Btn
              size="sm"
              onClick={async () => {
                await navigator.clipboard.writeText(d.finalText ?? "");
                setCopied(true);
              }}
            >
              {copied ? "Copied" : "Copy"}
            </Btn>
          </>
        )
      )}
    </Card>
  );
}
