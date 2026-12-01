export type Referral = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  reason: string;
  urgent: boolean;
  status: string;
  reply?: string | null;
  referredBy?: string | null;
  referredAt: string;
};
export type Plan = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  kind: string;
  title: string;
  needs?: string | null;
  classroom?: string | null;
  familySummary?: string | null;
  status: string;
  startsOn: string;
  reviewOn?: string | null;
  reviewDue: boolean;
  coordinator?: string | null;
  sharedWithFamily: boolean;
  agreedAt?: string | null;
};
export type PlanDetail = {
  plan: Plan;
  goals: { id: string; goal: string; measure?: string | null; progress: string }[];
  sessions: {
    id: string;
    kind: string;
    heldOn: string;
    minutes?: number | null;
    note?: string | null;
    confidential: boolean;
    author?: string | null;
  }[];
};
export type Home = {
  mine: Referral[];
  classroom: {
    studentId: string;
    studentName: string;
    classLabel?: string | null;
    title: string;
    classroom: string;
  }[];
};
export type Overview = { waiting: Referral[]; plans: Plan[] };

export const KIND: Record<string, string> = {
  LEARNING: "Learning plan (IEP)",
  ACCOMMODATION: "Classroom or exam accommodation",
  LANGUAGE: "Language support",
  COUNSELLING: "Counselling",
  OTHER: "Other support",
};
export const STATUS: Record<string, string> = {
  DRAFT: "Draft",
  ACTIVE: "Running",
  CLOSED: "Closed",
  WAITING: "Waiting",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
};
export const PROGRESS: Record<string, string> = {
  NOT_STARTED: "Not started",
  WORKING: "Working on it",
  MET: "Met",
  DROPPED: "Dropped",
};
export const SESSION: Record<string, string> = {
  SESSION: "Session",
  INTERVENTION: "Intervention",
  MEETING: "Meeting",
  REVIEW: "Review",
};
