"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Plus } from "lucide-react";
import { sb, StudioError } from "@/lib/studio";
import { Badge, Btn, Card, Empty, Loading, PageHeader } from "@/components/kit";
import { SessionForm } from "./session-form";
import { SessionView } from "./session-view";
import { BOARD_LABEL, KIND_LABEL, STATUS_LABEL, day, rupees, type Session } from "./types";

export function ExternalExamsPage() {
  const [sessions, setSessions] = useState<Session[] | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setSessions(await sb<Session[]>("external-exams"));
    } catch (e) {
      if (e instanceof StudioError && e.status === 403) setBlocked(true);
      else setFailed(e instanceof Error ? e.message : "Something went wrong.");
    }
  }, []);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (blocked)
    return (
      <div>
        <PageHeader title="Board entries" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Board entries are not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            Upgrade to ShikshaBlox Standard to prepare board registrations and import results.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!sessions) return <Loading />;

  const open = sessions.find((s) => s.id === openId);
  if (open)
    return (
      <div>
        <Btn
          variant="ghost"
          size="sm"
          className="mb-3"
          onClick={() => {
            setOpenId(null);
            void load();
          }}
        >
          <ArrowLeft className="size-4" aria-hidden /> All entries
        </Btn>
        <SessionView
          key={open.id}
          session={open}
          onChanged={(s) => setSessions(sessions.map((x) => (x.id === s.id ? s : x)))}
          onDeleted={() => {
            setOpenId(null);
            void load();
          }}
        />
      </div>
    );

  return (
    <div>
      <PageHeader
        title="Board entries"
        subtitle="Registrations, candidate lists, roll numbers and results"
        actions={
          !creating && (
            <Btn variant="primary" onClick={() => setCreating(true)}>
              <Plus className="size-4" aria-hidden /> New entry
            </Btn>
          )
        }
      />
      {creating && (
        <SessionForm
          onCancel={() => setCreating(false)}
          onSaved={(s) => {
            setCreating(false);
            setSessions([s, ...sessions]);
            setOpenId(s.id);
          }}
        />
      )}
      {sessions.length === 0 && !creating ? (
        <Empty>No entries yet this year. Create one for a board registration or an olympiad.</Empty>
      ) : (
        <ul className="space-y-3">
          {sessions.map((s) => (
            <li key={s.id}>
              <button type="button" className="w-full text-left" onClick={() => setOpenId(s.id)}>
                <Card className="hover:ring-primary/40 flex flex-wrap items-center justify-between gap-3 transition">
                  <span>
                    <span className="block font-semibold">{s.title}</span>
                    <span className="text-ink-muted text-xs">
                      {BOARD_LABEL[s.board]} · {KIND_LABEL[s.kind]} · {s.grades.join(", ")}
                      {s.feePaise > 0 ? ` · ${rupees(s.feePaise)}` : ""}
                      {s.deadline ? ` · due ${day(s.deadline)}` : ""}
                    </span>
                  </span>
                  <span className="flex items-center gap-2">
                    <span className="text-sm tabular-nums">{s.candidates} candidates</span>
                    <Badge
                      tone={
                        s.status === "OPEN" ? "amber" : s.status === "SUBMITTED" ? "blue" : "green"
                      }
                    >
                      {STATUS_LABEL[s.status]}
                    </Badge>
                  </span>
                </Card>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
