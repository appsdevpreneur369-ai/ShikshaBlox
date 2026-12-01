"use client";

import { GuidanceFeature } from "./guidance";
import { ProgrammeFeature } from "./programme";
import { LearningFeature } from "./learning";
import { DevicesFeature } from "./devices";
import { HostelFeature } from "./hostel";
import { MealsFeature } from "./meals";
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
      <MealsFeature />
      <HostelFeature />
      <DevicesFeature />
      <LearningFeature />
      <ProgrammeFeature />
      <GuidanceFeature />
    </>
  );
}
