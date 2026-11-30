"use client";

import { useState } from "react";

type State =
  | { status: "idle" | "sending" }
  | { status: "error"; message: string }
  | { status: "sent"; reference: string };

const ACCEPT = "application/pdf,image/jpeg,image/png";

export function JobApplicationForm({
  vacancyId,
  maxFileBytes,
}: {
  vacancyId: string;
  maxFileBytes: number;
}) {
  const [state, setState] = useState<State>({ status: "idle" });
  const max = `${Math.floor(maxFileBytes / (1024 * 1024))} MB`;

  async function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const el = e.currentTarget;
    const fd = new FormData(el);
    const data: Record<string, unknown> = {};
    for (const [k, v] of fd.entries()) if (typeof v === "string") data[k] = v;
    data.consent = data.consent === "on";
    const body = new FormData();
    body.set("data", JSON.stringify(data));
    for (const name of ["resume", "certificate"]) {
      const f = fd.get(name);
      if (f instanceof File && f.size > 0) {
        if (!ACCEPT.split(",").includes(f.type) || f.size > maxFileBytes) {
          setState({
            status: "error",
            message: `Attach a PDF, JPG or PNG file of up to ${max}.`,
          });
          return;
        }
        body.set(name, f, f.name);
      }
    }
    setState({ status: "sending" });
    try {
      const res = await fetch(`/api/job-application/${vacancyId}`, { method: "POST", body });
      const out = (await res.json().catch(() => ({}))) as { reference?: string; detail?: string };
      if (res.ok && out.reference) {
        el.reset();
        setState({ status: "sent", reference: out.reference });
      } else {
        const message =
          res.status === 429
            ? "Too many attempts. Please wait a few minutes and try again."
            : res.status === 404
              ? "This position is no longer open."
              : (out.detail ?? "Something went wrong. Please try again.");
        setState({ status: "error", message });
      }
    } catch {
      setState({
        status: "error",
        message: "We could not reach the school. Please check your connection and try again.",
      });
    }
  }

  if (state.status === "sent") {
    return (
      <div role="status" className="sb-card p-8 text-center">
        <h3 className="text-2xl font-bold">Application sent</h3>
        <p className="sb-muted mt-2">Your application number is</p>
        <p className="text-primary mt-1 text-3xl font-extrabold tracking-wide">{state.reference}</p>
        <p className="sb-muted mt-4 text-sm">
          Please note it down. The school will contact you if you are shortlisted.
        </p>
      </div>
    );
  }

  const field = (
    name: string,
    label: string,
    props: React.InputHTMLAttributes<HTMLInputElement>,
  ) => (
    <label className="block">
      <span className="mb-1.5 block text-sm font-semibold">{label}</span>
      <input name={name} className="sb-input" {...props} />
    </label>
  );

  return (
    <form onSubmit={(e) => void onSubmit(e)} className="space-y-5">
      <div className="grid gap-5 sm:grid-cols-2">
        {field("name", "Your name *", { required: true, maxLength: 120, autoComplete: "name" })}
        {field("phone", "Mobile number *", {
          required: true,
          type: "tel",
          inputMode: "tel",
          maxLength: 20,
          pattern: "[+0-9 \\-]{8,20}",
          autoComplete: "tel",
        })}
        {field("email", "Email", { type: "email", maxLength: 200, autoComplete: "email" })}
        {field("qualification", "Highest qualification", { maxLength: 200 })}
        {field("experienceYears", "Years of experience", {
          type: "number",
          min: 0,
          max: 60,
          step: "0.5",
        })}
        {field("currentEmployer", "Current employer", { maxLength: 160 })}
      </div>
      <label className="block">
        <span className="mb-1.5 block text-sm font-semibold">Why would you like to join us?</span>
        <textarea name="message" rows={4} maxLength={2000} className="sb-input" />
      </label>
      <div className="grid gap-4 sm:grid-cols-2">
        {(
          [
            ["resume", "Résumé *", true],
            ["certificate", "Certificate (optional)", false],
          ] as const
        ).map(([name, label, required]) => (
          <label key={name} className="sb-card block p-4">
            <span className="block text-sm font-semibold">{label}</span>
            <input
              name={name}
              type="file"
              required={required}
              accept={ACCEPT}
              className="file:bg-primary-soft file:text-primary mt-2 block w-full text-sm file:mr-3 file:min-h-11 file:cursor-pointer file:rounded-full file:border-0 file:px-4 file:py-2 file:font-semibold"
            />
            <span className="sb-muted mt-1 block text-xs">PDF, JPG or PNG, up to {max}</span>
          </label>
        ))}
      </div>
      {/* Honeypot: hidden from people, filled by bots. */}
      <label className="hidden" aria-hidden="true">
        Website <input name="website" tabIndex={-1} autoComplete="off" />
      </label>
      <label className="flex cursor-pointer items-start gap-3 text-sm">
        <input
          type="checkbox"
          name="consent"
          required
          className="mt-0.5 h-6 w-6 shrink-0 accent-[var(--sb-color-primary)]"
        />
        <span className="sb-muted">
          I confirm these details are correct and agree that the school may use them and my files to
          consider my application.
        </span>
      </label>
      {state.status === "error" && (
        <p role="alert" className="rounded-xl bg-red-50 px-4 py-3 text-sm font-medium text-red-700">
          {state.message}
        </p>
      )}
      <button
        type="submit"
        disabled={state.status === "sending"}
        className="sb-btn sb-btn-primary sb-focus w-full disabled:opacity-60 sm:w-auto"
      >
        {state.status === "sending" ? "Sending…" : "Send application"}
      </button>
    </form>
  );
}
