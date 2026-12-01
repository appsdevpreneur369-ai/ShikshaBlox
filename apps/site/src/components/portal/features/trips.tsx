"use client";

import { useState } from "react";
import { dayLong, money, Section, useFeature } from "./shared";

type Trip = {
  id: string;
  studentId: string;
  studentName: string;
  title: string;
  destination: string;
  purpose?: string | null;
  startsAt: string;
  endsAt: string;
  meetingPoint?: string | null;
  bring?: string | null;
  emergencyPhone?: string | null;
  feePaise: number;
  consentBy: string;
  consent: "PENDING" | "GIVEN" | "REFUSED";
  open: boolean;
};

const when = (iso: string) =>
  new Date(iso).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
  });

export function TripsFeature() {
  const { data, error, busy, act } = useFeature<Trip[]>("trips");
  if (!data) return null;
  return (
    <Section id="trips" title="Trips and permission slips" error={error}>
      {data.map((t) => (
        <Slip key={t.id + t.studentId} t={t} busy={busy} act={act} />
      ))}
    </Section>
  );
}

function Slip({
  t,
  busy,
  act,
}: {
  t: Trip;
  busy: boolean;
  act: (action: string, body: Record<string, unknown>) => Promise<boolean>;
}) {
  const [changing, setChanging] = useState(false);
  const [signed, setSigned] = useState("");
  const [medical, setMedical] = useState("");
  const [phone, setPhone] = useState("");
  const answer = async (what: "agree" | "refuse") => {
    const ok = await act(what, {
      tripId: t.id,
      studentId: t.studentId,
      signedName: signed,
      medicalNote: medical,
      phone,
    });
    if (ok) setChanging(false);
  };
  return (
    <div className="sb-card grid gap-2 p-5 text-sm">
      <p className="text-base font-bold">
        {t.title} · {t.studentName}
      </p>
      <p>
        {t.destination} · {when(t.startsAt)} to {when(t.endsAt)}
      </p>
      {t.purpose && <p className="sb-muted">{t.purpose}</p>}
      {t.meetingPoint && <p>Meet at: {t.meetingPoint}</p>}
      {t.bring && <p>Bring: {t.bring}</p>}
      {t.emergencyPhone && <p>School contact on the day: {t.emergencyPhone}</p>}
      {t.feePaise > 0 && <p className="font-semibold">Charge: {money(t.feePaise)}</p>}
      {t.consent !== "PENDING" && !changing && (
        <p className="font-semibold">
          {t.consent === "GIVEN" ? "You gave permission." : "You said your child is not coming."}{" "}
          {t.open && (
            <button
              type="button"
              className="text-primary underline"
              onClick={() => setChanging(true)}
            >
              Change
            </button>
          )}
        </p>
      )}
      {(t.consent === "PENDING" || changing) &&
        (t.open ? (
          <form
            className="grid gap-3"
            aria-label={`Permission slip for ${t.title}`}
            onSubmit={(e) => {
              e.preventDefault();
              void answer("agree");
            }}
          >
            <p>Please answer by {dayLong(t.consentBy)}.</p>
            <label className="block font-semibold">
              Medical or other information for the trip leader (optional)
              <textarea
                className="sb-input mt-1"
                rows={2}
                maxLength={1000}
                value={medical}
                onChange={(e) => setMedical(e.target.value)}
              />
            </label>
            <label className="block font-semibold">
              Telephone on the day (optional)
              <input
                className="sb-input mt-1"
                type="tel"
                maxLength={20}
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
              />
            </label>
            <label className="block font-semibold">
              Type your full name to sign
              <input
                className="sb-input mt-1"
                required
                maxLength={120}
                value={signed}
                onChange={(e) => setSigned(e.target.value)}
              />
            </label>
            <div className="flex flex-wrap gap-3">
              <button type="submit" disabled={busy} className="sb-btn sb-btn-primary">
                I give permission
              </button>
              <button
                type="button"
                disabled={busy || !signed.trim()}
                className="sb-btn sb-btn-ghost text-primary"
                onClick={() => void answer("refuse")}
              >
                My child will not go
              </button>
            </div>
          </form>
        ) : (
          <p className="sb-muted">The time for answering has passed. Please contact the school.</p>
        ))}
    </div>
  );
}
