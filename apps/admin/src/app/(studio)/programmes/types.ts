export type Course = {
  id: string;
  programme: string;
  name: string;
  grading: string;
  criteria: string[];
  boundaries: number[];
  credits: number;
  weighted: boolean;
  teacherId?: string | null;
  teacher?: string | null;
  active: boolean;
  mine: boolean;
  students: number;
};
export type Learner = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  programme: string;
  session?: string | null;
};
export type Home = {
  coordinator: boolean;
  settings: { schoolProfile?: string | null; sharePredictions: boolean };
  courses: Course[];
  students: Learner[];
  teachers: { id: string; name: string }[];
  waiting: {
    kind: "result" | "prediction";
    id: string;
    studentId: string;
    student: string;
    course: string;
    term?: string | null;
    grade?: string | null;
    detail?: string | null;
    by?: string | null;
  }[];
};
type Levels = {
  a?: number | null;
  b?: number | null;
  c?: number | null;
  d?: number | null;
};
export type Row = {
  enrolmentId: string;
  studentId: string;
  student: string;
  courseId: string;
  course: string;
  grading: string;
  criteria: string[];
  level?: string | null;
  judgements: (Levels & {
    id: string;
    title: string;
    assessedOn: string;
    comment?: string | null;
    by?: string | null;
    mine: boolean;
  })[];
  results: (Levels & {
    id: string;
    term: string;
    grade?: string | null;
    comment?: string | null;
    status: "DRAFT" | "APPROVED";
  })[];
  predictions: {
    id: string;
    grade: string;
    rationale: string;
    status: "PROPOSED" | "APPROVED" | "RETURNED";
    proposedBy?: string | null;
    proposedAt: string;
    decisionNote?: string | null;
    mine: boolean;
  }[];
  suggested: (number | null)[];
};
export type Project = {
  id: string;
  kind: string;
  title: string;
  supervisor?: string | null;
  dueOn?: string | null;
  status: string;
  grade?: string | null;
  notes: { notedOn: string; note: string; by?: string | null }[];
};
export type Activity = {
  id: string;
  title: string;
  strands: string[];
  startsOn: string;
  endsOn?: string | null;
  outcomes: number[];
  supervisorId?: string | null;
  supervisor?: string | null;
  reflection?: string | null;
  status: "PROPOSED" | "APPROVED" | "COMPLETED";
};
export type Profile = {
  learner: Learner;
  tokGrade?: string | null;
  eeGrade?: string | null;
  casMet: boolean;
  courses: Row[];
  diploma?: {
    assessable: boolean;
    total?: number | null;
    core?: number | null;
    unmet: string[];
  } | null;
  projects: Project[];
  activities: Activity[];
};
export type Transcript = {
  school: string;
  schoolProfile?: string | null;
  learner: Learner;
  dateOfBirth?: string | null;
  admissionNo: string;
  results: TranscriptLine[];
  predictions: TranscriptLine[];
  gpa?: { unweighted: number; weighted: number; credits: number } | null;
  projects: Project[];
  serviceCompleted: number;
  issuedOn: string;
};
type TranscriptLine = {
  course: string;
  level?: string | null;
  term?: string | null;
  grade?: string | null;
  credits: number;
  comment?: string | null;
};

export type Send = (path: string, method: string, body: unknown, ok: string) => Promise<boolean>;

export const PROGRAMMES: [string, string][] = [
  ["PYP", "IB Primary Years"],
  ["MYP", "IB Middle Years"],
  ["DP", "IB Diploma"],
  ["CP", "IB Career-related"],
  ["CAMBRIDGE", "Cambridge"],
  ["AP", "Advanced Placement"],
  ["US", "US-style high school"],
];
export const programmeName = (code: string) => PROGRAMMES.find(([k]) => k === code)?.[1] ?? code;

export const GRADINGS: [string, string][] = [
  ["CRITERIA", "Four criteria (0–8), grade 1–7"],
  ["SEVEN", "Grade 1–7"],
  ["LETTER", "Letters A*–G"],
  ["NINE", "Grades 9–1"],
  ["FIVE", "Grade 1–5"],
  ["GPA", "Letters A+–F with credits"],
  ["NARRATIVE", "Written report only"],
];

const down = (n: number) => Array.from({ length: n }, (_, i) => String(n - i));
export const GRADES: Record<string, string[]> = {
  CRITERIA: [...down(7), "N"],
  SEVEN: [...down(7), "N"],
  LETTER: ["A*", "A", "B", "C", "D", "E", "F", "G", "U"],
  NINE: [...down(9), "U"],
  FIVE: down(5),
  GPA: ["A+", "A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D+", "D", "D-", "F"],
  NARRATIVE: [],
};

export const PROJECT_KINDS: [string, string][] = [
  ["EXTENDED_ESSAY", "Extended essay"],
  ["TOK_ESSAY", "Theory of knowledge essay"],
  ["TOK_EXHIBITION", "Theory of knowledge exhibition"],
  ["INTERNAL_ASSESSMENT", "Internal assessment"],
  ["PERSONAL_PROJECT", "Personal project"],
  ["COMMUNITY_PROJECT", "Community project"],
  ["EXHIBITION", "Primary years exhibition"],
  ["REFLECTIVE_PROJECT", "Reflective project"],
];
export const PROJECT_STATUS: [string, string][] = [
  ["PLANNED", "Planned"],
  ["IN_PROGRESS", "In progress"],
  ["SUBMITTED", "Submitted"],
  ["ASSESSED", "Assessed"],
];
export const OUTCOMES = [
  "Own strengths and growth",
  "New challenges and skills",
  "Planning and initiative",
  "Commitment",
  "Working with others",
  "Issues that matter widely",
  "Ethics of choices",
];
export const STRANDS: [string, string][] = [
  ["CREATIVITY", "Creativity"],
  ["ACTIVITY", "Activity"],
  ["SERVICE", "Service"],
];
