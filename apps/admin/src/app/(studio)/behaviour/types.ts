export type Category = {
  id: string;
  name: string;
  kind: "POSITIVE" | "CONCERN";
  points: number;
  active: boolean;
};
export type Step = { id: string; points: number; windowDays: number; suggestion: string };
export type Entry = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  category: string;
  kind: "POSITIVE" | "CONCERN";
  points: number;
  note?: string | null;
  happenedOn: string;
  familyVisible: boolean;
  recordedBy?: string | null;
  cancelled: boolean;
  cancelReason?: string | null;
  canCancel: boolean;
};
export type Action = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  kind: string;
  scheduledAt: string;
  venue?: string | null;
  reason: string;
  status: string;
  outcome?: string | null;
  familyVisible: boolean;
  acknowledgedAt?: string | null;
  createdBy?: string | null;
};
export type Note = { id: string; body: string; author?: string | null; writtenAt: string };
export type FollowUp = {
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  points: number;
  suggestion: string;
};
export type Overview = {
  manager: boolean;
  actions: boolean;
  notes: boolean;
  stepsAvailable: boolean;
  houses: boolean;
  categories: Category[];
  steps: Step[];
  followUps: FollowUp[];
  recent: Entry[];
  planned: Action[];
};
export type StudentRecord = {
  studentId: string;
  name: string;
  positivePoints: number;
  concernPoints: number;
  entries: Entry[];
  actions: Action[];
  notes: Note[];
};

export const ACTION: Record<string, string> = {
  RESTORATIVE: "Restorative talk",
  MENTORING: "Mentoring",
  PARENT_MEETING: "Parent meeting",
  DETENTION: "Detention",
};
export const ACTION_STATUS: Record<string, string> = {
  PLANNED: "Planned",
  DONE: "Done",
  MISSED: "Did not happen",
  CANCELLED: "Cancelled",
};
