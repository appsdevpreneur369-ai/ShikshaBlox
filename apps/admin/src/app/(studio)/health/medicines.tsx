"use client";

import { useCallback, useEffect, useState } from "react";
import { Empty, Loading, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { MedicineCard } from "./medicine-card";
import type { Medication } from "./types";

export function Medicines({ onOpen }: { onOpen: (studentId: string) => void }) {
  const [rows, setRows] = useState<Medication[] | null>(null);
  const { run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("medicines", () => sb<Medication[]>("health/medicines"))) ?? []);
  }, [run]);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);
  if (!rows) return <Loading />;
  if (rows.length === 0)
    return <Empty>No current medicines. Add one from a student&apos;s record.</Empty>;
  return (
    <ul className="space-y-2">
      {rows.map((m) => (
        <li key={m.id}>
          <MedicineCard m={m} onChanged={load} onOpen={() => onOpen(m.studentId)} />
        </li>
      ))}
    </ul>
  );
}
