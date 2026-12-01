"use client";

import { useState } from "react";
import { Section, useFeature } from "./shared";

type Boarder = {
  studentId: string;
  name: string;
  hostel: string;
  room: string;
  bed: number;
  warden?: string | null;
  phone?: string | null;
  outings: {
    id: string;
    leavesAt: string;
    returnsAt: string;
    reason: string;
    goingWith: string;
    status: string;
    reply?: string | null;
  }[];
  messages: { id: string; fromSchool: boolean; author: string; body: string; sentAt: string }[];
};

const STATUS: Record<string, string> = {
  REQUESTED: "Waiting for the warden",
  APPROVED: "Approved",
  REJECTED: "Refused",
  OUT: "Out now",
  BACK: "Returned",
  CANCELLED: "Cancelled",
};
const when = (iso: string) =>
  new Date(iso).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
  });

type Act = (action: string, body: Record<string, unknown>) => Promise<boolean>;

export function HostelFeature() {
  const { data, error, busy, act } = useFeature<Boarder[]>("hostel");
  if (!data) return null;
  return (
    <Section id="hostel" title="Hostel" error={error}>
      {data.map((b) => (
        <div key={b.studentId} className="sb-card grid gap-3 p-5 text-sm">
          <p className="text-base font-bold">{b.name}</p>
          <p>
            {b.hostel}, room {b.room}, bed {b.bed}
            {b.warden ? ` · warden ${b.warden}` : ""}
            {b.phone ? ` · ${b.phone}` : ""}
          </p>
          {b.outings.map((o) => (
            <p key={o.id}>
              <span className="font-medium">{STATUS[o.status]}</span> · {when(o.leavesAt)} to{" "}
              {when(o.returnsAt)} with {o.goingWith}
              {o.reply && <span className="sb-muted block">{o.reply}</span>}
              {(o.status === "REQUESTED" || o.status === "APPROVED") && (
                <button
                  type="button"
                  disabled={busy}
                  className="text-primary block font-semibold underline"
                  aria-label={`Cancel outing on ${when(o.leavesAt)}`}
                  onClick={() => void act("cancel", { studentId: b.studentId, outingId: o.id })}
                >
                  Cancel
                </button>
              )}
            </p>
          ))}
          <OutingForm b={b} busy={busy} act={act} />
          <Messages b={b} busy={busy} act={act} />
        </div>
      ))}
    </Section>
  );
}

function OutingForm({ b, busy, act }: { b: Boarder; busy: boolean; act: Act }) {
  const blank = { leavesAt: "", returnsAt: "", goingWith: "", reason: "" };
  const [v, setV] = useState(blank);
  const field = (key: keyof typeof blank, label: string, type = "text") => (
    <label className="block font-semibold">
      {label}
      <input
        className="sb-input mt-1"
        type={type}
        required
        maxLength={type === "text" ? 120 : undefined}
        value={v[key]}
        onChange={(e) => setV({ ...v, [key]: e.target.value })}
      />
    </label>
  );
  return (
    <details>
      <summary className="cursor-pointer font-semibold">Ask for an outing or home leave</summary>
      <form
        className="mt-3 grid gap-3"
        aria-label={`Outing for ${b.name}`}
        onSubmit={async (e) => {
          e.preventDefault();
          if (await act("outing", { studentId: b.studentId, ...v })) setV(blank);
        }}
      >
        {field("leavesAt", "Leaves", "datetime-local")}
        {field("returnsAt", "Returns", "datetime-local")}
        {field("goingWith", "Who will your child go with?")}
        {field("reason", "Reason")}
        <button type="submit" disabled={busy} className="sb-btn sb-btn-primary justify-self-start">
          Send request
        </button>
      </form>
    </details>
  );
}

function Messages({ b, busy, act }: { b: Boarder; busy: boolean; act: Act }) {
  const [body, setBody] = useState("");
  return (
    <details>
      <summary className="cursor-pointer font-semibold">
        Messages with the house parent ({b.messages.length})
      </summary>
      <form
        className="mt-3 grid gap-2"
        aria-label={`Message about ${b.name}`}
        onSubmit={async (e) => {
          e.preventDefault();
          if (await act("message", { studentId: b.studentId, body })) setBody("");
        }}
      >
        <label className="block font-semibold">
          Your message
          <textarea
            className="sb-input mt-1"
            rows={2}
            required
            maxLength={1000}
            value={body}
            onChange={(e) => setBody(e.target.value)}
          />
        </label>
        <button type="submit" disabled={busy} className="sb-btn sb-btn-primary justify-self-start">
          Send
        </button>
      </form>
      {b.messages.map((m) => (
        <p key={m.id} className="mt-2">
          <span className="sb-muted block">
            {m.fromSchool ? m.author : "You"} · {when(m.sentAt)}
          </span>
          {m.body}
        </p>
      ))}
    </details>
  );
}
