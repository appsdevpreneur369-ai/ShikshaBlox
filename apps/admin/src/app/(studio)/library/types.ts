export type Settings = {
  studentLimit: number;
  staffLimit: number;
  studentDays: number;
  staffDays: number;
  renewals: number;
  finePerDayPaise: number;
  fineCapPaise: number;
  holdDays: number;
};
export type Overview = {
  settings: Settings;
  titles: number;
  copies: number;
  out: number;
  overdue: number;
  waiting: number;
  finesDuePaise: number;
  fees: boolean;
  messaging: boolean;
};
export type Title = {
  id: string;
  kind: "BOOK" | "PERIODICAL" | "MEDIA" | "ONLINE";
  title: string;
  authors?: string | null;
  isbn?: string | null;
  publisher?: string | null;
  publishedYear?: number | null;
  category?: string | null;
  language?: string | null;
  shelf?: string | null;
  resourceUrl?: string | null;
  copies: number;
  available: number;
  waiting: number;
};
export type Copy = {
  id: string;
  accessionNo: string;
  condition: "GOOD" | "DAMAGED" | "LOST" | "WITHDRAWN";
  pricePaise?: number | null;
  state: "AVAILABLE" | "OUT" | "HELD" | "DAMAGED" | "LOST" | "WITHDRAWN";
  borrower?: string | null;
  dueOn?: string | null;
};
export type Detail = {
  title: Title;
  copies: Copy[];
  reservations: { id: string; borrower: string; status: string; readyUntil?: string | null }[];
};
export type Loan = {
  id: string;
  titleId: string;
  title: string;
  accessionNo: string;
  borrowerType: "STUDENT" | "STAFF";
  borrowerId: string;
  borrower: string;
  issuedOn: string;
  dueOn: string;
  returnedOn?: string | null;
  renewals: number;
  daysLate: number;
  finePaise: number;
  fineStatus: "NONE" | "DUE" | "PAID" | "WAIVED" | "BILLED";
  fineNote?: string | null;
};
export type Reservation = {
  id: string;
  titleId: string;
  title: string;
  status: "WAITING" | "READY";
  readyUntil?: string | null;
  accessionNo?: string | null;
};
export type Person = { type: "STUDENT" | "STAFF"; id: string; name: string; group: string };
export type Account = {
  person: Person;
  limit: number;
  blocked?: string | null;
  loans: Loan[];
  fines: Loan[];
  reservations: Reservation[];
};

export const KIND_LABEL = {
  BOOK: "Book",
  PERIODICAL: "Periodical",
  MEDIA: "CD, DVD or kit",
  ONLINE: "Online resource",
} as const;
export const STATE_LABEL = {
  AVAILABLE: "On the shelf",
  OUT: "Out",
  HELD: "Held for a reader",
  DAMAGED: "Damaged",
  LOST: "Lost",
  WITHDRAWN: "Withdrawn",
} as const;

export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
export const rupees = (paise: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(paise / 100);
export const toPaise = (v: string) => Math.round(Number(v || 0) * 100);
