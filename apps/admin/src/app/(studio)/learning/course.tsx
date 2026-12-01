"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import { options, Problem, RecordForm, timeText, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { QuizCard } from "./quiz";
import { KIND, localInput, type Detail, type Lesson } from "./types";

export type Send = (path: string, method: string, body: unknown, ok: string) => Promise<boolean>;

export function CourseView({ id, onBack }: { id: string; onBack: () => void }) {
  const { data: d, error, setData } = useLoad<Detail>(`learning/courses/${id}`);
  const [lesson, setLesson] = useState<Lesson | "new" | null>(null);
  const [addingQuiz, setAddingQuiz] = useState(false);
  const { run } = useAction();
  if (!d) return error ? <Problem text={error} /> : <Loading />;
  const c = d.course;
  const base = `learning/courses/${id}`;
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<Detail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  return (
    <div className="space-y-5">
      <Btn size="sm" onClick={onBack}>
        ← All courses
      </Btn>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-xl font-semibold">{c.title}</h2>
          <p className="text-ink-muted text-sm">
            {c.classLabel} · {c.subject} · {c.published ? "visible to families" : "draft"}
          </p>
        </div>
        <div className="flex gap-2">
          <Btn
            variant={c.published ? "secondary" : "primary"}
            onClick={() =>
              void send(
                base,
                "PUT",
                { ...c, published: !c.published },
                c.published ? "Hidden from families" : "Published",
              )
            }
          >
            {c.published ? "Unpublish" : "Publish course"}
          </Btn>
          <Btn
            variant="danger"
            onClick={async () => {
              const ok = await run(
                "delete",
                async () => {
                  await sb(base, { method: "DELETE" });
                  return true;
                },
                "Course removed",
              );
              if (ok) onBack();
            }}
          >
            Remove
          </Btn>
        </div>
      </div>

      <section aria-labelledby="les" className="space-y-2">
        <h3 id="les" className="font-semibold">
          Lessons
        </h3>
        {lesson ? (
          <RecordForm
            key={lesson === "new" ? "new" : lesson.id}
            submit="Save lesson"
            initial={
              lesson === "new"
                ? { kind: "READING", published: true }
                : { ...lesson, liveAt: localInput(lesson.liveAt) }
            }
            fields={[
              {
                name: "kind",
                label: "Kind",
                type: "select",
                required: true,
                options: options(KIND),
              },
              { name: "title", label: "Title", required: true, maxLength: 120 },
              { name: "link", label: "Link (https://)", maxLength: 500 },
              { name: "liveAt", label: "Live class date and time", type: "datetime" },
              { name: "body", label: "Text", type: "textarea", maxLength: 5000 },
              { name: "published", label: "Show to learners", type: "checkbox" },
            ]}
            onSubmit={async (v) => {
              const ok = await send(
                lesson === "new" ? `${base}/lessons` : `${base}/lessons/${lesson.id}`,
                lesson === "new" ? "POST" : "PUT",
                v,
                "Lesson saved",
              );
              if (ok) setLesson(null);
            }}
            onCancel={() => setLesson(null)}
          />
        ) : (
          <Btn size="sm" onClick={() => setLesson("new")}>
            Add a lesson
          </Btn>
        )}
        {d.lessons.length === 0 && <Empty>No lessons yet.</Empty>}
        {d.lessons.map((l) => (
          <Card key={l.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <Badge tone={l.kind === "LIVE" ? "purple" : "blue"}>{KIND[l.kind]}</Badge>
            <span className="min-w-40 flex-1">
              <span className="font-medium">{l.title}</span>
              <span className="text-ink-muted block text-xs">
                {l.liveAt ? `${timeText(l.liveAt)} · ` : ""}
                {l.done} of {c.learners} marked it done
                {l.published ? "" : " · hidden"}
              </span>
            </span>
            {l.link && (
              <a
                href={l.link}
                target="_blank"
                rel="noopener noreferrer"
                className="text-primary font-semibold underline"
              >
                Open
              </a>
            )}
            <Btn size="sm" aria-label={`Change ${l.title}`} onClick={() => setLesson(l)}>
              Change
            </Btn>
            <Btn
              size="sm"
              aria-label={`Remove ${l.title}`}
              onClick={() => void send(`${base}/lessons/${l.id}`, "DELETE", undefined, "Removed")}
            >
              Remove
            </Btn>
          </Card>
        ))}
      </section>

      <section aria-labelledby="qz" className="space-y-2">
        <h3 id="qz" className="font-semibold">
          Quizzes
        </h3>
        {addingQuiz ? (
          <RecordForm
            submit="Create quiz"
            initial={{ attempts: 1 }}
            fields={[
              { name: "title", label: "Title", required: true, maxLength: 120 },
              { name: "attempts", label: "Attempts allowed (1 to 5)", type: "number" },
              { name: "closesAt", label: "Closes (optional)", type: "datetime" },
              { name: "instructions", label: "Instructions", type: "textarea", maxLength: 1000 },
            ]}
            onSubmit={async (v) => {
              if (await send(`${base}/quizzes`, "POST", v, "Quiz created")) setAddingQuiz(false);
            }}
            onCancel={() => setAddingQuiz(false)}
          />
        ) : (
          <Btn size="sm" onClick={() => setAddingQuiz(true)}>
            Add a quiz
          </Btn>
        )}
        {d.quizzes.map((q) => (
          <QuizCard key={q.id} base={base} q={q} send={send} />
        ))}
      </section>

      <section aria-labelledby="prog" className="space-y-2">
        <h3 id="prog" className="font-semibold">
          Progress
        </h3>
        <Card className="p-3">
          <table className="w-full text-sm">
            <thead>
              <tr className="text-left">
                <th scope="col" className="py-1">
                  Learner
                </th>
                <th scope="col" className="py-1">
                  Lessons
                </th>
                <th scope="col" className="py-1">
                  Quizzes (best)
                </th>
              </tr>
            </thead>
            <tbody>
              {d.progress.map((p) => (
                <tr key={p.studentId} className="border-t border-black/5">
                  <td className="py-1">{p.name}</td>
                  <td className="py-1">
                    {p.lessonsDone} of {d.lessons.filter((l) => l.published).length}
                  </td>
                  <td className="py-1">
                    {p.quizScore == null ? "—" : `${p.quizScore} of ${p.quizOutOf}`}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      </section>
    </div>
  );
}
