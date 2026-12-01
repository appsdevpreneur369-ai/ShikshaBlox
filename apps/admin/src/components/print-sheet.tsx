"use client";

import { Suspense, type ReactNode } from "react";
import { useSearchParams } from "next/navigation";
import { useLoad } from "@/components/forms";

/**
 * A page to print or save as PDF: loads `path(id)` for the `?id=` in the address and draws it with
 * `children`.
 */
export function PrintSheet<T>({
  title,
  path,
  children,
}: {
  title: string;
  path: (id: string) => string;
  children: (data: T) => ReactNode;
}) {
  return (
    <Suspense>
      <Sheet title={title} path={path}>
        {children}
      </Sheet>
    </Suspense>
  );
}

function Sheet<T>({
  title,
  path,
  children,
}: {
  title: string;
  path: (id: string) => string;
  children: (data: T) => ReactNode;
}) {
  const id = useSearchParams().get("id") ?? "";
  const { data, error } = useLoad<T>(path(encodeURIComponent(id)));
  if (error)
    return (
      <p role="alert" className="p-8 text-red-700">
        {error}
      </p>
    );
  if (!data) return <p className="p-8 text-gray-600">Preparing…</p>;
  return (
    <>
      <div className="mx-auto flex max-w-3xl items-center justify-between gap-3 px-3 py-4 print:hidden">
        <p className="text-sm text-gray-600">{title}</p>
        <button
          type="button"
          onClick={() => window.print()}
          className="rounded-full bg-indigo-700 px-4 py-2 text-sm font-medium text-white"
        >
          Print / save as PDF
        </button>
      </div>
      {children(data)}
    </>
  );
}
