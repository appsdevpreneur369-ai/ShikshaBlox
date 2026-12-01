export type Home = {
  students: {
    studentId: string;
    name: string;
    classLabel?: string | null;
    openApplications: number;
    nextDeadline?: string | null;
    accepted?: string | null;
    consent: boolean;
  }[];
  due: {
    studentId: string;
    student: string;
    what: string;
    on: string;
    who?: string | null;
    late: boolean;
  }[];
  staff: { id: string; name: string }[];
};
export type Choice = {
  id: string;
  university: string;
  course: string;
  country: string;
  band: string;
  status: string;
  deadline?: string | null;
  applyThrough?: string | null;
  submittedOn?: string | null;
  decisionOn?: string | null;
  conditions?: string | null;
  scholarship?: string | null;
};
export type Student = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  profile: {
    intended?: string | null;
    countries?: string | null;
    privateNote?: string | null;
    consentOn?: string | null;
    consentSource?: string | null;
    consentReference?: string | null;
    surveyOn?: string | null;
    interests: { code: string; name: string; score: number }[];
  };
  meetings: {
    id: string;
    metOn: string;
    kind: string;
    summary: string;
    privateNote?: string | null;
    nextStep?: string | null;
    nextStepDue?: string | null;
    done: boolean;
    by?: string | null;
  }[];
  choices: Choice[];
  documents: {
    id: string;
    university?: string | null;
    kind: string;
    assignee?: string | null;
    dueOn: string;
    status: string;
    sentOn?: string | null;
    note?: string | null;
  }[];
  tests: { id: string; test: string; takenOn: string; score?: string | null }[];
};
export type Outcomes = {
  students: number;
  byStatus: { label: string; students: number }[];
  acceptedByCountry: { label: string; students: number }[];
  accepted: {
    student: string;
    university: string;
    course: string;
    country: string;
    decisionOn?: string | null;
  }[];
};
export type Send = (path: string, method: string, body: unknown, ok: string) => Promise<boolean>;

export const STATUS: Record<string, string> = {
  SHORTLISTED: "Shortlisted",
  APPLYING: "Preparing",
  SUBMITTED: "Submitted",
  WAITLISTED: "Waiting list",
  OFFER: "Offer",
  CONDITIONAL: "Conditional offer",
  REJECTED: "Not offered",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
  WITHDRAWN: "Withdrawn",
};
/** The steps open from each status; the server checks them again. */
export const NEXT: Record<string, string[]> = {
  SHORTLISTED: ["APPLYING", "WITHDRAWN"],
  APPLYING: ["SUBMITTED", "WITHDRAWN"],
  SUBMITTED: ["OFFER", "CONDITIONAL", "WAITLISTED", "REJECTED", "APPLYING", "WITHDRAWN"],
  WAITLISTED: ["OFFER", "CONDITIONAL", "REJECTED", "WITHDRAWN"],
  CONDITIONAL: ["OFFER", "ACCEPTED", "DECLINED", "REJECTED", "WITHDRAWN"],
  OFFER: ["ACCEPTED", "DECLINED", "WITHDRAWN"],
  ACCEPTED: ["DECLINED", "REJECTED", "WITHDRAWN"],
  DECLINED: ["OFFER", "CONDITIONAL"],
  REJECTED: ["OFFER", "CONDITIONAL"],
  WITHDRAWN: ["SHORTLISTED"],
};
export const BANDS: [string, string][] = [
  ["REACH", "Reach"],
  ["MATCH", "Match"],
  ["SAFETY", "Safety"],
];
export const DOCUMENTS: [string, string][] = [
  ["TRANSCRIPT", "Transcript"],
  ["PREDICTED_GRADES", "Predicted grades"],
  ["COUNSELLOR_RECOMMENDATION", "Counsellor recommendation"],
  ["TEACHER_RECOMMENDATION", "Teacher recommendation"],
  ["SCHOOL_PROFILE", "School profile"],
  ["OTHER", "Other"],
];
export const DOCUMENT_STATUS: [string, string][] = [
  ["REQUESTED", "Asked"],
  ["IN_PROGRESS", "Being written"],
  ["SENT", "Sent"],
  ["DECLINED", "Cannot do it"],
  ["CANCELLED", "Cancelled"],
];
export const TESTS = ["SAT", "ACT", "IELTS", "TOEFL", "PTE", "DUOLINGO", "AP", "OTHER"].map(
  (t) => [t, t === "DUOLINGO" ? "Duolingo" : t === "OTHER" ? "Other" : t] as [string, string],
);
export const MEETINGS: [string, string][] = [
  ["ONE_TO_ONE", "With the student"],
  ["FAMILY", "With the family"],
  ["GROUP", "Group session"],
];
export const label = (list: [string, string][], code: string) =>
  list.find(([k]) => k === code)?.[1] ?? code;
