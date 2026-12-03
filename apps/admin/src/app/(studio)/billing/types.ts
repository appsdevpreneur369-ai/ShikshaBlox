export type TermState = "UPCOMING" | "ACTIVE" | "ENDING_SOON" | "GRACE" | "ENDED" | "CANCELLED";

export type Subscription = {
  id: string;
  organizationId: string;
  planCode: string;
  planName: string;
  billingCycle: "YEARLY" | "MONTHLY";
  startsOn: string;
  endsOn: string;
  listPricePaise: number;
  pricePaise: number;
  onboardingFeePaise: number;
  discountNote?: string | null;
  notes?: string | null;
  status: "ACTIVE" | "CANCELLED";
  state: TermState;
  daysLeft: number;
  cancelReason?: string | null;
  createdAt: string;
};

export type School = {
  organizationId: string;
  slug: string;
  name: string;
  status: string;
  plan?: string | null;
  hasAccount: boolean;
  current?: Subscription | null;
  next?: Subscription | null;
  outstandingPaise: number;
};

export type Account = {
  organizationId: string;
  legalName: string;
  address: string;
  stateCode: string;
  stateName?: string;
  pincode?: string | null;
  gstin?: string | null;
  contactName: string;
  contactEmail?: string | null;
  contactPhone?: string | null;
  notes?: string | null;
};

export type InvoiceLine = {
  lineNo: number;
  description: string;
  sacCode: string;
  periodFrom?: string | null;
  periodTo?: string | null;
  taxablePaise: number;
  planPeriod: boolean;
};

export type Payment = {
  id: string;
  receivedOn: string;
  amountPaise: number;
  tdsPaise: number;
  method: string;
  reference?: string | null;
  status: "RECEIVED" | "VOID";
  voidReason?: string | null;
};

export type Party = Record<string, string | null | undefined>;

export type Invoice = {
  id: string;
  organizationId: string;
  subscriptionId?: string | null;
  invoiceNo: string;
  financialYear: string;
  issuedOn: string;
  dueOn?: string | null;
  seller: Party;
  buyer: Party;
  placeOfSupply: string;
  placeOfSupplyName?: string;
  intraState: boolean;
  gstRateBp: number;
  taxablePaise: number;
  cgstPaise: number;
  sgstPaise: number;
  igstPaise: number;
  totalPaise: number;
  totalInWords: string;
  receivedPaise: number;
  balancePaise: number;
  status: "ISSUED" | "CANCELLED";
  cancelReason?: string | null;
  notes?: string | null;
  lines: InvoiceLine[];
  payments: Payment[];
};

export type Seller = {
  legalName?: string | null;
  tradeName?: string | null;
  gstin?: string | null;
  pan?: string | null;
  stateCode?: string | null;
  stateName?: string | null;
  address?: string | null;
  email?: string | null;
  phone?: string | null;
  sacCode?: string | null;
  gstRateBp: number;
  invoicePrefix: string;
  paymentTerms?: string | null;
  bankDetails?: string | null;
  missing: string[];
};

export type DraftLine = {
  description: string;
  sacCode?: string | null;
  periodFrom?: string | null;
  periodTo?: string | null;
  taxablePaise: number;
  planPeriod?: boolean;
};

export type SchoolDetail = {
  school: School;
  account?: Account | null;
  subscriptions: Subscription[];
  invoices: Invoice[];
};

export const STATE_LABEL: Record<TermState, string> = {
  UPCOMING: "Starts later",
  ACTIVE: "Active",
  ENDING_SOON: "Ending soon",
  GRACE: "Ended: in grace period",
  ENDED: "Ended",
  CANCELLED: "Cancelled",
};

export const STATE_TONE: Record<TermState, "green" | "amber" | "blue" | "gray" | "red"> = {
  UPCOMING: "blue",
  ACTIVE: "green",
  ENDING_SOON: "amber",
  GRACE: "red",
  ENDED: "gray",
  CANCELLED: "gray",
};

export const METHOD_LABEL: Record<string, string> = {
  BANK_TRANSFER: "Bank transfer (NEFT/RTGS/IMPS)",
  UPI: "UPI",
  CHEQUE: "Cheque",
  CASH: "Cash",
  CARD: "Card",
  OTHER: "Other",
};

/** Suggested prices (₹, excluding GST) from the published price list; the form can change them. */
export const PLAN_PRICES: Record<string, { yearly: number; monthly?: number; founding?: number }> =
  {
    WEB_FREE: { yearly: 0 },
    WEB_PRO: { yearly: 7999, monthly: 799, founding: 5999 },
    LITE: { yearly: 19999, founding: 14999 },
    STANDARD: { yearly: 59999, founding: 44999 },
    GLOBAL: { yearly: 249999, founding: 187499 },
  };

export const toPaise = (rupees: string) => Math.round(Number(rupees || "0") * 100);
export const fromPaise = (paise?: number | null) => ((paise ?? 0) / 100).toString();

export const day = (iso?: string | null) =>
  iso
    ? new Date(`${iso}T00:00:00`).toLocaleDateString("en-IN", {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : "—";

export const todayIso = () => {
  const d = new Date();
  const local = new Date(d.getTime() - d.getTimezoneOffset() * 60000);
  return local.toISOString().slice(0, 10);
};

/** One year (or month) from the start, less a day. */
export const defaultEnd = (start: string, cycle: "YEARLY" | "MONTHLY") => {
  if (!start) return "";
  const d = new Date(`${start}T00:00:00Z`);
  if (cycle === "MONTHLY") d.setUTCMonth(d.getUTCMonth() + 1);
  else d.setUTCFullYear(d.getUTCFullYear() + 1);
  d.setUTCDate(d.getUTCDate() - 1);
  return d.toISOString().slice(0, 10);
};

export const newRequestId = () => crypto.randomUUID();
