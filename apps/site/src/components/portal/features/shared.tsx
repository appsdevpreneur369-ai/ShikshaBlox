"use client";

import { useCallback, useEffect, useState } from "react";
import { call } from "../api";

type View<T> = { data: T | null };

/**
 * One module's page for the family: loads it, and sends the parent's actions. `data` stays null when
 * the school's plan does not include the module.
 */
export function useFeature<T>(key: string) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let live = true;
    void call<View<T>>(`x/${key}`).then((r) => {
      if (live && r.ok) setData(r.data?.data ?? null);
    });
    return () => {
      live = false;
    };
  }, [key]);
  const act = useCallback(
    async (action: string, body: Record<string, unknown>) => {
      setBusy(true);
      setError(null);
      const r = await call<View<T>>(`x/${key}/${action}`, "POST", body);
      setBusy(false);
      if (r.ok) setData(r.data?.data ?? null);
      else setError(r.message ?? "Something went wrong.");
      return r.ok;
    },
    [key],
  );
  return { data, error, busy, act };
}

export function Section({
  id,
  title,
  error,
  children,
}: {
  id: string;
  title: string;
  error?: string | null;
  children: React.ReactNode;
}) {
  return (
    <section aria-labelledby={id} className="grid gap-3">
      <h3 id={id} className="text-lg font-bold">
        {title}
      </h3>
      {children}
      {error && (
        <p role="alert" className="font-semibold text-red-700">
          {error}
        </p>
      )}
    </section>
  );
}

export const dayLong = (iso?: string | null) =>
  iso
    ? new Date(`${iso.slice(0, 10)}T00:00:00`).toLocaleDateString("en-IN", {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : "";

export const money = (paise: number) =>
  `₹${(paise / 100).toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
