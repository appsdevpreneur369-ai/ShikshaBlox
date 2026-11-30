export type Course = {
  id: string;
  title: string;
  provider?: string | null;
  category: string;
  hours: number;
  validMonths?: number | null;
  mandatoryFor: "NONE" | "ALL" | "TEACHING" | "NON_TEACHING";
  active: boolean;
};
export type Training = {
  id: string;
  staffId: string;
  staffName: string;
  title: string;
  category: string;
  provider?: string | null;
  completedOn: string;
  hours: number;
  expiresOn?: string | null;
  note?: string | null;
  status: "PENDING" | "VERIFIED" | "REJECTED";
  decisionNote?: string | null;
  fileName?: string | null;
};
export type Due = {
  staffId: string;
  staffName: string;
  courseId: string;
  course: string;
  standing: "MISSING" | "EXPIRED" | "EXPIRING";
  expiresOn?: string | null;
};
export type Summary = {
  targetHours: number;
  yearStart: number;
  from: string;
  hours: { staffId: string; staffName: string; teaching: boolean; hours: number }[];
  due: Due[];
};
export type Criterion = { name: string; weight: number };
export type Cycle = {
  id: string;
  name: string;
  startsOn: string;
  endsOn: string;
  selfDue?: string | null;
  reviewDue?: string | null;
  criteria: Criterion[];
  peerReviews: boolean;
  status: "DRAFT" | "OPEN" | "CLOSED";
  people: number;
  selfDone: number;
  reviewed: number;
  signedOff: number;
};
export type Row = {
  id: string;
  staffId: string;
  staffName: string;
  designation?: string | null;
  reviewerId?: string | null;
  reviewer?: string | null;
  stage: Stage;
  overall?: number | null;
  peers: number;
  peersDone: number;
};
export type Stage = "STARTED" | "SELF_DONE" | "REVIEWED" | "SIGNED_OFF";
export type Assessment = {
  scores: Record<string, number>;
  summary?: string | null;
  submittedAt?: string | null;
};
export type Appraisal = {
  id: string;
  cycle: string;
  cycleStatus: "DRAFT" | "OPEN" | "CLOSED";
  selfDue?: string | null;
  reviewDue?: string | null;
  criteria: Criterion[];
  peerReviews: boolean;
  staffId: string;
  staffName: string;
  reviewer?: string | null;
  stage: Stage;
  goals: {
    id: string;
    title: string;
    measure?: string | null;
    progress: number;
    staffNote?: string | null;
    reviewerNote?: string | null;
  }[];
  self?: Assessment | null;
  review?: Assessment | null;
  developmentPlan?: string | null;
  overall?: number | null;
  acknowledgedAt?: string | null;
  staffComment?: string | null;
  peers: { name?: string | null; strengths?: string | null; suggestions?: string | null }[];
  observations: {
    date: string;
    observer?: string | null;
    scores: Record<string, number>;
    strengths?: string | null;
  }[];
};
export type Ref = {
  id: string;
  cycle: string;
  cycleStatus: string;
  person: string;
  stage: Stage;
};
export type Me = {
  staffRecord: boolean;
  targetHours: number;
  verifiedHours: number;
  yearFrom: string;
  records: Training[];
  due: Due[];
  courses: Course[];
  appraisals: Ref[];
  reviews: Ref[];
  peerRequests: Ref[];
};

export const CATEGORY_LABEL: Record<string, string> = {
  SAFEGUARDING: "Safeguarding",
  FIRST_AID: "First aid",
  SAFETY: "Safety",
  SUBJECT: "Subject",
  TEACHING: "Teaching practice",
  LEADERSHIP: "Leadership",
  COMPLIANCE: "Compliance",
  OTHER: "Other",
};
export const AUDIENCE_LABEL = {
  NONE: "Optional",
  ALL: "Required for all staff",
  TEACHING: "Required for teaching staff",
  NON_TEACHING: "Required for non-teaching staff",
} as const;
export const STAGE_LABEL: Record<Stage, string> = {
  STARTED: "Waiting for self-assessment",
  SELF_DONE: "Waiting for review",
  REVIEWED: "Waiting for sign-off",
  SIGNED_OFF: "Signed off",
};
export const STANDING_LABEL = {
  MISSING: "Not done",
  EXPIRED: "Expired",
  EXPIRING: "Expires soon",
} as const;
export const RECORD_LABEL = {
  PENDING: "Waiting to be checked",
  VERIFIED: "Verified",
  REJECTED: "Not accepted",
} as const;

export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(d.length === 10 ? `${d}T00:00:00` : d),
  );
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
