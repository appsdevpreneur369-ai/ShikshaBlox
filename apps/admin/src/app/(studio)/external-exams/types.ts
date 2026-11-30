export type Subject = { id: string; code: string; name: string; compulsory: boolean };

export type Session = {
  id: string;
  board: "CBSE" | "ICSE" | "STATE" | "OTHER";
  kind: "REGISTRATION" | "LOC" | "OTHER";
  title: string;
  grades: string[];
  feePaise: number;
  deadline?: string | null;
  minSubjects: number;
  maxSubjects: number;
  status: "OPEN" | "SUBMITTED" | "RESULTS";
  candidates: number;
  subjects: Subject[];
};

export type Candidate = {
  id: string;
  studentId: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  subjectIds: string[];
  category?: string | null;
  cwsn?: string | null;
  feePaid: boolean;
  receiptNo?: string | null;
  rollNo?: string | null;
  result?: string | null;
  excluded: boolean;
  problems: string[];
  results: Record<string, string>;
};

export type ImportResult = { updated: number; errors: string[] };

export type Analysis = {
  appeared: number;
  passed: number;
  passPercent?: number | null;
  subjects: { code: string; name: string; average?: number | null; appeared: number }[];
  toppers: string[];
};

export const BOARD_LABEL: Record<Session["board"], string> = {
  CBSE: "CBSE",
  ICSE: "ICSE / ISC",
  STATE: "State board",
  OTHER: "Other exam",
};
export const KIND_LABEL: Record<Session["kind"], string> = {
  REGISTRATION: "Registration",
  LOC: "List of candidates",
  OTHER: "Other entry",
};
export const STATUS_LABEL: Record<Session["status"], string> = {
  OPEN: "Open",
  SUBMITTED: "Submitted",
  RESULTS: "Results out",
};
export const CATEGORIES = ["GENERAL", "SC", "ST", "OBC", "EWS"];

export const rupees = (paise: number) => `₹${(paise / 100).toLocaleString("en-IN")}`;
export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
