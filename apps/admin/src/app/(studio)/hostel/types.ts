export type House = {
  id: string;
  name: string;
  kind: string;
  wardenUserId?: string | null;
  warden?: string | null;
  phone?: string | null;
  rooms: { id: string; name: string; beds: number; taken: number }[];
};
export type Boarder = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  hostelId: string;
  hostel: string;
  room: string;
  bed: number;
  monthlyPaise: number;
  mess: string;
  away: boolean;
};
export type Outing = {
  id: string;
  studentId: string;
  studentName: string;
  leavesAt: string;
  returnsAt: string;
  reason: string;
  goingWith: string;
  status: string;
  reply?: string | null;
  overdue: boolean;
};
export type Visitor = {
  id: string;
  studentName: string;
  visitor: string;
  relation: string;
  arrivedAt: string;
  leftAt?: string | null;
};
export type Home = {
  manager: boolean;
  billing: boolean;
  houses: House[];
  boarders: Boarder[];
  outings: Outing[];
  visitors: Visitor[];
  wardens: { id: string; name: string }[];
};
export type RollCall = {
  takenAt?: string | null;
  marks: { studentId: string; name: string; room: string; status?: string | null }[];
};
export type Message = {
  id: string;
  fromSchool: boolean;
  author: string;
  body: string;
  sentAt: string;
};

export const KIND: Record<string, string> = { BOYS: "Boys", GIRLS: "Girls", MIXED: "Mixed" };
export const MESS: Record<string, string> = {
  VEGETARIAN: "Vegetarian mess",
  NON_VEGETARIAN: "Non-vegetarian mess",
  NONE: "No mess",
};
export const OUTING: Record<string, string> = {
  REQUESTED: "Asked",
  APPROVED: "Approved",
  REJECTED: "Refused",
  OUT: "Out",
  BACK: "Returned",
  CANCELLED: "Cancelled",
};
export const MARK: Record<string, string> = {
  PRESENT: "Present",
  ABSENT: "Absent",
  OUT: "Out",
  SICK: "Sick",
};
