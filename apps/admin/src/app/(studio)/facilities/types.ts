export type Ticket = {
  id: string;
  number: string;
  title: string;
  detail?: string | null;
  location: string;
  category: string;
  priority: string;
  status: string;
  dueAt: string;
  overdue: boolean;
  assignee?: string | null;
  vendor?: string | null;
  costPaise: number;
  raisedBy?: string | null;
  notes: { body: string; author?: string | null; writtenAt: string }[];
};
export type Space = {
  id: string;
  name: string;
  kind: string;
  capacity?: number | null;
  needsApproval: boolean;
  active: boolean;
};
export type Booking = {
  id: string;
  space: string;
  startsAt: string;
  endsAt: string;
  purpose: string;
  status: string;
  requestedBy?: string | null;
  mine: boolean;
};
export type Home = { manager: boolean; mine: Ticket[]; spaces: Space[]; bookings: Booking[] };
export type Check = {
  id: string;
  title: string;
  kind: string;
  statutory: boolean;
  everyDays: number;
  nextDue: string;
  responsible?: string | null;
  certificateNo?: string | null;
  certificateExpires?: string | null;
  active: boolean;
  due: boolean;
  expiring: boolean;
};
export type CheckDetail = {
  check: Check;
  history: {
    doneOn: string;
    result: string;
    note: string;
    certificateNo?: string | null;
    by?: string | null;
  }[];
};
export type Work = { tickets: Ticket[]; checks: Check[]; vendors: { id: string; name: string }[] };

export const CATEGORY: Record<string, string> = {
  ELECTRICAL: "Electrical",
  PLUMBING: "Water and plumbing",
  CIVIL: "Building",
  FURNITURE: "Furniture",
  CLEANING: "Cleaning",
  SAFETY: "Safety",
  OTHER: "Other",
};
export const PRIORITY: Record<string, string> = {
  LOW: "Low (a week)",
  NORMAL: "Normal (3 days)",
  HIGH: "High (a day)",
  URGENT: "Urgent (4 hours)",
};
export const TICKET: Record<string, string> = {
  OPEN: "Open",
  IN_PROGRESS: "Being fixed",
  ON_HOLD: "On hold",
  RESOLVED: "Fixed",
  CANCELLED: "Cancelled",
};
export const SPACE: Record<string, string> = {
  ROOM: "Room",
  HALL: "Hall",
  GROUND: "Ground",
  LAB: "Laboratory",
  OTHER: "Other",
};
export const CHECK: Record<string, string> = {
  FIRE: "Fire safety",
  ELECTRICAL: "Electrical",
  LIFT: "Lift",
  WATER: "Water",
  BUILDING: "Building",
  OTHER: "Other",
};
export const RESULT: Record<string, string> = {
  PASS: "Passed",
  ATTENTION: "Passed, needs attention",
  FAIL: "Failed",
};
