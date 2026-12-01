"use client";

import Link from "next/link";
import { Btn, Card, Loading, useAction } from "@/components/kit";
import { Problem, RecordForm, useLoad } from "@/components/forms";
import { sb } from "@/lib/studio";
import { Enrolment } from "./enrolment";
import { programmeName, type Home, type Profile, type Send } from "./types";
import { Activities, Projects } from "./work";

const LETTER_GRADES = ["A", "B", "C", "D", "E"].map((g) => [g, g] as [string, string]);

export function Student({ id, home, onLeft }: { id: string; home: Home; onLeft: () => void }) {
  const { data: p, error, reload } = useLoad<Profile>(`programmes/students/${id}`);
  const { run } = useAction();
  if (!p) return error ? <Problem text={error} /> : <Loading />;
  const send: Send = async (path, method, body, ok) => {
    const r = await run(path, () => sb<unknown>(path, { method, body }), ok);
    if (r !== undefined) reload();
    return r !== undefined;
  };
  const dp = p.learner.programme === "DP";
  const courses = home.courses.filter(
    (c) =>
      c.active &&
      c.programme === p.learner.programme &&
      !p.courses.some((r) => r.courseId === c.id),
  );
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <h2 className="flex-1 text-lg font-semibold">
          {p.learner.name} · {programmeName(p.learner.programme)}
        </h2>
        {home.coordinator && (
          <>
            <Link
              href={`/print/transcript?id=${id}`}
              target="_blank"
              className="text-primary text-sm font-semibold"
            >
              Transcript
            </Link>
            <Btn
              size="sm"
              variant="ghost"
              onClick={async () => {
                if (await send(`programmes/students/${id}`, "DELETE", undefined, "Removed"))
                  onLeft();
              }}
            >
              Remove from programme
            </Btn>
          </>
        )}
      </div>
      {p.diploma && (
        <Card className="space-y-1 p-4 text-sm">
          <h3 className="font-semibold">Diploma check on approved predicted grades</h3>
          {p.diploma.assessable && (
            <p>
              {p.diploma.total} points, including {p.diploma.core} from the core.
              {p.diploma.unmet.length === 0 ? " All the conditions checked here are met." : ""}
            </p>
          )}
          <ul className="list-disc pl-5">
            {p.diploma.unmet.map((u) => (
              <li key={u}>{u}</li>
            ))}
          </ul>
          <p className="text-ink-muted text-xs">
            Indicative only. Check against the current regulations; only the board awards a diploma.
          </p>
        </Card>
      )}
      {p.courses.map((r) => (
        <div key={r.enrolmentId} className="space-y-1">
          <Enrolment
            row={r}
            title={`${r.course}${r.level ? ` · ${r.level}` : ""}`}
            coordinator={home.coordinator}
            send={send}
          />
          {home.coordinator &&
            r.judgements.length + r.results.length + r.predictions.length === 0 && (
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Remove course ${r.course}`}
                onClick={() =>
                  void send(
                    `programmes/enrolments/${r.enrolmentId}`,
                    "DELETE",
                    undefined,
                    "Removed",
                  )
                }
              >
                Remove this course
              </Btn>
            )}
        </div>
      ))}
      {home.coordinator && courses.length > 0 && (
        <RecordForm
          key={courses.length}
          title="Add a course"
          submit="Add course"
          fields={[
            {
              name: "courseId",
              label: "Course",
              type: "select",
              required: true,
              options: courses.map((c) => [c.id, c.name]),
            },
            ...(dp
              ? [
                  {
                    name: "level",
                    label: "Level",
                    type: "select" as const,
                    required: true,
                    options: [
                      ["HL", "Higher level"],
                      ["SL", "Standard level"],
                    ] as [string, string][],
                  },
                ]
              : []),
          ]}
          onSubmit={(v) => send(`programmes/students/${id}/courses`, "POST", v, "Course added")}
        />
      )}
      {home.coordinator && (
        <RecordForm
          key={`${p.tokGrade}-${p.eeGrade}-${p.casMet}`}
          title="Core"
          submit="Save core"
          initial={p}
          fields={[
            ...(dp
              ? [
                  {
                    name: "tokGrade",
                    label: "Theory of knowledge",
                    type: "select" as const,
                    options: LETTER_GRADES,
                  },
                  {
                    name: "eeGrade",
                    label: "Extended essay",
                    type: "select" as const,
                    options: LETTER_GRADES,
                  },
                ]
              : []),
            { name: "casMet", label: "Service requirements are met", type: "checkbox" },
          ]}
          onSubmit={async (v) => {
            await send(`programmes/students/${id}/core`, "PUT", v, "Saved");
          }}
        />
      )}
      <Projects p={p} home={home} send={send} />
      <Activities p={p} home={home} send={send} />
    </div>
  );
}
