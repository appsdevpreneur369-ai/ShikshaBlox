"use client";

import { ActivitiesFeature } from "./activities";

/** The parent portal sections that modules plug in (see `useFeature`). */
export function Features() {
  return (
    <>
      <ActivitiesFeature />
    </>
  );
}
