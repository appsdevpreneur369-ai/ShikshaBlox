"use client";

import { dayText } from "@/components/forms";
import { PrintSheet } from "@/components/print-sheet";
import { LEVEL, type Achievement } from "../../(studio)/activities/types";

export default function Page() {
  return (
    <PrintSheet<{ school: string; achievement: Achievement }>
      title="Achievement certificate"
      path={(id) => `activities/achievements/${id}/certificate`}
    >
      {({ school, achievement: a }) => (
        <article className="mx-auto max-w-3xl border-8 border-double border-indigo-900 bg-white px-8 py-14 text-center text-gray-900">
          <p className="text-2xl font-bold">{school}</p>
          <p className="mt-6 text-sm tracking-[0.3em] uppercase">Certificate of achievement</p>
          <p className="mt-8 text-lg">This is to certify that</p>
          <p className="mt-3 text-3xl font-bold">{a.studentName}</p>
          {a.classLabel && <p className="mt-1">of {a.classLabel}</p>}
          <p className="mt-6 text-lg leading-relaxed">
            {a.award ? (
              <>
                was awarded <strong>{a.award}</strong> in
              </>
            ) : (
              "is recognised for"
            )}{" "}
            <strong>{a.title}</strong>
            <br />
            at {LEVEL[a.level]?.toLowerCase()} level on {dayText(a.achievedOn)}.
          </p>
          <div className="mt-20 flex justify-between text-sm">
            <p className="border-t border-gray-800 px-6 pt-2">Class teacher</p>
            <p className="border-t border-gray-800 px-6 pt-2">Principal</p>
          </div>
          <p className="mt-6 text-xs text-gray-600">Certificate no. {a.number}</p>
        </article>
      )}
    </PrintSheet>
  );
}
