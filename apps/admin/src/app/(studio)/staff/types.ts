export type Settings = {
  employeePrefix: string;
  weeklyOffs: number[];
  leaveYearStart: number;
  selfCheckin: boolean;
  latitude?: number | null;
  longitude?: number | null;
  radiusM: number;
  dayStarts: string;
  lateAfterMinutes: number;
};
export type Holiday = { date: string; name: string };
export type LeaveType = {
  id: string;
  code: string;
  name: string;
  paid: boolean;
  annualDays: number;
  active: boolean;
};
export type Login = { userId: string; name: string; email: string };
export type Overview = {
  active: number;
  teaching: number;
  departments: string[];
  settings: Settings;
  holidays: Holiday[];
  leaveTypes: LeaveType[];
  unlinkedLogins: Login[];
  features: string[];
};
export type Row = {
  id: string;
  employeeCode: string;
  name: string;
  designation?: string | null;
  department?: string | null;
  employmentType: string;
  teaching: boolean;
  status: "ACTIVE" | "EXITED";
  phone?: string | null;
  hasLogin: boolean;
  alerts: number;
};
export type Detail = {
  id: string;
  userId?: string | null;
  login?: string | null;
  employeeCode: string;
  name: string;
  designation?: string | null;
  department?: string | null;
  employmentType: string;
  teaching: boolean;
  status: "ACTIVE" | "EXITED";
  joinDate?: string | null;
  exitDate?: string | null;
  exitReason?: string | null;
  contractEnds?: string | null;
  phone?: string | null;
  email?: string | null;
  dateOfBirth?: string | null;
  gender?: string | null;
  address?: string | null;
  emergencyContact?: string | null;
  qualifications: {
    id: string;
    title: string;
    institution?: string | null;
    year?: number | null;
  }[];
  documents: { id: string; title: string; filename: string; sizeBytes: number }[];
  checks: {
    id: string;
    kind: string;
    status: string;
    checkedOn?: string | null;
    expiresOn?: string | null;
    note?: string | null;
    expired: boolean;
  }[];
};
export type Balance = {
  typeId: string;
  code: string;
  name: string;
  paid: boolean;
  used: number;
  pending: number;
  available: number;
};
export type Application = {
  id: string;
  staffId: string;
  staffName: string;
  type: string;
  paid: boolean;
  from: string;
  to: string;
  halfDay: boolean;
  days: number;
  reason: string;
  status: "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";
  decidedBy?: string | null;
  decisionNote?: string | null;
};
export type Mark = {
  staffId: string;
  name: string;
  employeeCode: string;
  department?: string | null;
  status?: string | null;
  late: boolean;
  checkIn?: string | null;
  checkOut?: string | null;
  source?: "MANUAL" | "SELF" | "LEAVE" | null;
  distanceM?: number | null;
};
export type DaySheet = {
  date: string;
  workingDay: boolean;
  holiday?: string | null;
  staff: Mark[];
};
export type Register = {
  month: string;
  workingDays: number;
  rows: {
    staffId: string;
    employeeCode: string;
    name: string;
    present: number;
    paidLeave: number;
    unpaidLeave: number;
    absent: number;
    unmarked: number;
    lateDays: number;
    lossOfPay: number;
  }[];
};
export type Alert = { staffId: string; name: string; what: string; on?: string | null };

export const MARK_LABEL: Record<string, string> = {
  P: "Present",
  A: "Absent",
  H: "Half day",
  LV: "Leave",
  OD: "On duty",
};
export const TYPE_LABEL: Record<string, string> = {
  PERMANENT: "Permanent",
  PROBATION: "Probation",
  CONTRACT: "Contract",
  PART_TIME: "Part time",
  VISITING: "Visiting",
};
export const CHECK_LABEL: Record<string, string> = {
  POLICE: "Police verification",
  MEDICAL: "Medical fitness",
  SAFEGUARDING: "Safeguarding training",
  REFERENCE: "Reference check",
  OTHER: "Other",
};
export const DAY_LABEL = ["", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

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
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
export const range = (from: string, to: string) =>
  from === to ? day(from) : `${day(from)} to ${day(to)}`;
