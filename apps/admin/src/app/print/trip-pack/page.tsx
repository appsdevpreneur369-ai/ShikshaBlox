"use client";

import { timeText } from "@/components/forms";
import { PrintSheet } from "@/components/print-sheet";
import type { Pack } from "../../(studio)/trips/types";

export default function Page() {
  return (
    <PrintSheet<Pack>
      title="Trip pack: save as PDF to use it without a signal"
      path={(id) => `trips/${id}/pack`}
    >
      {({ school, trip, staff, students }) => (
        <article className="mx-auto max-w-3xl bg-white p-4 text-sm text-gray-900">
          <h1 className="text-xl font-bold">{trip.title}</h1>
          <p>
            {school} · {trip.number} · {trip.destination}
          </p>
          <p>
            {timeText(trip.startsAt)} to {timeText(trip.endsAt)}
            {trip.meetingPoint ? ` · meet at ${trip.meetingPoint}` : ""}
          </p>
          <p className="mt-2 font-bold">
            Emergency: {trip.emergencyPhone} · Police and ambulance: 112
          </p>
          <p>
            Staff: {staff.map((s) => `${s.name}${s.duty === "LEAD" ? " (leader)" : ""}`).join(", ")}
          </p>
          <p className="mt-3 text-xs font-semibold text-red-700">
            Confidential: contains children&apos;s health information. Destroy after the trip.
          </p>
          <ol className="mt-2 divide-y divide-gray-300 border-y border-gray-300">
            {students.map((s, i) => (
              <li key={s.name + i} className="break-inside-avoid py-2">
                <p className="font-semibold">
                  {i + 1}. {s.name} {s.classLabel ? `· ${s.classLabel}` : ""}
                </p>
                <p>Contacts: {s.contacts || "none recorded"}</p>
                {s.medicalAlerts && <p className="font-semibold">Alert: {s.medicalAlerts}</p>}
                {s.health && <p>{s.health}</p>}
                {s.parentNote && <p>Parent&apos;s note: {s.parentNote}</p>}
              </li>
            ))}
          </ol>
          <p className="mt-2">{students.length} students with permission.</p>
        </article>
      )}
    </PrintSheet>
  );
}
