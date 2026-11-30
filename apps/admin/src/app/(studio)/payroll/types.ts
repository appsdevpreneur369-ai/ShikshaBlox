export type PtSlab = { upto: number | null; amount: number; februaryAmount: number | null };
export type TaxSlab = { upto: number | null; pct: number };
export type Rates = {
  lopBasis: "CALENDAR" | "WORKING" | "FIXED_30";
  pfEnabled: boolean;
  pfEmployeePct: number;
  pfEmployerPct: number;
  pfPensionPct: number;
  pfWageCeiling: number;
  pfLimitToCeiling: boolean;
  esiEnabled: boolean;
  esiEmployeePct: number;
  esiEmployerPct: number;
  esiWageLimit: number;
  ptEnabled: boolean;
  ptSlabs: PtSlab[];
  standardDeduction: number;
  rebateLimit: number;
  rebateMax: number;
  cessPct: number;
  taxSlabs: TaxSlab[];
  employerPan?: string | null;
  employerTan?: string | null;
  pfCode?: string | null;
  esiCode?: string | null;
};
export type Component = {
  id: string;
  code: string;
  name: string;
  kind: "EARNING" | "DEDUCTION";
  pfWage: boolean;
  esiWage: boolean;
  taxable: boolean;
  active: boolean;
};
export type Overview = {
  settings: { values: Rates; confirmedBy?: string | null; confirmedAt?: string | null };
  components: Component[];
  features: string[];
};
export type SalaryRow = {
  staffId: string;
  employeeCode: string;
  name: string;
  designation?: string | null;
  effectiveFrom?: string | null;
  gross: number;
  fixedDeductions: number;
  monthlyTds: number;
  bankComplete: boolean;
};
export type Structure = {
  id: string;
  effectiveFrom: string;
  monthlyTds: number;
  pf: boolean;
  esi: boolean;
  pt: boolean;
  note?: string | null;
  lines: { componentId: string; name: string; kind: string; amount: number }[];
};
export type StaffPay = {
  staffId: string;
  employeeCode: string;
  name: string;
  designation?: string | null;
  profile: {
    pan?: string | null;
    uan?: string | null;
    esiNumber?: string | null;
    bankName?: string | null;
    ifsc?: string | null;
    accountEnding?: string | null;
  };
  structures: Structure[];
};
export type TaxEstimate = {
  annualIncome: number;
  standardDeduction: number;
  taxableIncome: number;
  slabTax: number;
  rebate: number;
  cess: number;
  annualTax: number;
  monthlyTds: number;
};
export type RunStatus = "DRAFT" | "APPROVED" | "PAID";
export type RunRow = {
  id: string;
  month: string;
  status: RunStatus;
  people: number;
  earnings: number;
  net: number;
  paidOn?: string | null;
};
export type Run = {
  id: string;
  month: string;
  status: RunStatus;
  lopBasis: string;
  notices: string[];
  calculatedBy?: string | null;
  calculatedAt: string;
  approvedBy?: string | null;
  approvedAt?: string | null;
  paidOn?: string | null;
  paymentRef?: string | null;
  ratesConfirmed: boolean;
  totals: {
    people: number;
    earnings: number;
    deductions: number;
    net: number;
    pfEmployee: number;
    pfPension: number;
    pfEmployer: number;
    esiEmployee: number;
    esiEmployer: number;
    professionalTax: number;
    tds: number;
  };
  slips: {
    id: string;
    staffId: string;
    employeeCode: string;
    name: string;
    basisDays: number;
    unpaidDays: number;
    earnings: number;
    deductions: number;
    net: number;
    warnings: string[];
  }[];
  adjustments: {
    id: string;
    staffId: string;
    staffName: string;
    kind: "EARNING" | "DEDUCTION" | "UNPAID_DAYS" | "TDS" | "EXCLUDE";
    label: string;
    amount: number;
    days?: number | null;
  }[];
};
export type Payslip = {
  id: string;
  school: string;
  month: string;
  status: RunStatus;
  paidOn?: string | null;
  employeeCode: string;
  name: string;
  designation?: string | null;
  pan?: string | null;
  uan?: string | null;
  esiNumber?: string | null;
  bankName?: string | null;
  accountEnding?: string | null;
  basisDays: number;
  unpaidDays: number;
  lines: { label: string; earning: boolean; amount: number }[];
  earnings: number;
  deductions: number;
  net: number;
  netInWords: string;
  employerPf: number;
  employerEsi: number;
};
export type YearRow = {
  staffId: string;
  employeeCode: string;
  name: string;
  pan?: string | null;
  months: number;
  earnings: number;
  taxable: number;
  pf: number;
  professionalTax: number;
  tds: number;
  net: number;
};
export type Statement = {
  school: string;
  employerPan?: string | null;
  employerTan?: string | null;
  financialYear: string;
  employeeCode: string;
  name: string;
  pan?: string | null;
  months: {
    month: string;
    earnings: number;
    taxable: number;
    pf: number;
    professionalTax: number;
    tds: number;
    net: number;
  }[];
  total: YearRow;
  estimate: TaxEstimate;
};

export const RUN_TONE = { DRAFT: "amber", APPROVED: "blue", PAID: "green" } as const;
export const RUN_LABEL = { DRAFT: "Draft", APPROVED: "Approved", PAID: "Paid" } as const;

export const money = (paise: number) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: paise % 100 ? 2 : 0,
  }).format(paise / 100);
/** Rupees typed by a person as paise; null when it is not a number of zero or more. */
export const toPaise = (rupees: string) => {
  const text = rupees.replace(/,/g, "").trim();
  const n = Math.round(Number(text) * 100);
  return text !== "" && Number.isFinite(n) && n >= 0 ? n : null;
};
export const asRupees = (paise: number | null | undefined) =>
  paise == null ? "" : String(paise / 100);
export const monthName = (month: string) =>
  new Intl.DateTimeFormat("en-IN", { month: "long", year: "numeric" }).format(
    new Date(`${month}-01T00:00:00`),
  );
export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
/** "2026-27" for the financial year a month belongs to. */
export const financialYear = (month: string) => {
  const y = Number(month.slice(0, 4));
  const start = Number(month.slice(5, 7)) >= 4 ? y : y - 1;
  return `${start}-${String((start + 1) % 100).padStart(2, "0")}`;
};
