"use client";

import { useState } from "react";
import { Section, useFeature } from "./shared";

type Quiz = {
  id: string;
  title: string;
  instructions?: string | null;
  open: boolean;
  attemptsLeft: number;
  questions: { id: string; prompt: string; choices: string[]; correct?: number | null }[];
  attempts: { number: number; score: number; outOf: number; answers: number[] }[];
};
type Course = {
  id: string;
  subject: string;
  title: string;
  teacher?: string | null;
  lessons: {
    id: string;
    kind: string;
    title: string;
    body?: string | null;
    link?: string | null;
    liveAt?: string | null;
    done: boolean;
  }[];
  quizzes: Quiz[];
};
type View = { studentId: string; name: string; courses: Course[] }[];
type Act = (action: string, body: Record<string, unknown>) => Promise<boolean>;

const KIND: Record<string, string> = {
  READING: "Reading",
  VIDEO: "Video",
  LIVE: "Live class",
  RECORDING: "Recording",
};

export function LearningFeature() {
  const { data, error, busy, act } = useFeature<View>("learning");
  if (!data) return null;
  return (
    <Section id="learning" title="Learning" error={error}>
      {data.flatMap((child) =>
        child.courses.map((c) => (
          <details key={child.studentId + c.id} className="sb-card p-5 text-sm">
            <summary className="cursor-pointer text-base font-bold">
              {c.title}
              <span className="sb-muted block text-sm font-normal">
                {child.name} · {c.subject}
                {c.teacher ? ` · ${c.teacher}` : ""}
              </span>
            </summary>
            <div className="mt-3 grid gap-4">
              {c.lessons.map((l) => (
                <div key={l.id} className="grid gap-1">
                  <p className="font-semibold">
                    {KIND[l.kind]}: {l.title}
                  </p>
                  {l.liveAt && (
                    <p>
                      {new Date(l.liveAt).toLocaleString("en-IN", {
                        day: "numeric",
                        month: "short",
                        hour: "numeric",
                        minute: "2-digit",
                      })}
                    </p>
                  )}
                  {l.body && <p className="whitespace-pre-wrap">{l.body}</p>}
                  {l.link && (
                    <a
                      href={l.link}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="text-primary font-semibold break-all underline"
                    >
                      Open link
                    </a>
                  )}
                  <button
                    type="button"
                    className="text-primary justify-self-start font-semibold underline"
                    aria-pressed={l.done}
                    aria-label={`${l.done ? "Done" : "Mark as done"}: ${l.title}`}
                    disabled={busy}
                    onClick={() =>
                      void act("done", {
                        studentId: child.studentId,
                        lessonId: l.id,
                        done: !l.done,
                      })
                    }
                  >
                    {l.done ? "✓ Done" : "Mark as done"}
                  </button>
                </div>
              ))}
              {c.quizzes.map((q) => (
                <QuizSheet key={q.id} q={q} studentId={child.studentId} busy={busy} act={act} />
              ))}
            </div>
          </details>
        )),
      )}
    </Section>
  );
}

function QuizSheet({
  q,
  studentId,
  busy,
  act,
}: {
  q: Quiz;
  studentId: string;
  busy: boolean;
  act: Act;
}) {
  const [answers, setAnswers] = useState<number[]>(() => q.questions.map(() => 0));
  const last = q.attempts.at(-1);
  return (
    <div className="grid gap-2">
      <p className="font-semibold">Quiz: {q.title}</p>
      {q.instructions && <p className="sb-muted">{q.instructions}</p>}
      {q.attempts.map((a) => (
        <p key={a.number} className="font-medium">
          Attempt {a.number}: {a.score} of {a.outOf}
        </p>
      ))}
      {q.open ? (
        <form
          className="grid gap-3"
          aria-label={`Quiz ${q.title}`}
          onSubmit={async (e) => {
            e.preventDefault();
            if (await act("submit", { studentId, quizId: q.id, answers }))
              setAnswers(q.questions.map(() => 0));
          }}
        >
          {q.questions.map((x, n) => (
            <fieldset key={x.id} className="grid gap-1">
              <legend className="font-medium">
                {n + 1}. {x.prompt}
              </legend>
              {x.choices.map((choice, i) => (
                <label key={i} className="flex items-center gap-2 py-1">
                  <input
                    type="radio"
                    className="size-5"
                    name={`${q.id}-${x.id}`}
                    checked={answers[n] === i + 1}
                    onChange={() => setAnswers(answers.map((a, k) => (k === n ? i + 1 : a)))}
                  />
                  {choice}
                </label>
              ))}
            </fieldset>
          ))}
          <button
            type="submit"
            disabled={busy}
            className="sb-btn sb-btn-primary justify-self-start"
          >
            Hand in ({q.attemptsLeft} left)
          </button>
        </form>
      ) : (
        last &&
        q.questions.map((x, n) => (
          <p key={x.id}>
            {n + 1}. {x.prompt}
            {x.correct != null && (
              <span className="sb-muted block">
                Right answer: {x.choices[x.correct - 1]}
                {last.answers[n] === x.correct ? " ✓" : ""}
              </span>
            )}
          </p>
        ))
      )}
    </div>
  );
}
