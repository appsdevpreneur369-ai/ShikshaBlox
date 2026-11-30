"use client";

import { useCallback, useEffect, useState } from "react";
import { Download, Trash2 } from "lucide-react";
import { sb } from "@/lib/studio";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { SessionForm } from "./session-form";
import {
  BOARD_LABEL,
  CATEGORIES,
  KIND_LABEL,
  STATUS_LABEL,
  day,
  rupees,
  type Analysis,
  type Candidate,
  type ImportResult,
  type Session,
} from "./types";

type Tab = "candidates" | "subjects" | "results";

export function SessionView({
  session,
  onChanged,
  onDeleted,
}: {
  session: Session;
  onChanged: (s: Session) => void;
  onDeleted: () => void;
}) {
  const [tab, setTab] = useState<Tab>(session.subjects.length ? "candidates" : "subjects");
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [candidates, setCandidates] = useState<Candidate[] | null>(null);
  const { busy, run } = useAction();

  const load = useCallback(async () => {
    const r = await run("load", () => sb<Candidate[]>(`external-exams/${session.id}/candidates`));
    setCandidates(r ?? []);
  }, [run, session.id]);
  // Eligibility depends on the entry's subjects, limits and fee, so reload when they change.
  const rules = JSON.stringify([
    session.subjects,
    session.minSubjects,
    session.maxSubjects,
    session.feePaise,
    session.board,
  ]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load, rules]);

  async function status(next: Session["status"]) {
    const s = await run(
      "status",
      () =>
        sb<Session>(`external-exams/${session.id}/status`, {
          method: "POST",
          body: { status: next },
        }),
      `Marked ${STATUS_LABEL[next].toLowerCase()}`,
    );
    if (s) onChanged(s);
  }

  const entered = (candidates ?? []).filter((c) => !c.excluded);

  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold">{session.title}</h1>
            <p className="text-ink-muted text-sm">
              {BOARD_LABEL[session.board]} · {KIND_LABEL[session.kind]} ·{" "}
              {session.grades.join(", ")}
              {session.feePaise > 0 ? ` · fee ${rupees(session.feePaise)}` : ""}
              {session.deadline ? ` · last date ${day(session.deadline)}` : ""}
            </p>
          </div>
          <Badge
            tone={
              session.status === "OPEN"
                ? "amber"
                : session.status === "SUBMITTED"
                  ? "blue"
                  : "green"
            }
          >
            {STATUS_LABEL[session.status]}
          </Badge>
        </div>
        <div className="flex flex-wrap gap-2">
          <Btn size="sm" onClick={() => setEditing((v) => !v)}>
            Edit details
          </Btn>
          <a
            href={`/api/backend/external-exams/${session.id}/entry.csv`}
            download
            className="text-ink inline-flex h-8 items-center gap-1.5 rounded-full bg-white px-3 text-xs font-medium ring-1 ring-black/10 hover:bg-black/[0.03]"
          >
            <Download className="size-4" aria-hidden /> Entry file (CSV)
          </a>
          {session.status === "OPEN" && (
            <Btn size="sm" busy={busy === "status"} onClick={() => void status("SUBMITTED")}>
              Mark as submitted
            </Btn>
          )}
          {session.status !== "OPEN" && (
            <Btn size="sm" busy={busy === "status"} onClick={() => void status("OPEN")}>
              Reopen
            </Btn>
          )}
          {confirming ? (
            <>
              <Btn
                size="sm"
                variant="danger"
                busy={busy === "delete"}
                onClick={async () => {
                  const ok = await run(
                    "delete",
                    async () => {
                      await sb(`external-exams/${session.id}`, { method: "DELETE" });
                      return true;
                    },
                    "Entry deleted",
                  );
                  if (ok) onDeleted();
                }}
              >
                Yes, delete this entry
              </Btn>
              <Btn size="sm" variant="ghost" onClick={() => setConfirming(false)}>
                Keep it
              </Btn>
            </>
          ) : (
            <Btn size="sm" variant="ghost" onClick={() => setConfirming(true)}>
              <Trash2 className="size-4" aria-hidden /> Delete
            </Btn>
          )}
        </div>
        <p className="text-ink-muted text-xs">
          Submit on the board&apos;s official portal. Check the file against the board&apos;s
          current template first.
        </p>
      </Card>

      {editing && (
        <SessionForm
          session={session}
          onCancel={() => setEditing(false)}
          onSaved={(s) => {
            setEditing(false);
            onChanged(s);
          }}
        />
      )}

      <div className="flex flex-wrap gap-2">
        {(
          [
            ["candidates", `Candidates (${entered.length})`],
            ["subjects", `Subjects (${session.subjects.length})`],
            ["results", "Roll numbers & results"],
          ] as [Tab, string][]
        ).map(([k, label]) => (
          <button
            key={k}
            type="button"
            onClick={() => setTab(k)}
            className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition ${tab === k ? "bg-primary text-on-primary" : "text-ink-muted hover:text-ink bg-white ring-1 ring-black/10"}`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === "subjects" ? (
        <Subjects session={session} onChanged={onChanged} />
      ) : tab === "results" ? (
        <Results session={session} onImported={load} onStatus={status} />
      ) : !candidates ? (
        <Loading />
      ) : (
        <Candidates
          session={session}
          candidates={candidates}
          onBuilt={(list) => {
            setCandidates(list);
            onChanged({ ...session, candidates: list.filter((c) => !c.excluded).length });
          }}
          onSaved={(c) => {
            const list = candidates.map((x) => (x.id === c.id ? c : x));
            setCandidates(list);
            onChanged({ ...session, candidates: list.filter((x) => !x.excluded).length });
          }}
        />
      )}
    </div>
  );
}

function Subjects({ session, onChanged }: { session: Session; onChanged: (s: Session) => void }) {
  const [text, setText] = useState("");
  const { busy, run } = useAction();
  return (
    <div className="space-y-4">
      {session.subjects.length === 0 ? (
        <Empty>Add the subjects on offer with the board&apos;s codes.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {session.subjects.map((s) => (
            <li key={s.id} className="flex flex-wrap items-center gap-3 px-4 py-2.5 text-sm">
              <span className="w-20 font-mono">{s.code}</span>
              <span className="min-w-[8rem] flex-1">{s.name}</span>
              {s.compulsory && <Badge tone="blue">Compulsory</Badge>}
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Remove ${s.name}`}
                onClick={async () => {
                  const r = await run("remove", () =>
                    sb<Session>(`external-exams/subjects/${s.id}`, { method: "DELETE" }),
                  );
                  if (r) onChanged(r);
                }}
              >
                <Trash2 className="size-4" aria-hidden />
              </Btn>
            </li>
          ))}
        </ul>
      )}
      <Card className="space-y-3">
        <Field label="Add subjects" hint="One per line: code, name. End with * if compulsory.">
          <textarea
            rows={4}
            className={inputCls}
            placeholder={"184, English Language & Literature *\n041, Mathematics Standard"}
            value={text}
            onChange={(e) => setText(e.target.value)}
          />
        </Field>
        <Btn
          variant="primary"
          busy={busy === "add"}
          disabled={!text.trim()}
          onClick={async () => {
            const r = await run(
              "add",
              () =>
                sb<Session>(`external-exams/${session.id}/subjects`, {
                  body: { lines: text.split("\n") },
                }),
              "Subjects added",
            );
            if (r) {
              onChanged(r);
              setText("");
            }
          }}
        >
          Add subjects
        </Btn>
      </Card>
    </div>
  );
}

