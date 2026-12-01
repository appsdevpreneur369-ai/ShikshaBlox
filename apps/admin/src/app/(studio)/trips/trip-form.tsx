import { RecordForm, type Values } from "@/components/forms";
import type { Trip } from "./types";

/** An instant as the value of a date-time input, in India time. */
const local = (iso: string) =>
  new Date(new Date(iso).getTime() + 330 * 60000).toISOString().slice(0, 16);

export function TripForm({
  trip,
  onSubmit,
  onCancel,
}: {
  trip?: Trip;
  onSubmit: (v: Values) => Promise<unknown>;
  onCancel: () => void;
}) {
  return (
    <RecordForm
      title={trip ? "Change the trip" : "New trip"}
      submit="Save trip"
      initial={
        trip ? { ...trip, startsAt: local(trip.startsAt), endsAt: local(trip.endsAt) } : undefined
      }
      fields={[
        { name: "title", label: "Title", required: true, maxLength: 120 },
        { name: "destination", label: "Destination", required: true, maxLength: 200 },
        { name: "startsAt", label: "Leaves", type: "datetime", required: true },
        { name: "endsAt", label: "Returns", type: "datetime", required: true },
        { name: "meetingPoint", label: "Meeting point", maxLength: 200 },
        { name: "emergencyPhone", label: "Emergency telephone", maxLength: 20 },
        { name: "feePaise", label: "Charge per student (₹)", type: "money" },
        {
          name: "consentBy",
          label: "Answers needed by",
          type: "date",
          hint: "Empty means two days before",
        },
        { name: "purpose", label: "Purpose", type: "textarea", maxLength: 1000 },
        { name: "bring", label: "What to bring and wear", type: "textarea", maxLength: 1000 },
      ]}
      onSubmit={onSubmit}
      onCancel={onCancel}
    />
  );
}
