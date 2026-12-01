"use client";

import { useState, type FormEvent } from "react";

export type AlumniEvent = {
  id: string;
  title: string;
  startsAt: string;
  venue?: string | null;
  details?: string | null;
  full: boolean;
};

async function post(path: string, body: Record<string, unknown>) {
  try {
    const res = await fetch(`/api/alumni/${path}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    if (res.ok) return null;
    const data = (await res.json().catch(() => ({}))) as { detail?: string };
    return res.status === 429
      ? "Too many attempts. Please try again later."
      : (data.detail ?? "Something went wrong. Please try again.");
  } catch {
    return "We could not reach the school. Please check your connection.";
  }
}

const values = (form: HTMLFormElement) => Object.fromEntries(new FormData(form).entries());

/** Hidden from people; only automated senders fill it in. */
const Trap = () => (
  <input
    type="text"
    name="website"
    tabIndex={-1}
    autoComplete="off"
    className="hidden"
    aria-hidden
  />
);

function Field({
  name,
  label,
  type = "text",
  required,
  max,
}: {
  name: string;
  label: string;
  type?: string;
  required?: boolean;
  max?: number;
}) {
  return (
    <label className="block text-sm font-semibold">
      {label}
      <input
        className="sb-input mt-1"
        name={name}
        type={type}
        required={required}
        maxLength={max}
      />
    </label>
  );
}

function useSend() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const send = async (path: string, body: Record<string, unknown>) => {
    setBusy(true);
    setError(null);
    const problem = await post(path, body);
    setBusy(false);
    if (problem) setError(problem);
    else setDone(true);
  };
  return { busy, error, done, send };
}

const Problem = ({ text }: { text: string | null }) =>
  text ? (
    <p role="alert" className="font-semibold text-red-700">
      {text}
    </p>
  ) : null;

function EventCard({ e }: { e: AlumniEvent }) {
  const { busy, error, done, send } = useSend();
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const v = values(event.currentTarget);
    void send(`events/${e.id}/replies`, { ...v, guests: Number(v.guests || 0) });
  };
  return (
    <article className="sb-card grid gap-2 p-6">
      <h3 className="text-xl font-bold">{e.title}</h3>
      <p className="font-semibold">
        {new Date(e.startsAt).toLocaleString("en-IN", {
          day: "numeric",
          month: "long",
          year: "numeric",
          hour: "numeric",
          minute: "2-digit",
          timeZone: "Asia/Kolkata",
        })}
        {e.venue ? ` · ${e.venue}` : ""}
      </p>
      {e.details && <p className="sb-muted whitespace-pre-wrap">{e.details}</p>}
      {done ? (
        <p role="status" className="font-semibold text-emerald-700">
          Thank you. We have noted that you are coming.
        </p>
      ) : e.full ? (
        <p className="font-semibold">This event is full.</p>
      ) : (
        <details>
          <summary className="text-primary cursor-pointer font-semibold">I am coming</summary>
          <form className="mt-3 grid gap-3" aria-label={`Reply for ${e.title}`} onSubmit={submit}>
            <Trap />
            <Field name="name" label="Your name" required max={120} />
            <Field name="phone" label="Telephone" type="tel" required max={20} />
            <Field name="guests" label="Guests with you (0 to 5)" type="number" />
            <button
              type="submit"
              disabled={busy}
              className="sb-btn sb-btn-primary justify-self-start"
            >
              Send
            </button>
            <Problem text={error} />
          </form>
        </details>
      )}
    </article>
  );
}

export function AlumniForms({ events }: { events: AlumniEvent[] }) {
  const { busy, error, done, send } = useSend();
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const v = values(event.currentTarget);
    void send("register", {
      ...v,
      batchYear: Number(v.batchYear),
      mayContact: v.mayContact === "on",
      consent: v.consent === "on",
    });
  };
  return (
    <div className="grid gap-10">
      {events.length > 0 && (
        <section aria-labelledby="ev" className="grid gap-4">
          <h2 id="ev" className="text-2xl font-bold">
            Coming events
          </h2>
          {events.map((e) => (
            <EventCard key={e.id} e={e} />
          ))}
        </section>
      )}
      <section aria-labelledby="reg" className="grid gap-4">
        <h2 id="reg" className="text-2xl font-bold">
          Register as an alumnus
        </h2>
        {done ? (
          <p role="status" className="sb-card p-6 font-semibold text-emerald-700">
            Thank you. The school will check your details.
          </p>
        ) : (
          <form
            className="sb-card grid gap-4 p-6"
            aria-label="Alumni registration"
            onSubmit={submit}
          >
            <Trap />
            <Field name="name" label="Full name (as on school records)" required max={120} />
            <Field name="batchYear" label="Year you left" type="number" required />
            <Field name="phone" label="Telephone" type="tel" max={20} />
            <Field name="email" label="Email" type="email" max={200} />
            <Field name="city" label="City" max={80} />
            <Field name="occupation" label="What you do now" max={120} />
            <Field name="mentoringAreas" label="I could guide students in (optional)" max={300} />
            <label className="flex items-start gap-3 text-sm">
              <input type="checkbox" name="mayContact" className="mt-0.5 size-5" />
              The school may send me alumni news and invitations.
            </label>
            <label className="flex items-start gap-3 text-sm">
              <input type="checkbox" name="consent" required className="mt-0.5 size-5" />I agree
              that the school keeps these details for its alumni records. I can ask for them to be
              erased.
            </label>
            <button
              type="submit"
              disabled={busy}
              className="sb-btn sb-btn-primary justify-self-start"
            >
              Register
            </button>
            <Problem text={error} />
          </form>
        )}
      </section>
    </div>
  );
}
