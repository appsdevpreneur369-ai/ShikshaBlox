"use client";

import { StoreFeature } from "./store";
import { AftercareFeature } from "./aftercare";
import { TripsFeature } from "./trips";
import { SupportFeature } from "./support";
import { BehaviourFeature } from "./behaviour";
import { ActivitiesFeature } from "./activities";

/** The parent portal sections that modules plug in (see `useFeature`). */
export function Features() {
  return (
    <>
      <ActivitiesFeature />
      <BehaviourFeature />
      <SupportFeature />
      <TripsFeature />
      <AftercareFeature />
      <StoreFeature />
    </>
  );
}
