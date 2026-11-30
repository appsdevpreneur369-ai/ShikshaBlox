export type Vehicle = {
  id: string;
  registration: string;
  name?: string | null;
  kind: string;
  capacity: number;
  contractor?: string | null;
  fitnessUntil?: string | null;
  permitUntil?: string | null;
  insuranceUntil?: string | null;
  pollutionUntil?: string | null;
  taxUntil?: string | null;
  trackingUrl?: string | null;
  active: boolean;
};
export type Crew = {
  id: string;
  kind: "DRIVER" | "ATTENDANT";
  name: string;
  phone: string;
  userId?: string | null;
  login?: string | null;
  licenceNo?: string | null;
  licenceUntil?: string | null;
  policeCheckedUntil?: string | null;
  active: boolean;
};
export type Stop = {
  id: string;
  position: number;
  name: string;
  pickupTime?: string | null;
  dropTime?: string | null;
  feePaise: number;
  riders: number;
};
export type Route = {
  id: string;
  code: string;
  name: string;
  vehicleId?: string | null;
  vehicle?: string | null;
  capacity?: number | null;
  driverId?: string | null;
  driver?: string | null;
  attendantId?: string | null;
  attendant?: string | null;
  active: boolean;
  pickupRiders: number;
  dropRiders: number;
  stops: Stop[];
};
export type Overview = {
  settings: { boardingAlerts: boolean; oneWayPercent: number };
  vehicles: Vehicle[];
  crew: Crew[];
  routes: Route[];
  alerts: { subject: string; what: string; until?: string | null; expired: boolean }[];
  logins: { userId: string; name: string }[];
  features: string[];
};
export type Seat = {
  id: string;
  studentId: string;
  studentName: string;
  admissionNo: string;
  classLabel?: string | null;
  routeId: string;
  route: string;
  stopId: string;
  stop: string;
  direction: "BOTH" | "PICKUP" | "DROP";
  startsOn: string;
  endsOn?: string | null;
};
export type TripSummary = {
  id: string;
  route: string;
  direction: "PICKUP" | "DROP";
  status: "RUNNING" | "ENDED";
  startedAt: string;
  endedAt?: string | null;
  riders: number;
  travelled: number;
  absent: number;
  open: number;
  extras: number;
  delayMinutes?: number | null;
  overrideReason?: string | null;
};

export const DIRECTION_LABEL = {
  BOTH: "Both ways",
  PICKUP: "To school only",
  DROP: "From school only",
} as const;
export const LEG_LABEL = { PICKUP: "To school", DROP: "From school" } as const;
export const VEHICLE_LABEL: Record<string, string> = {
  BUS: "Bus",
  MINIBUS: "Minibus",
  VAN: "Van",
  CAR: "Car",
  OTHER: "Other",
};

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
export const money = (paise: number) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: paise % 100 ? 2 : 0,
  }).format(paise / 100);
