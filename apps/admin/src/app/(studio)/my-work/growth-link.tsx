"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Card } from "@/components/kit";
import { sb } from "@/lib/studio";
import type { Me } from "../growth/types";

/** The way into training and appraisal. Hidden when the school does not use it. */
export function GrowthLink() {
  const [me, setMe] = useState<Me | null>(null);
  useEffect(() => {
    const t = setTimeout(
      () =>
        void sb<Me>("my-growth")
          .then(setMe)
          .catch(() => setMe(null)),
      0,
    );
    return () => clearTimeout(t);
  }, []);
  if (!me) return null;
  const waiting = me.reviews.length + me.peerRequests.length;
  return (
    <Card className="flex flex-wrap items-center justify-between gap-2">
      <div className="text-sm">
        <h2 className="text-base font-semibold">My training and appraisal</h2>
        <p className="text-ink-muted">
          {me.verifiedHours} of {me.targetHours} hours
          {me.due.length ? ` · ${me.due.length} required course(s) to do` : ""}
          {waiting ? ` · ${waiting} request(s) waiting for you` : ""}
        </p>
      </div>
      <Link href="/my-work/growth" className="text-primary text-sm font-semibold underline">
        Open training and appraisal
      </Link>
    </Card>
  );
}
