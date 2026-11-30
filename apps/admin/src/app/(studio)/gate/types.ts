export type Visit = {
  id: string;
  passCode: string;
  visitorName: string;
  phone?: string | null;
  company?: string | null;
  purpose: string;
  host?: string | null;
  expectedOn: string;
  people: number;
  vehicleNo?: string | null;
  status: "EXPECTED" | "INSIDE" | "LEFT" | "CANCELLED" | "DENIED";
  idSeen?: string | null;
  badgeNo?: string | null;
  note?: string | null;
  checkedInAt?: string | null;
  checkedOutAt?: string | null;
};
export type Gate = {
  expected: Visit[];
  inside: Visit[];
  done: Visit[];
  hosts: { userId: string; name: string }[];
};
export type Pupil = {
  id: string;
  name: string;
  classLabel?: string | null;
  custody: boolean;
  left: boolean;
};
export type Collector = {
  key: string;
  name: string;
  relation?: string | null;
  phone?: string | null;
  source: "GUARDIAN" | "EARLY_YEARS" | "ADDED";
  id: string;
};
export type Release = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  neededOn: string;
  neededAt?: string | null;
  reason?: string | null;
  collectorName: string;
  collectorRelation?: string | null;
  collectorPhone?: string | null;
  status: "REQUESTED" | "APPROVED" | "REJECTED" | "CANCELLED" | "RELEASED";
  passCode?: string | null;
  method?: "PASS_CODE" | "ID_CHECK" | "OVERRIDE" | null;
  decisionNote?: string | null;
  fromParent: boolean;
  releasedAt?: string | null;
  releasedBy?: string | null;
};
export type Check = {
  student: Pupil;
  custodyNote?: string | null;
  authorised: Collector[];
  notAllowed: string[];
  today: Release[];
};
export type Incident = {
  id: string;
  kind: string;
  occurredAt: string;
  description: string;
  student?: string | null;
  status: "OPEN" | "CLOSED";
  reportedBy?: string | null;
  notes: { note: string; by?: string | null; at: string }[];
};
export type Muster = {
  id: string;
  kind: "DRILL" | "EMERGENCY";
  startedAt: string;
  startedBy?: string | null;
  endedAt?: string | null;
  note?: string | null;
  total: number;
  safe: number;
  missing: number;
  notOnSite: number;
  unknown: number;
  people: {
    id: string;
    type: "STUDENT" | "STAFF" | "VISITOR";
    name: string;
    group: string;
    state: "UNKNOWN" | "SAFE" | "MISSING" | "NOT_ON_SITE";
    markedBy?: string | null;
  }[];
};

export const ID_LABEL: Record<string, string> = {
  NONE: "Not shown",
  AADHAAR: "Aadhaar",
  DRIVING_LICENCE: "Driving licence",
  VOTER_ID: "Voter ID",
  PASSPORT: "Passport",
  WORK_ID: "Work ID card",
  OTHER: "Other",
};
export const INCIDENT_LABEL: Record<string, string> = {
  UNAUTHORISED_PICKUP: "Unauthorised pick-up attempt",
  WATCH_LIST: "Watch list match",
  TRESPASS: "Trespass",
  INJURY: "Injury",
  AGGRESSION: "Aggression or abuse",
  LOST_CHILD: "Child unaccounted for",
  VEHICLE: "Vehicle",
  EMERGENCY: "Emergency",
  OTHER: "Other",
};
export const METHOD_LABEL = {
  PASS_CODE: "Pass code",
  ID_CHECK: "Identity checked",
  OVERRIDE: "Office override",
} as const;
export const RELEASE_LABEL = {
  REQUESTED: "Waiting for the school",
  APPROVED: "Approved",
  REJECTED: "Not approved",
  CANCELLED: "Cancelled",
  RELEASED: "Collected",
} as const;

export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
export const clock = (iso: string) =>
  new Intl.DateTimeFormat("en-IN", {
    hour: "numeric",
    minute: "2-digit",
    timeZone: "Asia/Kolkata",
  }).format(new Date(iso));
export const stamp = (iso: string) =>
  new Intl.DateTimeFormat("en-IN", {
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
    timeZone: "Asia/Kolkata",
  }).format(new Date(iso));
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
