export type Can = { collect: boolean; manage: boolean; approve: boolean };

export type Head = { id: string; name: string; active: boolean };
export type PlanItem = {
  id: string;
  headId: string;
  head: string;
  label: string;
  dueDate: string;
  amountPaise: number;
  optional: boolean;
};
export type Plan = {
  id: string;
  grade: string;
  name: string;
  totalPaise: number;
  students: number;
  assigned: number;
  items: PlanItem[];
};
export type Settings = {
  receiptPrefix: string;
  upiId?: string | null;
  upiPayee?: string | null;
  receiptNote?: string | null;
  graceDays: number;
  lateFeeType: "NONE" | "FLAT" | "PER_DAY";
  lateFeePaise: number;
  lateFeeCapPaise: number;
};
export type Overview = {
  year: string;
  grades: string[];
  heads: Head[];
  plans: Plan[];
  settings: Settings;
  features: string[];
};

export type Student = {
  id: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  duePaise: number;
};
export type Charge = {
  id: string;
  headId: string;
  head: string;
  label: string;
  kind: "PLAN" | "ADHOC" | "LATE";
  dueDate: string;
  amountPaise: number;
  concessionPaise: number;
  paidPaise: number;
  balancePaise: number;
  overdue: boolean;
  lateFeeNowPaise: number;
  cancelled: boolean;
  cancelReason?: string | null;
  /** For a late fee: the fee it belongs to. */
  lateOf?: string | null;
};
export type Concession = {
  id: string;
  studentId: string;
  studentName: string;
  head?: string | null;
  kind: string;
  percent?: number | null;
  amountPaise?: number | null;
  reason: string;
  status: "PENDING" | "APPROVED" | "REJECTED" | "REVOKED";
  requestedBy?: string | null;
  decidedBy?: string | null;
};
export type Ledger = {
  studentId: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  duePaise: number;
  overduePaise: number;
  paidPaise: number;
  upiLink?: string | null;
  charges: Charge[];
  concessions: Concession[];
  optionalItems: PlanItem[];
};
export type Receipt = {
  id: string;
  receiptNo: string;
  studentId: string;
  studentName: string;
  admissionNo: string;
  classLabel?: string | null;
  paidOn: string;
  mode: Mode;
  reference?: string | null;
  amountPaise: number;
  refundedPaise: number;
  note?: string | null;
  collectedBy?: string | null;
  status: "VALID" | "CANCELLED";
  cancelReason?: string | null;
  school: string;
  footer?: string | null;
  balanceNowPaise: number;
  lines: { head: string; label: string; amountPaise: number }[];
};
export type Refund = {
  id: string;
  paymentId: string;
  receiptNo: string;
  studentName: string;
  amountPaise: number;
  reason: string;
  status: "REQUESTED" | "APPROVED" | "REJECTED" | "PAID";
  creditNoteNo?: string | null;
  mode?: string | null;
  paidOn?: string | null;
  requestedBy?: string | null;
  decidedBy?: string | null;
};
export type Summary = {
  year: string;
  billedPaise: number;
  concessionPaise: number;
  collectedPaise: number;
  outstandingPaise: number;
  overduePaise: number;
  collectedTodayPaise: number;
};
export type DueRow = {
  studentId: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  duePaise: number;
  overduePaise: number;
  oldestDue?: string | null;
  daysOverdue: number;
  guardianPhone?: string | null;
  lastReminded?: string | null;
};
export type DayBook = {
  from: string;
  to: string;
  collectedPaise: number;
  refundedPaise: number;
  netPaise: number;
  byMode: { name: string; amountPaise: number }[];
  byHead: { name: string; amountPaise: number }[];
  receipts: {
    id: string;
    receiptNo: string;
    paidOn: string;
    studentName: string;
    admissionNo: string;
    classLabel?: string | null;
    mode: Mode;
    reference?: string | null;
    amountPaise: number;
    status: "VALID" | "CANCELLED";
    collectedBy?: string | null;
  }[];
};
export type Closing = {
  date: string;
  cashReceivedPaise: number;
  cashRefundedPaise: number;
  expectedPaise: number;
  countedPaise?: number | null;
  note?: string | null;
  closed: boolean;
  cashier?: string | null;
};

export type Mode = "CASH" | "UPI" | "CHEQUE" | "BANK" | "CARD";
export const MODE_LABEL: Record<Mode, string> = {
  CASH: "Cash",
  UPI: "UPI",
  CHEQUE: "Cheque",
  BANK: "Bank transfer",
  CARD: "Card",
};

export const money = (paise: number) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: paise % 100 ? 2 : 0,
  }).format(paise / 100);
/** Rupees typed by a person, as paise; null when it is not a positive amount. */
export const toPaise = (rupees: string) => {
  const n = Math.round(Number(rupees.replace(/,/g, "")) * 100);
  return Number.isFinite(n) && n > 0 ? n : null;
};
export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
