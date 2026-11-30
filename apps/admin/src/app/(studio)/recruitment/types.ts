export type ChecklistItem = {
  label: string;
  stage: "PRE_JOINING" | "ONBOARDING";
  required: boolean;
  checkKind?: string | null;
};
export type Overview = {
  settings: { criteria: string[]; checklist: ChecklistItem[]; offerTemplate: string };
  features: string[];
};
export type Vacancy = {
  id: string;
  reference: string;
  title: string;
  department?: string | null;
  location?: string | null;
  employmentType: string;
  teaching: boolean;
  openings: number;
  description: string;
  requirements?: string | null;
  closesOn?: string | null;
  onWebsite: boolean;
  status: "DRAFT" | "PENDING" | "OPEN" | "CLOSED";
  reviewNote?: string | null;
  requestedBy?: string | null;
  approvedBy?: string | null;
  applications: number;
  fresh: number;
  joined: number;
};
export type Row = {
  id: string;
  vacancyId: string;
  vacancy: string;
  reference: string;
  name: string;
  phone: string;
  qualification?: string | null;
  experienceYears?: number | null;
  source: string;
  stage: string;
  repeat: boolean;
  createdAt: string;
};
export type FileRef = { id: string; label: string; filename: string; sizeBytes: number };
export type Application = {
  id: string;
  vacancyId: string;
  vacancy: string;
  reference: string;
  name: string;
  phone: string;
  email?: string | null;
  qualification?: string | null;
  experienceYears?: number | null;
  currentEmployer?: string | null;
  message?: string | null;
  source: string;
  stage: string;
  staffId?: string | null;
  createdAt: string;
  files: FileRef[];
  events: { text: string; by?: string | null; at: string }[];
};
export type Card = {
  userId: string;
  name: string;
  scores: Record<string, number>;
  recommendation?: string | null;
  comments?: string | null;
  submittedAt?: string | null;
};
export type Interview = {
  id: string;
  applicationId: string;
  applicant: string;
  vacancy: string;
  startsAt: string;
  kind: string;
  place?: string | null;
  cancelled: boolean;
  panel: Card[];
  averages: Record<string, number>;
};
export type Offer = {
  id: string;
  applicationId: string;
  applicant: string;
  reference: string;
  designation: string;
  joiningDate: string;
  monthlyGross?: number | null;
  respondBy?: string | null;
  letter: string;
  status: "DRAFT" | "APPROVED" | "ACCEPTED" | "DECLINED" | "WITHDRAWN";
  preparedBy?: string | null;
  approvedBy?: string | null;
};
export type JoiningItem = {
  id: string;
  label: string;
  stage: "PRE_JOINING" | "ONBOARDING";
  required: boolean;
  status: "OPEN" | "DONE" | "WAIVED";
  note?: string | null;
  doneBy?: string | null;
};
export type Joining = { offers: Offer[]; items: JoiningItem[] };

export const STAGE_LABEL: Record<string, string> = {
  NEW: "New",
  SHORTLISTED: "Shortlisted",
  INTERVIEW: "Interview",
  SELECTED: "Selected",
  OFFERED: "Offered",
  ACCEPTED: "Offer accepted",
  JOINED: "Joined",
  REJECTED: "Not selected",
  WITHDRAWN: "Withdrawn",
};
export const BY_HAND = ["NEW", "SHORTLISTED", "INTERVIEW", "SELECTED", "REJECTED", "WITHDRAWN"];
export const VACANCY_LABEL = {
  DRAFT: "Draft",
  PENDING: "Waiting for approval",
  OPEN: "Open",
  CLOSED: "Closed",
} as const;
export const VACANCY_TONE = {
  DRAFT: "gray",
  PENDING: "amber",
  OPEN: "green",
  CLOSED: "gray",
} as const;
export const TYPE_LABEL: Record<string, string> = {
  PERMANENT: "Permanent",
  PROBATION: "Probation",
  CONTRACT: "Contract",
  PART_TIME: "Part time",
  VISITING: "Visiting",
};
export const SOURCE_LABEL: Record<string, string> = {
  WEBSITE: "Careers page",
  WALK_IN: "Walk-in",
  REFERRAL: "Referral",
  AGENCY: "Agency",
  OTHER: "Other",
};
export const KIND_LABEL: Record<string, string> = {
  IN_PERSON: "In person",
  ONLINE: "Online",
  PHONE: "Phone",
  DEMO_CLASS: "Demonstration class",
};
export const VERDICT_LABEL: Record<string, string> = {
  STRONG_YES: "Strongly recommend",
  YES: "Recommend",
  NO: "Do not recommend",
  STRONG_NO: "Strongly against",
};

export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(d.length === 10 ? `${d}T00:00:00` : d),
  );
export const when = (iso: string) =>
  new Intl.DateTimeFormat("en-IN", {
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
    timeZone: "Asia/Kolkata",
  }).format(new Date(iso));
export const money = (paise: number) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: paise % 100 ? 2 : 0,
  }).format(paise / 100);
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
