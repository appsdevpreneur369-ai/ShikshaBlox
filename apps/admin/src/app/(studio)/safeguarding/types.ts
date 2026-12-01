export type Home = {
  duty?: "LEAD" | "DEPUTY" | "COMMITTEE" | null;
  canAppoint: boolean;
  hasCases: boolean;
  referrals: boolean;
  namedAccess: boolean;
  policyAvailable: boolean;
  contacts: { name: string; duty: string; phone?: string | null }[];
  mine: {
    id: string;
    number: string;
    child: string;
    reportedAt: string;
    urgency: string;
    progress: string;
  }[];
  policy?: { version: number; title: string; body: string; acknowledged: boolean } | null;
};
export type CaseRow = {
  id: string;
  number: string;
  child: string;
  classLabel?: string | null;
  category: string;
  urgency: string;
  status: "NEW" | "OPEN" | "CLOSED";
  pocso: boolean;
  reportedAt: string;
  assignedTo?: string | null;
  overdue: number;
};
export type Case = {
  row: CaseRow;
  account: string;
  observedAt: string;
  place?: string | null;
  reportedBy?: string | null;
  aboutStaff?: string | null;
  assignedToId?: string | null;
  closingReason?: string | null;
  team: boolean;
  chronology: {
    id: string;
    kind: string;
    body: string;
    agency?: string | null;
    reference?: string | null;
    dueOn?: string | null;
    doneAt?: string | null;
    author?: string | null;
    writtenAt: string;
  }[];
  access: { userId: string; name: string; reason: string; emergency: boolean; endsAt: string }[];
  otherCases: CaseRow[];
};
export type Register = {
  id: string;
  number: string;
  status: string;
  urgency: string;
  reportedAt: string;
};
export type Person = { userId: string; name: string; duty?: string | null };

export const CATEGORY: Record<string, string> = {
  PHYSICAL: "Physical harm",
  EMOTIONAL: "Emotional harm",
  SEXUAL: "Sexual harm",
  NEGLECT: "Neglect",
  BULLYING: "Bullying",
  ONLINE: "Online safety",
  SELF_HARM: "Self-harm or risk to self",
  OTHER: "Something else",
};
export const URGENCY: Record<string, string> = {
  ROUTINE: "Routine",
  URGENT: "Urgent (today)",
  IMMEDIATE: "Child in danger now",
};
export const DUTY: Record<string, string> = {
  LEAD: "Designated safeguarding lead",
  DEPUTY: "Deputy lead",
  COMMITTEE: "Committee member",
};
export const KIND: Record<string, string> = {
  NOTE: "Note",
  ACTION: "Action",
  MEETING: "Meeting",
  DECISION: "Decision",
  REFERRAL: "Referral",
  ACCESS: "Access",
  STATUS: "Status",
};
export const STATUS: Record<string, string> = { NEW: "New", OPEN: "Open", CLOSED: "Closed" };
