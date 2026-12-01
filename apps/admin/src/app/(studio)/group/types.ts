export type Membership = {
  id: string;
  groupName: string;
  leadName: string;
  status: "INVITED" | "JOINED";
  shareStudents: boolean;
  shareAttendance: boolean;
  shareFees: boolean;
};
export type Home = {
  school: string;
  code: string;
  entitled: boolean;
  group?: { id: string; name: string } | null;
  members: {
    id: string;
    school: string;
    status: "INVITED" | "JOINED";
    shareStudents: boolean;
    shareAttendance: boolean;
    shareFees: boolean;
  }[];
  memberships: Membership[];
  policies: {
    id: string;
    groupId: string;
    title: string;
    body: string;
    version: number;
    adoptedVersion?: number | null;
    localNote?: string | null;
    adoptions: number;
  }[];
  campuses: { organizationId: string; name: string }[];
  transfers: {
    id: string;
    incoming: boolean;
    studentName: string;
    from: string;
    to: string;
    status: string;
    reply?: string | null;
    details?: {
      grade: string;
      gender?: string | null;
      guardians: { name: string; phone: string; relation?: string | null }[];
    } | null;
    offeredAt: string;
  }[];
};
export type Row = {
  school: string;
  lead: boolean;
  students?: number | null;
  staff?: number | null;
  attendancePercent?: number | null;
  collectedPaise?: number | null;
  overduePaise?: number | null;
};
export type Send = (path: string, method: string, body: unknown, ok: string) => Promise<boolean>;
