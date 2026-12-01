export type Policy = { version: number; body: string };
export type Loan = {
  id: string;
  deviceId: string;
  tag: string;
  model: string;
  borrower: string;
  lentOn: string;
  dueOn?: string | null;
  conditionOut: string;
  returnedOn?: string | null;
  acceptedBy?: string | null;
  overdue: boolean;
};
export type Personal = {
  id: string;
  owner: string;
  student: boolean;
  kind: string;
  model: string;
  mac?: string | null;
  status: string;
  acceptedBy: string;
};
export type Ticket = {
  id: string;
  number: string;
  title: string;
  detail?: string | null;
  device?: string | null;
  status: string;
  urgent: boolean;
  reply?: string | null;
  raisedBy?: string | null;
  raisedAt: string;
};
export type Device = {
  id: string;
  tag: string;
  kind: string;
  model: string;
  serial?: string | null;
  warrantyUntil?: string | null;
  condition: string;
  note?: string | null;
  with?: string | null;
};
export type Mine = {
  policy?: Policy | null;
  loans: Loan[];
  personal: Personal[];
  tickets: Ticket[];
};
export type Desk = {
  policy?: Policy | null;
  devices: Device[];
  openLoans: Loan[];
  personal: Personal[];
  tickets: Ticket[];
  staff: { userId: string; name: string }[];
};

export const KIND: Record<string, string> = {
  LAPTOP: "Laptop",
  TABLET: "Tablet",
  DESKTOP: "Desktop",
  PROJECTOR: "Projector",
  PHONE: "Phone",
  NETWORK: "Network equipment",
  OTHER: "Other",
};
export const CONDITION: Record<string, string> = {
  WORKING: "Working",
  REPAIR: "In repair",
  LOST: "Lost",
  RETIRED: "Retired",
};
export const PERSONAL: Record<string, string> = {
  PENDING: "Waiting",
  APPROVED: "Allowed",
  BLOCKED: "Blocked",
};
export const TICKET: Record<string, string> = {
  OPEN: "Open",
  IN_PROGRESS: "Being looked at",
  RESOLVED: "Resolved",
};
