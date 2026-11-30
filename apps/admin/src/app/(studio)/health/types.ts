export type Visit = {
  id: string;
  studentId: string;
  studentName: string;
  classLabel?: string | null;
  arrivedAt: string;
  complaint: string;
  observations?: string | null;
  temperature?: number | null;
  treatment?: string | null;
  outcome?: "BACK_TO_CLASS" | "RESTING" | "SENT_HOME" | "HOSPITAL" | null;
  leftAt?: string | null;
  parentToldAt?: string | null;
  recordedBy?: string | null;
};
export type Pupil = {
  id: string;
  name: string;
  admissionNo: string;
  classLabel?: string | null;
  flagged: boolean;
};
export type Profile = {
  allergies?: string | null;
  conditions?: string | null;
  regularMedicines?: string | null;
  emergencyPlan?: string | null;
  doctor?: string | null;
};
export type Medication = {
  id: string;
  studentId: string;
  studentName: string;
  medicine: string;
  dose: string;
  instructions: string;
  startsOn: string;
  endsOn: string;
  maxPerDay: number;
  status: "WAITING" | "CONSENTED" | "REFUSED" | "STOPPED";
  consentHow?: "PORTAL" | "WRITTEN" | null;
  consentBy?: string | null;
  consentNote?: string | null;
  givenToday: number;
  blocked?: string | null;
  doses: { at: string; note?: string | null; by?: string | null }[];
};
export type HealthRecord = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  dateOfBirth?: string | null;
  bloodGroup?: string | null;
  officeAlert?: string | null;
  profile: Profile;
  guardians: { id: string; name: string; relation?: string | null; phone?: string | null }[];
  medications: Medication[];
  visits: Visit[];
  immunisations: { id: string; vaccine: string; givenOn: string; note?: string | null }[];
  checks: {
    id: string;
    checkedOn: string;
    heightCm?: number | null;
    weightKg?: number | null;
    bmi?: number | null;
    visionLeft?: string | null;
    visionRight?: string | null;
    dental?: string | null;
    remarks?: string | null;
  }[];
};

export const OUTCOME_LABEL = {
  BACK_TO_CLASS: "Back to class",
  RESTING: "Rested, then left",
  SENT_HOME: "Sent home",
  HOSPITAL: "Taken to hospital",
} as const;
export const CONSENT_LABEL = {
  WAITING: "Waiting for a parent",
  CONSENTED: "Parent agreed",
  REFUSED: "Parent refused",
  STOPPED: "Stopped",
} as const;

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
export const stamp = (iso: string) =>
  new Intl.DateTimeFormat("en-IN", {
    day: "numeric",
    month: "short",
    hour: "numeric",
    minute: "2-digit",
    timeZone: "Asia/Kolkata",
  }).format(new Date(iso));
export const todayIst = () =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(new Date());
