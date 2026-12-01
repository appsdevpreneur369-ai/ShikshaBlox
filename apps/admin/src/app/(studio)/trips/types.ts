export type Trip = {
  id: string;
  number: string;
  title: string;
  destination: string;
  purpose?: string | null;
  startsAt: string;
  endsAt: string;
  meetingPoint?: string | null;
  bring?: string | null;
  emergencyPhone?: string | null;
  feePaise: number;
  consentBy: string;
  status: "PROPOSED" | "APPROVED" | "COMPLETED" | "CANCELLED";
  proposedBy?: string | null;
  approvedBy?: string | null;
  closingNote?: string | null;
  invited: number;
  given: number;
};
export type Member = { userId: string; name: string; duty: "LEAD" | "STAFF" };
export type Pupil = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  consent: "PENDING" | "GIVEN" | "REFUSED";
  source?: string | null;
  signedName?: string | null;
  billed: boolean;
};
export type Detail = {
  trip: Trip;
  approver: boolean;
  canBill: boolean;
  risks: { id: string; hazard: string; level: string; control: string }[];
  staff: Member[];
  students: Pupil[];
  checks: {
    id: string;
    label: string;
    takenAt: string;
    by?: string | null;
    present: number;
    expected: number;
    missing?: string | null;
  }[];
  log: { id: string; note: string; incident: boolean; by?: string | null; writtenAt: string }[];
};
export type Overview = {
  approver: boolean;
  billing: boolean;
  trips: Trip[];
  colleagues: { id: string; name: string }[];
};
export type Pack = {
  school: string;
  trip: Trip;
  staff: Member[];
  students: {
    name: string;
    classLabel?: string | null;
    contacts?: string | null;
    medicalAlerts?: string | null;
    health?: string | null;
    parentNote?: string | null;
  }[];
};

export const STATUS: Record<string, string> = {
  PROPOSED: "Waiting for approval",
  APPROVED: "Approved",
  COMPLETED: "Completed",
  CANCELLED: "Cancelled",
};
export const CONSENT: Record<string, string> = {
  PENDING: "No answer yet",
  GIVEN: "Permission given",
  REFUSED: "Not coming",
};
export const LEVEL: Record<string, string> = { LOW: "Low", MEDIUM: "Medium", HIGH: "High" };
