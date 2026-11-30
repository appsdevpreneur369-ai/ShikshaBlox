"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { ArrowLeft, Download, Trash2 } from "lucide-react";
import {
  Badge,
  Btn,
  Card,
  Empty,
  Field,
  Loading,
  PageHeader,
  inputCls,
  useAction,
} from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { AppraisalSheet, type Actions, type Mode } from "../../growth/appraisal-sheet";
import { TrainingForm } from "../../growth/training-form";
import {
  RECORD_LABEL,
  STAGE_LABEL,
  STANDING_LABEL,
  day,
  type Appraisal,
  type Me,
  type Ref,
} from "../../growth/types";

export function MyGrowth() {
  const [me, setMe] = useState<Me | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [open, setOpen] = useState<{ a: Appraisal; mode: Mode } | null>(null);
  const [adding, setAdding] = useState(false);
  const [peer, setPeer] = useState<Record<string, { strengths: string; suggestions: string }>>({});
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    try {
      setMe(await sb<Me>("my-growth"));
    } catch (e) {
      setMessage(
        e instanceof StudioError && e.status === 403
          ? "Training and appraisal are not part of your school's plan yet."
          : e instanceof Error
            ? e.message
            : "Something went wrong.",
      );
    }
  }, []);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  const back = (
    <Link href="/my-work" className="text-primary inline-block text-sm font-semibold underline">
      Back to My work
    </Link>
  );
  if (message)
    return (
      <div className="space-y-4">
        <PageHeader title="My training and appraisal" />
        <Empty>{message}</Empty>
        {back}
      </div>
    );
  if (!me) return <Loading />;

  if (open) {
    const { a, mode } = open;
    const send = async (key: string, path: string, body: unknown, ok: string, method = "PUT") => {
      const x = await run(key, () => sb<Appraisal>(path, { method, body }), ok);
      if (x) setOpen({ a: x, mode });
      return !!x;
    };
    const actions: Actions = {
      saveSelf: (body) => send("self", `my-growth/appraisals/${a.id}/self`, body, "Saved"),
      saveReview: (body) => send("review", `my-growth/reviews/${a.id}`, body, "Saved"),
      addGoal: (body) =>
        send("goal", `my-growth/appraisals/${a.id}/goals`, body, "Goal added", "POST"),
      updateGoal: (goalId, body) => send("goal", `my-growth/goals/${goalId}`, body, "Saved"),
      acknowledge: (comment) =>
        send("ack", `my-growth/appraisals/${a.id}/acknowledge`, { comment }, "Signed off", "POST"),
    };
    return (
      <div className="space-y-4">
        <Btn
          size="sm"
          variant="ghost"
          onClick={() => {
            setOpen(null);
            void load();
          }}
        >
          <ArrowLeft className="size-4" aria-hidden /> My training and appraisal
        </Btn>
        {/* A new sheet whenever something is sent, so the boxes show what was saved. */}
        <AppraisalSheet
          key={`${a.id}-${a.stage}`}
          a={a}
          mode={mode}
          actions={actions}
          busy={busy}
        />
      </div>
    );
  }

  const openOne = async (r: Ref, mode: Mode) => {
    const a = await run("open", () =>
      sb<Appraisal>(
        mode === "reviewer" ? `my-growth/reviews/${r.id}` : `my-growth/appraisals/${r.id}`,
      ),
    );
    if (a) setOpen({ a, mode });
  };
  const list = (title: string, rows: Ref[], mode: Mode, action: string) =>
    rows.length > 0 && (
      <Card className="space-y-2">
        <h2 className="font-semibold">{title}</h2>
        <ul className="divide-y divide-black/5 text-sm">
          {rows.map((r) => (
            <li key={r.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>
                {mode === "reviewer" ? `${r.person} · ` : ""}
                {r.cycle}
                <span className="text-ink-muted block text-xs">{STAGE_LABEL[r.stage]}</span>
              </span>
              <Btn
                size="sm"
                aria-label={`${action}: ${mode === "reviewer" ? r.person : r.cycle}`}
                onClick={() => void openOne(r, mode)}
              >
                {action}
              </Btn>
            </li>
          ))}
        </ul>
      </Card>
    );

  return (
    <div className="space-y-5">
      <PageHeader
        title="My training and appraisal"
        subtitle={`${me.verifiedHours} of ${me.targetHours} verified hours since ${day(me.yearFrom)}`}
      />
      {back}
      {list("My appraisals", me.appraisals, "staff", "Open")}
      {list("Reviews I owe", me.reviews, "reviewer", "Review")}
      {me.peerRequests.length > 0 && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Comments asked of me</h2>
          <ul className="space-y-3">
            {me.peerRequests.map((r) => {
              const v = peer[r.id] ?? { strengths: "", suggestions: "" };
              return (
                <li key={r.id} className="space-y-2 rounded-xl bg-black/[0.02] p-3 text-sm">
                  <p className="font-medium">
                    {r.person} · {r.cycle}
                  </p>
                  <p className="text-ink-muted text-xs">
                    The person sees comments without names. The reviewer and HR office see who wrote
                    them.
                  </p>
                  <Field label={`What goes well for ${r.person}`}>
                    <textarea
                      className={inputCls}
                      rows={2}
                      maxLength={2000}
                      value={v.strengths}
                      onChange={(e) =>
                        setPeer({ ...peer, [r.id]: { ...v, strengths: e.target.value } })
                      }
                    />
                  </Field>
                  <Field label={`What ${r.person} could try`}>
                    <textarea
                      className={inputCls}
                      rows={2}
                      maxLength={2000}
                      value={v.suggestions}
                      onChange={(e) =>
                        setPeer({ ...peer, [r.id]: { ...v, suggestions: e.target.value } })
                      }
                    />
                  </Field>
                  <Btn
                    size="sm"
                    variant="primary"
                    disabled={!v.strengths.trim() && !v.suggestions.trim()}
                    aria-label={`Send comment about ${r.person}`}
                    onClick={async () => {
                      const x = await run(
                        "peer",
                        () => sb<Me>(`my-growth/peer/${r.id}`, { body: v }),
                        "Sent",
                      );
                      if (x) setMe(x);
                    }}
                  >
                    Send comment
                  </Btn>
                </li>
              );
            })}
          </ul>
        </Card>
      )}
      {!me.staffRecord ? (
        <Empty>
          Your sign-in is not linked to a staff record, so training cannot be recorded for you.
        </Empty>
      ) : (
        <>
          {me.due.length > 0 && (
            <Card className="space-y-2">
              <h2 className="font-semibold">Required training to do</h2>
              <ul className="space-y-1 text-sm">
                {me.due.map((d) => (
                  <li key={d.courseId} className="flex flex-wrap justify-between gap-2">
                    <span>{d.course}</span>
                    <Badge tone={d.standing === "EXPIRING" ? "amber" : "red"}>
                      {STANDING_LABEL[d.standing]}
                      {d.expiresOn ? ` · ${day(d.expiresOn)}` : ""}
                    </Badge>
                  </li>
                ))}
              </ul>
            </Card>
          )}
          <Card className="space-y-3">
            <h2 className="font-semibold">My training</h2>
            {adding ? (
              <TrainingForm
                courses={me.courses}
                busy={busy === "add"}
                saveLabel="Send for checking"
                onCancel={() => setAdding(false)}
                onSave={async (body) => {
                  const x = await run(
                    "add",
                    () => sb<Me>("my-growth/training", { body }),
                    "Sent to the HR office",
                  );
                  if (x) {
                    setMe(x);
                    setAdding(false);
                  }
                }}
              />
            ) : (
              <Btn size="sm" onClick={() => setAdding(true)}>
                Add training I attended
              </Btn>
            )}
            <ul className="divide-y divide-black/5 text-sm">
              {me.records.map((r) => (
                <li key={r.id} className="space-y-1 py-2">
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <span>
                      {r.title}
                      <span className="text-ink-muted block text-xs">
                        {day(r.completedOn)} · {r.hours} hours
                        {r.expiresOn ? ` · valid to ${day(r.expiresOn)}` : ""}
                        {r.decisionNote ? ` · ${r.decisionNote}` : ""}
                      </span>
                    </span>
                    <Badge
                      tone={
                        r.status === "VERIFIED" ? "green" : r.status === "PENDING" ? "amber" : "red"
                      }
                    >
                      {RECORD_LABEL[r.status]}
                    </Badge>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {r.fileName && (
                      <Btn
                        size="sm"
                        variant="ghost"
                        aria-label={`My certificate for ${r.title}`}
                        onClick={async () => {
                          const x = await run("file", () =>
                            sb<{ url: string }>(`my-growth/training/${r.id}/certificate`),
                          );
                          if (x) window.location.assign(x.url);
                        }}
                      >
                        <Download className="size-4" aria-hidden /> Certificate
                      </Btn>
                    )}
                    {r.status !== "VERIFIED" && (
                      <>
                        <label className="text-xs">
                          <span className="sr-only">Attach a certificate for {r.title}</span>
                          <input
                            type="file"
                            accept="application/pdf,image/jpeg,image/png"
                            className="max-w-full text-xs"
                            onChange={async (e) => {
                              const input = e.currentTarget;
                              const file = input.files?.[0];
                              if (!file) return;
                              const form = new FormData();
                              form.set("file", file);
                              const x = await run(
                                "upload",
                                () => sb<Me>(`my-growth/training/${r.id}/certificate`, { form }),
                                "Certificate attached",
                              );
                              input.value = "";
                              if (x) setMe(x);
                            }}
                          />
                        </label>
                        <Btn
                          size="sm"
                          variant="ghost"
                          aria-label={`Remove ${r.title}`}
                          onClick={async () => {
                            const x = await run(
                              "remove",
                              () => sb<Me>(`my-growth/training/${r.id}`, { method: "DELETE" }),
                              "Removed",
                            );
                            if (x) setMe(x);
                          }}
                        >
                          <Trash2 className="size-4" aria-hidden />
                        </Btn>
                      </>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          </Card>
        </>
      )}
    </div>
  );
}
