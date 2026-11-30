"use client";

import { useCallback, useEffect, useState } from "react";
import { Card, Empty, Loading, PageHeader } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { ApplicantView } from "./applicant-view";
import { Applicants } from "./applicants";
import { Interviews } from "./interviews";
import { Setup } from "./setup";
import { Vacancies } from "./vacancies";
import type { Overview } from "./types";

type Tab = "vacancies" | "applicants" | "interviews" | "setup";

export function RecruitmentPage({ canApprove }: { canApprove: boolean }) {
  const [ov, setOv] = useState<Overview | null>(null);
  const [tab, setTab] = useState<Tab>("vacancies");
  const [vacancy, setVacancy] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setOv(await sb<Overview>("recruitment/overview"));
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
        <PageHeader title="Recruitment" />
        <Card className="max-w-2xl">
          <h2 className="text-lg font-semibold">Recruitment is not part of your plan yet</h2>
          <p className="text-ink-muted mt-2 text-sm">
            It is included in ShikshaBlox Global, and can be added to Standard.
          </p>
        </Card>
      </div>
    );
  if (failed) return <Empty>{failed}</Empty>;
  if (!ov) return <Loading />;

  const tabs: [Tab, string][] = [
    ["vacancies", "Vacancies"],
    ["applicants", "Applicants"],
    ["interviews", "Interviews"],
    ["setup", "Hiring setup"],
  ];

  return (
    <div>
      <PageHeader title="Recruitment" subtitle="From a vacancy to a staff record." />
      <div className="mb-5 flex flex-wrap gap-2">
        {tabs.map(([k, label]) => (
          <button
            key={k}
            type="button"
            onClick={() => {
              setOpen(null);
              if (k === "applicants") setVacancy("");
              setTab(k);
            }}
            className={`rounded-full px-3.5 py-1.5 text-sm font-medium transition ${tab === k ? "bg-primary text-on-primary" : "text-ink-muted hover:text-ink bg-white ring-1 ring-black/10"}`}
          >
            {label}
          </button>
        ))}
      </div>
      {open ? (
        <ApplicantView
          key={open}
          id={open}
          ov={ov}
          canApprove={canApprove}
          onBack={() => setOpen(null)}
        />
      ) : tab === "vacancies" ? (
        <Vacancies
          canApprove={canApprove}
          onApplicants={(id) => {
            setVacancy(id);
            setTab("applicants");
          }}
        />
      ) : tab === "applicants" ? (
        <Applicants vacancy={vacancy} onVacancy={setVacancy} onOpen={setOpen} />
      ) : tab === "interviews" ? (
        <Interviews onOpen={setOpen} />
      ) : (
        <Setup ov={ov} onChange={setOv} />
      )}
    </div>
  );
}
