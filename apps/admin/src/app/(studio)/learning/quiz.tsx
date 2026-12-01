"use client";

import { useState } from "react";
import { Badge, Btn, Card } from "@/components/kit";
import { RecordForm, timeText } from "@/components/forms";
import type { Send } from "./course";
import { localInput, type Quiz } from "./types";

export function QuizCard({ base, q, send }: { base: string; q: Quiz; send: Send }) {
  const [adding, setAdding] = useState(false);
  const path = `${base}/quizzes/${q.id}`;
  return (
    <Card className="space-y-2 p-3 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className="min-w-40 flex-1">
          <span className="font-medium">{q.title}</span>
          <span className="text-ink-muted block text-xs">
            {q.questions.length} questions · {q.attempts} attempts
            {q.closesAt ? ` · closes ${timeText(q.closesAt)}` : ""} · {q.attempted} learners have
            answered
          </span>
        </span>
        <Badge tone={q.published ? "green" : "gray"}>{q.published ? "Published" : "Draft"}</Badge>
        <Btn
          size="sm"
          aria-label={`${q.published ? "Unpublish" : "Publish"} ${q.title}`}
          onClick={() =>
            void send(
              path,
              "PUT",
              { ...q, closesAt: localInput(q.closesAt), published: !q.published },
              q.published ? "Hidden" : "Published",
            )
          }
        >
          {q.published ? "Unpublish" : "Publish"}
        </Btn>
      </div>
      <ol className="list-decimal space-y-1 pl-5">
        {q.questions.map((x) => (
          <li key={x.id}>
            {x.prompt}{" "}
            <span className="text-ink-muted">
              ({x.choices.map((c, i) => (i + 1 === x.correct ? `✓ ${c}` : c)).join(" / ")};{" "}
              {x.points} pt)
            </span>{" "}
            {q.attempted === 0 && (
              <button
                type="button"
                className="text-primary font-semibold underline"
                aria-label={`Remove question ${x.prompt}`}
                onClick={() =>
                  void send(`${path}/questions/${x.id}`, "DELETE", undefined, "Removed")
                }
              >
                remove
              </button>
            )}
          </li>
        ))}
      </ol>
      {q.attempted === 0 &&
        (adding ? (
          <RecordForm
            submit="Add question"
            initial={{ correct: 1, points: 1 }}
            fields={[
              { name: "prompt", label: "Question", required: true, maxLength: 500, wide: true },
              { name: "c1", label: "Choice 1", required: true, maxLength: 160 },
              { name: "c2", label: "Choice 2", required: true, maxLength: 160 },
              { name: "c3", label: "Choice 3", maxLength: 160 },
              { name: "c4", label: "Choice 4", maxLength: 160 },
              {
                name: "correct",
                label: "Number of the right choice",
                type: "number",
                required: true,
              },
              { name: "points", label: "Points", type: "number" },
            ]}
            onSubmit={async (v) => {
              const ok = await send(
                `${path}/questions`,
                "POST",
                {
                  prompt: v.prompt,
                  choices: [v.c1, v.c2, v.c3, v.c4].filter(Boolean),
                  correct: v.correct,
                  points: v.points,
                },
                "Question added",
              );
              if (ok) setAdding(false);
            }}
            onCancel={() => setAdding(false)}
          />
        ) : (
          <Btn
            size="sm"
            aria-label={`Add a question to ${q.title}`}
            onClick={() => setAdding(true)}
          >
            Add a question
          </Btn>
        ))}
    </Card>
  );
}
