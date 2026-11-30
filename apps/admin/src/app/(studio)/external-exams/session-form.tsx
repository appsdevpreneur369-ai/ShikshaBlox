"use client";

import { useEffect, useState } from "react";
import { sb } from "@/lib/studio";
import { Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { BOARD_LABEL, KIND_LABEL, type Session } from "./types";

export function SessionForm({
  session,
  onSaved,
  onCancel,
}: {
  session?: Session;
  onSaved: (s: Session) => void;
  onCancel: () => void;
}) {
  const [grades, setGrades] = useState<string[] | null>(null);
  const [f, setF] = useState({
    board: session?.board ?? "CBSE",
    kind: session?.kind ?? "LOC",
    title: session?.title ?? "",
    grades: session?.grades ?? ([] as string[]),
    fee: session ? String(session.feePaise / 100) : "",
    deadline: session?.deadline ?? "",
    min: String(session?.minSubjects ?? 5),
    max: String(session?.maxSubjects ?? 7),
  });
  const { busy, run } = useAction();
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("grades", () => sb<string[]>("external-exams/grades")).then((g) =>
          setGrades(g ?? []),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);

  async function save() {
    const body = {
      board: f.board,
      kind: f.kind,
      title: f.title,
      grades: f.grades,
      feePaise: Math.round(Number(f.fee || 0) * 100),
      deadline: f.deadline || null,
      minSubjects: Number(f.min || 0),
      maxSubjects: Number(f.max || 7),
    };
    const s = await run(
      "save",
      () =>
        session
          ? sb<Session>(`external-exams/${session.id}`, { method: "PUT", body })
          : sb<Session>("external-exams", { body }),
      "Saved",
    );
    if (s) onSaved(s);
  }

  return (
    <Card className="mb-4 space-y-4">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Title">
          <input
            className={inputCls}
            maxLength={120}
            placeholder="Class 10 List of Candidates"
            value={f.title}
            onChange={(e) => setF({ ...f, title: e.target.value })}
          />
        </Field>
        <Field label="Board">
          <select
            className={inputCls}
            value={f.board}
            onChange={(e) => setF({ ...f, board: e.target.value as Session["board"] })}
          >
            {Object.entries(BOARD_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Type of entry">
          <select
            className={inputCls}
            value={f.kind}
            onChange={(e) => setF({ ...f, kind: e.target.value as Session["kind"] })}
          >
            {Object.entries(KIND_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Exam fee per candidate (₹)">
          <input
            className={inputCls}
            type="number"
            min={0}
            step="0.01"
            inputMode="decimal"
            value={f.fee}
            onChange={(e) => setF({ ...f, fee: e.target.value })}
          />
        </Field>
        <Field label="Last date">
          <input
            className={inputCls}
            type="date"
            value={f.deadline}
            onChange={(e) => setF({ ...f, deadline: e.target.value })}
          />
        </Field>
        <div className="grid grid-cols-2 gap-3">
          <Field label="Fewest subjects">
            <input
              className={inputCls}
              type="number"
              min={0}
              max={12}
              value={f.min}
              onChange={(e) => setF({ ...f, min: e.target.value })}
            />
          </Field>
          <Field label="Most subjects">
            <input
              className={inputCls}
              type="number"
              min={1}
              max={12}
              value={f.max}
              onChange={(e) => setF({ ...f, max: e.target.value })}
            />
          </Field>
        </div>
      </div>
      <fieldset>
        <legend className="mb-1.5 text-sm font-medium">Classes entered</legend>
        {!grades ? (
          <Loading />
        ) : grades.length === 0 ? (
          <p className="text-ink-muted text-sm">Add classes under Students first.</p>
        ) : (
          <div className="flex flex-wrap gap-3">
            {grades.map((g) => (
              <label key={g} className="flex items-center gap-1.5 text-sm">
                <input
                  type="checkbox"
                  checked={f.grades.includes(g)}
                  onChange={(e) =>
                    setF({
                      ...f,
                      grades: e.target.checked ? [...f.grades, g] : f.grades.filter((x) => x !== g),
                    })
                  }
                />
                {g}
              </label>
            ))}
          </div>
        )}
      </fieldset>
      <div className="flex gap-2">
        <Btn
          variant="primary"
          busy={busy === "save"}
          disabled={!f.title.trim() || f.grades.length === 0}
          onClick={() => void save()}
        >
          {session ? "Save changes" : "Create entry"}
        </Btn>
        <Btn variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </Card>
  );
}
