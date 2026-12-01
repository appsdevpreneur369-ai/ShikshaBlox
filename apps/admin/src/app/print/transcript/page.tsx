"use client";

import { dayText } from "@/components/forms";
import { PrintSheet } from "@/components/print-sheet";
import { PROJECT_KINDS, programmeName, type Transcript } from "../../(studio)/programmes/types";

export default function Page() {
  return (
    <PrintSheet<Transcript>
      title="Transcript: check it before you sign and send it"
      path={(id) => `programmes/students/${id}/transcript`}
    >
      {(t) => (
        <article className="mx-auto max-w-3xl bg-white p-6 text-sm text-gray-900">
          <h1 className="text-xl font-bold">{t.school}</h1>
          <h2 className="font-semibold">Transcript · {programmeName(t.learner.programme)}</h2>
          <p className="mt-2">
            {t.learner.name} · admission no. {t.admissionNo}
            {t.dateOfBirth ? ` · born ${dayText(t.dateOfBirth)}` : ""}
            {t.learner.session ? ` · ${t.learner.session}` : ""}
          </p>
          <table className="mt-4 w-full border-collapse">
            <caption className="text-left font-semibold">Approved results</caption>
            <thead>
              <tr className="border-b border-gray-400 text-left">
                <th className="py-1">Term</th>
                <th>Course</th>
                <th>Credits</th>
                <th>Grade</th>
              </tr>
            </thead>
            <tbody>
              {t.results.map((r, i) => (
                <tr key={i} className="break-inside-avoid border-b border-gray-200 align-top">
                  <td className="py-1">{r.term}</td>
                  <td>
                    {r.course}
                    {r.level ? ` (${r.level})` : ""}
                    {r.comment && <span className="block text-xs">{r.comment}</span>}
                  </td>
                  <td>{r.credits}</td>
                  <td className="font-semibold">{r.grade ?? "Report"}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {t.results.length === 0 && <p>No approved results yet.</p>}
          {t.gpa && (
            <p className="mt-2">
              Grade point average: {t.gpa.unweighted} unweighted, {t.gpa.weighted} weighted, over{" "}
              {t.gpa.credits} credits.
            </p>
          )}
          {t.predictions.length > 0 && (
            <section className="mt-4">
              <h2 className="font-semibold">Predicted grades</h2>
              <ul>
                {t.predictions.map((p, i) => (
                  <li key={i}>
                    {p.course}
                    {p.level ? ` (${p.level})` : ""}: {p.grade}
                  </li>
                ))}
              </ul>
            </section>
          )}
          {t.projects.length > 0 && (
            <section className="mt-4">
              <h2 className="font-semibold">Projects</h2>
              <ul>
                {t.projects.map((p) => (
                  <li key={p.id}>
                    {PROJECT_KINDS.find(([k]) => k === p.kind)?.[1]}: {p.title}
                  </li>
                ))}
              </ul>
            </section>
          )}
          {t.serviceCompleted > 0 && (
            <p className="mt-2">Service activities signed off: {t.serviceCompleted}</p>
          )}
          {t.schoolProfile && (
            <section className="mt-4">
              <h2 className="font-semibold">About the school</h2>
              <p className="whitespace-pre-wrap">{t.schoolProfile}</p>
            </section>
          )}
          <p className="mt-10">Signature and school seal: ______________________</p>
          <p className="mt-4 text-xs text-gray-600">
            Issued by the school on {dayText(t.issuedOn)}. This is the school&apos;s own record and
            not a document of any examination board.
          </p>
        </article>
      )}
    </PrintSheet>
  );
}
