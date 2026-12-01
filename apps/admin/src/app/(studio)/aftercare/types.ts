export type Program = {
  id: string;
  name: string;
  kind: "ACTIVITY" | "DAYCARE";
  description?: string | null;
  provider?: string | null;
  term?: string | null;
  meets?: string | null;
  venue?: string | null;
  capacity: number;
  grades?: string | null;
  bookingOpens: string;
  bookingCloses: string;
  allocation: "FIRST_COME" | "LOTTERY";
  drawn: boolean;
  feePaise: number;
  feeBasis: "TERM" | "MONTH" | "HOUR";
  active: boolean;
  booked: number;
  waiting: number;
  requested: number;
};
export type Place = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  status: "BOOKED" | "WAITING" | "REQUESTED";
  position?: number | null;
  byFamily: boolean;
  arrived?: string | null;
  left?: string | null;
  collectedBy?: string | null;
};
export type Detail = { program: Program; manager: boolean; day: string; places: Place[] };
export type Overview = { manager: boolean; billing: boolean; programs: Program[] };
export type Due = { studentId: string; name: string; amountPaise: number; billed: boolean };

export const BASIS: Record<string, string> = {
  TERM: "per term",
  MONTH: "per month",
  HOUR: "per hour",
};
