"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Download } from "lucide-react";
import { Badge, Btn, Card, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { InterviewPanel } from "./interview-panel";
import { OfferPanel } from "./offer-panel";
import {
  BY_HAND,
  SOURCE_LABEL,
  STAGE_LABEL,
  day,
  when,
  type Application,
  type Overview,
} from "./types";

export function ApplicantView({
  id,
  ov,
  canApprove,
  onBack,
}: {
  id: string;
  ov: Overview;
  canApprove: boolean;
  onBack: () => void;
}) {
  const [a, setA] = useState<Application | null>(null);
  const [note, setNote] = useState("");
  const [upload, setUpload] = useState("");
  const [erasing, setErasing] = useState(false);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    const x = await run("load", () => sb<Application>(`recruitment/applications/${id}`));
    if (x) setA(x);
  }, [id, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!a) return <Loading />;
  const has = (f: string) => ov.features.includes(f);
  const apply = async (key: string, path: string, body: unknown, ok: string) => {
    const x = await run(key, () => sb<Application>(path, { body }), ok);
    if (x) setA(x);
    return !!x;
  };
  const facts: [string, string | null | undefined][] = [
    ["Mobile", a.phone],
    ["Email", a.email],
    ["Qualification", a.qualification],
    ["Experience", a.experienceYears != null ? `${a.experienceYears} years` : null],
    ["Current employer", a.currentEmployer],
    ["Came through", SOURCE_LABEL[a.source]],
    ["Applied", day(a.createdAt)],
  ];
  const movable = BY_HAND.includes(a.stage);

  return (
    <div className="space-y-4">
      <Btn size="sm" variant="ghost" onClick={onBack}>
        <ArrowLeft className="size-4" aria-hidden /> Back
      </Btn>
      <Card className="space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div>
            <h2 className="text-xl font-bold">{a.name}</h2>
            <p className="text-ink-muted text-sm">
              {a.vacancy} · {a.reference}
            </p>
          </div>
          <Badge tone="blue">{STAGE_LABEL[a.stage]}</Badge>
        </div>
        <dl className="grid gap-x-4 gap-y-1 text-sm sm:grid-cols-2">
          {facts
            .filter(([, v]) => v)
            .map(([k, v]) => (
              <div key={k} className="break-words">
                <dt className="text-ink-muted inline">{k}: </dt>
                <dd className="inline">{v}</dd>
              </div>
            ))}
        </dl>
        {a.message && <p className="text-sm whitespace-pre-line">{a.message}</p>}
        {movable && (
          <div className="flex flex-wrap items-end gap-2">
            <Field label="Stage">
              <select
                className={inputCls}
                value={a.stage}
                disabled={busy === "stage"}
                onChange={(e) =>
                  void apply(
                    "stage",
                    `recruitment/applications/${a.id}/stage`,
                    { stage: e.target.value },
                    "Stage changed",
                  )
                }
              >
                {BY_HAND.map((s) => (
                  <option key={s} value={s}>
                    {STAGE_LABEL[s]}
                  </option>
                ))}
              </select>
            </Field>
          </div>
        )}
      </Card>

      <Card className="space-y-2">
        <h3 className="font-semibold">Files</h3>
        {a.files.length === 0 && <p className="text-ink-muted text-sm">No files yet.</p>}
        <ul className="space-y-1 text-sm">
          {a.files.map((f) => (
            <li key={f.id} className="flex items-center gap-2">
              <span className="min-w-0 flex-1 truncate">
                {f.label} · {f.filename}
              </span>
              <Btn
                size="sm"
                variant="ghost"
                aria-label={`Download ${f.label}`}
                onClick={async () => {
                  const r = await run("file", () =>
                    sb<{ url: string }>(`recruitment/files/${f.id}/download`),
                  );
                  if (r) window.location.assign(r.url);
                }}
              >
                <Download className="size-4" aria-hidden />
              </Btn>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-end gap-2">
          <Field label="What the file is">
            <input
              className={inputCls}
              maxLength={80}
              value={upload}
              onChange={(e) => setUpload(e.target.value)}
            />
          </Field>
          <label className="text-sm">
            <span className="sr-only">Choose a PDF or photo to attach</span>
            <input
              type="file"
              accept="application/pdf,image/jpeg,image/png"
              disabled={!upload.trim()}
              className="max-w-full text-sm disabled:opacity-50"
              onChange={async (e) => {
                const input = e.currentTarget;
                const file = input.files?.[0];
                if (!file) return;
                const form = new FormData();
                form.set("label", upload);
                form.set("file", file);
                const x = await run(
                  "upload",
                  () => sb<Application>(`recruitment/applications/${a.id}/files`, { form }),
                  "Attached",
                );
                input.value = "";
                if (x) {
                  setA(x);
                  setUpload("");
                }
              }}
            />
          </label>
        </div>
      </Card>

      {has("interviews") && <InterviewPanel application={a} onChanged={load} />}
      {has("offers") && <OfferPanel application={a} canApprove={canApprove} onChanged={load} />}

      <Card className="space-y-3">
        <h3 className="font-semibold">Notes and history</h3>
        <ul className="space-y-1 text-sm">
          {a.events.map((e, i) => (
            <li key={i}>
              {e.text}
              <span className="text-ink-muted text-xs">
                {" "}
                · {when(e.at)}
                {e.by ? ` · ${e.by}` : ""}
              </span>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Add a note">
            <input
              className={inputCls}
              maxLength={500}
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </Field>
          <Btn
            size="sm"
            disabled={!note.trim()}
            busy={busy === "note"}
            onClick={async () => {
              if (await apply("note", `recruitment/applications/${a.id}/notes`, { note }, "Noted"))
                setNote("");
            }}
          >
            Save note
          </Btn>
        </div>
      </Card>

      {["NEW", "SHORTLISTED", "INTERVIEW", "REJECTED", "WITHDRAWN"].includes(a.stage) && (
        <div className="flex flex-wrap items-center gap-2">
          {erasing ? (
            <>
              <Btn
                variant="danger"
                busy={busy === "erase"}
                onClick={async () => {
                  const ok = await run(
                    "erase",
                    async () => {
                      await sb(`recruitment/applications/${a.id}`, { method: "DELETE" });
                      return true;
                    },
                    "Erased",
                  );
                  if (ok) onBack();
                }}
              >
                Yes, erase this person and their files
              </Btn>
              <Btn variant="ghost" onClick={() => setErasing(false)}>
                Keep
              </Btn>
            </>
          ) : (
            <Btn variant="ghost" onClick={() => setErasing(true)}>
              Erase applicant data
            </Btn>
          )}
        </div>
      )}
    </div>
  );
}