function Candidates({
  session,
  candidates,
  onBuilt,
  onSaved,
}: {
  session: Session;
  candidates: Candidate[];
  onBuilt: (list: Candidate[]) => void;
  onSaved: (c: Candidate) => void;
}) {
  const [onlyProblems, setOnlyProblems] = useState(false);
  const [editId, setEditId] = useState<string | null>(null);
  const { busy, run } = useAction();
  const entered = candidates.filter((c) => !c.excluded);
  const withProblems = entered.filter((c) => c.problems.length > 0);
  const shown = onlyProblems ? withProblems : candidates;
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-3">
        <Btn
          variant="primary"
          busy={busy === "build"}
          onClick={async () => {
            const r = await run(
              "build",
              () =>
                sb<Candidate[]>(`external-exams/${session.id}/build`, {
                  method: "POST",
                }),
              "Class lists checked: every student is now listed",
            );
            if (r) onBuilt(r);
          }}
        >
          Add students of these classes
        </Btn>
        {entered.length > 0 && (
          <>
            <span className="text-sm">
              {entered.length - withProblems.length} ready · {withProblems.length} to fix
            </span>
            <label className="flex items-center gap-1.5 text-sm">
              <input
                type="checkbox"
                checked={onlyProblems}
                onChange={(e) => setOnlyProblems(e.target.checked)}
              />
              Show only those to fix
            </label>
          </>
        )}
      </div>
      {candidates.length === 0 ? (
        <Empty>No candidates yet. Add the students of the classes entered.</Empty>
      ) : shown.length === 0 ? (
        <Empty>Every candidate is ready.</Empty>
      ) : (
        <ul className="space-y-2">
          {shown.map((c) => (
            <li key={c.id}>
              <Card className="space-y-2">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-semibold">{c.name}</p>
                    <p className="text-ink-muted text-xs">
                      {c.admissionNo}
                      {c.classLabel ? ` · ${c.classLabel}` : ""}
                      {c.rollNo ? ` · roll ${c.rollNo}` : ""}
                      {c.result ? ` · ${c.result}` : ""}
                    </p>
                  </div>
                  <span className="flex items-center gap-2">
                    {c.excluded ? (
                      <Badge>Not entered</Badge>
                    ) : c.problems.length ? (
                      <Badge tone="amber">{c.problems.length} to fix</Badge>
                    ) : (
                      <Badge tone="green">Ready</Badge>
                    )}
                    <Btn
                      size="sm"
                      aria-label={`Edit ${c.name}`}
                      onClick={() => setEditId(editId === c.id ? null : c.id)}
                    >
                      {editId === c.id ? "Close" : "Edit"}
                    </Btn>
                  </span>
                </div>
                {c.problems.length > 0 && (
                  <ul className="flex flex-wrap gap-1.5">
                    {c.problems.map((p) => (
                      <li
                        key={p}
                        className="rounded-lg bg-amber-50 px-2 py-0.5 text-xs text-amber-900"
                      >
                        {p}
                      </li>
                    ))}
                  </ul>
                )}
                {editId === c.id && (
                  <CandidateForm
                    session={session}
                    candidate={c}
                    onSaved={(x) => {
                      setEditId(null);
                      onSaved(x);
                    }}
                  />
                )}
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function CandidateForm({
  session,
  candidate,
  onSaved,
}: {
  session: Session;
  candidate: Candidate;
  onSaved: (c: Candidate) => void;
}) {
  const [f, setF] = useState({
    subjectIds: candidate.subjectIds,
    category: candidate.category ?? "",
    cwsn: candidate.cwsn ?? "",
    feePaid: candidate.feePaid,
    receiptNo: candidate.receiptNo ?? "",
    excluded: candidate.excluded,
  });
  const { busy, run } = useAction();
  return (
    <div className="space-y-3 border-t border-black/5 pt-3">
      <fieldset>
        <legend className="mb-1.5 text-sm font-medium">Subjects</legend>
        {session.subjects.length === 0 ? (
          <p className="text-ink-muted text-sm">Add subjects to this entry first.</p>
        ) : (
          <div className="grid gap-1.5 sm:grid-cols-2">
            {session.subjects.map((s) => (
              <label key={s.id} className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={f.subjectIds.includes(s.id)}
                  onChange={(e) =>
                    setF({
                      ...f,
                      subjectIds: e.target.checked
                        ? [...f.subjectIds, s.id]
                        : f.subjectIds.filter((x) => x !== s.id),
                    })
                  }
                />
                {s.code} {s.name}
              </label>
            ))}
          </div>
        )}
      </fieldset>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Category">
          <select
            className={inputCls}
            value={f.category}
            onChange={(e) => setF({ ...f, category: e.target.value })}
          >
            <option value="">Not recorded</option>
            {CATEGORIES.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Access arrangements (CWSN)">
          <input
            className={inputCls}
            maxLength={200}
            value={f.cwsn}
            onChange={(e) => setF({ ...f, cwsn: e.target.value })}
          />
        </Field>
        <Field label="Fee receipt no">
          <input
            className={inputCls}
            maxLength={40}
            value={f.receiptNo}
            onChange={(e) => setF({ ...f, receiptNo: e.target.value })}
          />
        </Field>
      </div>
      <div className="flex flex-wrap items-center gap-4">
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={f.feePaid}
            onChange={(e) => setF({ ...f, feePaid: e.target.checked })}
          />
          Fee paid
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={f.excluded}
            onChange={(e) => setF({ ...f, excluded: e.target.checked })}
          />
          Not appearing (leave out of the entry)
        </label>
        <Btn
          variant="primary"
          size="sm"
          busy={busy === "save"}
          onClick={async () => {
            const r = await run(
              "save",
              () =>
                sb<Candidate>(`external-exams/candidates/${candidate.id}`, {
                  method: "PUT",
                  body: f,
                }),
              "Saved",
            );
            if (r) onSaved(r);
          }}
        >
          Save candidate
        </Btn>
      </div>
    </div>
  );
}

function Results({
  session,
  onImported,
  onStatus,
}: {
  session: Session;
  onImported: () => Promise<void>;
  onStatus: (s: Session["status"]) => Promise<void>;
}) {
  const [rolls, setRolls] = useState("");
  const [marks, setMarks] = useState("");
  const [report, setReport] = useState<{ kind: string; r: ImportResult } | null>(null);
  const [analysis, setAnalysis] = useState<Analysis | null>(null);
  const [version, setVersion] = useState(0);
  const [undoing, setUndoing] = useState(false);
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("analysis", () => sb<Analysis>(`external-exams/${session.id}/analysis`)).then(
          (a) => setAnalysis(a ?? null),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [run, session.id, version]);

  async function importFile(kind: "rolls" | "results", csv: string, clear: () => void) {
    const r = await run(kind, () =>
      sb<ImportResult>(`external-exams/${session.id}/${kind}`, { body: { csv } }),
    );
    if (!r) return;
    setReport({ kind, r });
    if (!r.errors.length) clear();
    await onImported();
    setVersion((v) => v + 1);
  }

  return (
    <div className="space-y-4">
      {report && (
        <Card className="space-y-1">
          <p role="status" className="text-sm font-medium">
            {report.r.updated} {report.kind === "rolls" ? "roll number(s)" : "candidate(s)"} updated
            {report.r.errors.length ? `, ${report.r.errors.length} line(s) skipped` : ""}.
          </p>
          {report.r.errors.length > 0 && (
            <ul className="list-disc pl-5 text-sm text-amber-900">
              {report.r.errors.slice(0, 20).map((e) => (
                <li key={e}>{e}</li>
              ))}
            </ul>
          )}
        </Card>
      )}
      <Card className="space-y-3">
        <Field label="Roll numbers" hint="One per line: admission no, roll no">
          <textarea
            rows={4}
            className={inputCls}
            value={rolls}
            onChange={(e) => setRolls(e.target.value)}
          />
        </Field>
        <Btn
          busy={busy === "rolls"}
          disabled={!rolls.trim()}
          onClick={() => void importFile("rolls", rolls, () => setRolls(""))}
        >
          Import roll numbers
        </Btn>
      </Card>
      <Card className="space-y-3">
        <Field
          label="Results"
          hint="One per line: roll no, subject code, marks, grade. For the overall result: roll no, RESULT, , PASS"
        >
          <textarea
            rows={5}
            className={inputCls}
            value={marks}
            onChange={(e) => setMarks(e.target.value)}
          />
        </Field>
        <div className="flex flex-wrap items-center gap-2">
          <Btn
            busy={busy === "results"}
            disabled={!marks.trim()}
            onClick={() => void importFile("results", marks, () => setMarks(""))}
          >
            Import results
          </Btn>
          {session.status !== "RESULTS" && (
            <Btn variant="primary" onClick={() => void onStatus("RESULTS")}>
              Show results to parents
            </Btn>
          )}
        </div>
        <p className="text-ink-muted text-xs">
          {session.status === "RESULTS"
            ? "Parents can see these results in the parent portal."
            : "Parents see roll numbers, but no results until you show them."}
        </p>
      </Card>
      {session.status !== "RESULTS" && (
        <div className="flex flex-wrap items-center gap-2">
          {undoing ? (
            <>
              <Btn
                size="sm"
                variant="danger"
                busy={busy === "undo"}
                onClick={async () => {
                  const r = await run(
                    "undo",
                    () => sb(`external-exams/${session.id}/imports`, { method: "DELETE" }),
                    "Roll numbers and results removed",
                  );
                  setUndoing(false);
                  if (r === undefined) return;
                  setReport(null);
                  await onImported();
                  setVersion((v) => v + 1);
                }}
              >
                Yes, remove them all
              </Btn>
              <Btn size="sm" variant="ghost" onClick={() => setUndoing(false)}>
                Keep them
              </Btn>
            </>
          ) : (
            <Btn size="sm" variant="ghost" onClick={() => setUndoing(true)}>
              Wrong file? Remove imported roll numbers and results
            </Btn>
          )}
        </div>
      )}
      {analysis && analysis.appeared > 0 && (
        <Card className="space-y-3">
          <h2 className="font-semibold">Analysis</h2>
          <p className="text-sm">
            {analysis.appeared} with results · {analysis.passed} passed
            {analysis.passPercent != null ? ` (${analysis.passPercent}%)` : ""}
          </p>
          {analysis.subjects.length > 0 && (
            <ul className="divide-y divide-black/5 text-sm">
              {analysis.subjects.map((s) => (
                <li key={s.code} className="flex flex-wrap gap-3 py-1.5">
                  <span className="min-w-[8rem] flex-1">
                    {s.code} {s.name}
                  </span>
                  <span>average {s.average}</span>
                  <span className="text-ink-muted">{s.appeared} appeared</span>
                </li>
              ))}
            </ul>
          )}
          {analysis.toppers.length > 0 && (
            <p className="text-sm">
              <span className="font-medium">Highest totals: </span>
              {analysis.toppers.join(", ")}
            </p>
          )}
        </Card>
      )}
    </div>
  );
}
