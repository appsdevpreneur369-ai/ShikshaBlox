"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { SOURCE_LABEL, STAGE_LABEL, day, type Row, type Vacancy } from "./types";

export function Applicants({
  vacancy,
  onVacancy,
  onOpen,
}: {
  vacancy: string;
  onVacancy: (id: string) => void;
  onOpen: (id: string) => void;
}) {
  const [vacancies, setVacancies] = useState<Vacancy[]>([]);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [stage, setStage] = useState("");
  const [q, setQ] = useState("");
  const [adding, setAdding] = useState(false);
  const { run } = useAction();
  const load = useCallback(async () => {
    const query = new URLSearchParams();
    if (vacancy) query.set("vacancyId", vacancy);
    if (stage) query.set("stage", stage);
    if (q.trim()) query.set("q", q.trim());
    setRows((await run("list", () => sb<Row[]>(`recruitment/applications?${query}`))) ?? []);
  }, [vacancy, stage, q, run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 250);
    return () => clearTimeout(t);
  }, [load]);
  useEffect(() => {
    const t = setTimeout(
      () =>
        void run("vacancies", () => sb<Vacancy[]>("recruitment/vacancies")).then((r) =>
          setVacancies(r ?? []),
        ),
      0,
    );
    return () => clearTimeout(t);
  }, [run]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2">
        <select
          aria-label="Vacancy"
          className={`${inputCls} w-auto! max-w-full`}
          value={vacancy}
          onChange={(e) => onVacancy(e.target.value)}
        >
          <option value="">All vacancies</option>
          {vacancies.map((v) => (
            <option key={v.id} value={v.id}>
              {v.title}
            </option>
          ))}
        </select>
        <select
          aria-label="Stage"
          className={`${inputCls} w-auto!`}
          value={stage}
          onChange={(e) => setStage(e.target.value)}
        >
          <option value="">All stages</option>
          {Object.entries(STAGE_LABEL).map(([k, v]) => (
            <option key={k} value={k}>
              {v}
            </option>
          ))}
        </select>
        <input
          aria-label="Search applicants"
          placeholder="Name, number or mobile"
          className={`${inputCls} max-w-xs`}
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <Btn onClick={() => setAdding(!adding)}>Add an applicant</Btn>
      </div>
      {adding && (
        <AddForm
          vacancies={vacancies.filter((v) => v.status !== "CLOSED")}
          preset={vacancy}
          onDone={(id) => {
            setAdding(false);
            if (id) onOpen(id);
          }}
        />
      )}
      {!rows ? (
        <Loading />
      ) : rows.length === 0 ? (
        <Empty>No applications match.</Empty>
      ) : (
        <ul className="divide-y divide-black/5 rounded-2xl bg-white shadow-sm ring-1 ring-black/5">
          {rows.map((r) => (
            <li key={r.id}>
              <button
                type="button"
                onClick={() => onOpen(r.id)}
                className="flex w-full flex-wrap items-center justify-between gap-2 px-4 py-3 text-left text-sm hover:bg-black/[0.02]"
              >
                <span>
                  <span className="font-semibold">{r.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {r.vacancy} · {SOURCE_LABEL[r.source]} · {day(r.createdAt)}
                    {r.experienceYears != null ? ` · ${r.experienceYears} yrs` : ""}
                  </span>
                </span>
                <span className="flex items-center gap-2">
                  {r.repeat && <Badge tone="amber">Applied before</Badge>}
                  <Badge tone={r.stage === "NEW" ? "blue" : "gray"}>{STAGE_LABEL[r.stage]}</Badge>
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function AddForm({
  vacancies,
  preset,
  onDone,
}: {
  vacancies: Vacancy[];
  preset: string;
  onDone: (id?: string) => void;
}) {
  const [f, setF] = useState({
    vacancy: preset,
    name: "",
    phone: "",
    email: "",
    qualification: "",
    source: "WALK_IN",
  });
  const { busy, run } = useAction();
  const text = (k: "name" | "phone" | "email" | "qualification", label: string) => (
    <Field label={label}>
      <input
        className={inputCls}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <Card className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="For the vacancy">
          <select
            className={inputCls}
            value={f.vacancy}
            onChange={(e) => setF({ ...f, vacancy: e.target.value })}
          >
            <option value="">Choose…</option>
            {vacancies.map((v) => (
              <option key={v.id} value={v.id}>
                {v.title}
              </option>
            ))}
          </select>
        </Field>
        {text("name", "Applicant's name")}
        {text("phone", "Mobile number")}
        {text("email", "Email address")}
        {text("qualification", "Qualification")}
        <Field label="Came through">
          <select
            className={inputCls}
            value={f.source}
            onChange={(e) => setF({ ...f, source: e.target.value })}
          >
            {["WALK_IN", "REFERRAL", "AGENCY", "OTHER"].map((s) => (
              <option key={s} value={s}>
                {SOURCE_LABEL[s]}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <div className="flex gap-2">
        <Btn
          variant="primary"
          busy={busy === "add"}
          disabled={!f.vacancy || !f.name.trim() || !f.phone.trim()}
          onClick={async () => {
            const r = await run(
              "add",
              () =>
                sb<{ id: string }>(`recruitment/vacancies/${f.vacancy}/applications`, {
                  body: {
                    name: f.name,
                    phone: f.phone,
                    email: f.email || null,
                    qualification: f.qualification || null,
                    source: f.source,
                  },
                }),
              "Added",
            );
            if (r) onDone(r.id);
          }}
        >
          Save applicant
        </Btn>
        <Btn variant="ghost" onClick={() => onDone()}>
          Cancel
        </Btn>
      </div>
    </Card>
  );
}
