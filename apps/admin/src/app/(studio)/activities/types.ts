export type House = {
  id: string;
  name: string;
  colour: string;
  motto?: string | null;
  members: number;
  points: number;
};
export type Point = {
  id: string;
  house: string;
  colour: string;
  studentName?: string | null;
  points: number;
  reason: string;
  awardedBy?: string | null;
  awardedAt: string;
  cancelled: boolean;
  canCancel: boolean;
};
export type Overview = {
  manager: boolean;
  clubs: boolean;
  certificates: boolean;
  year: string;
  houses: House[];
  recent: Point[];
};
export type Club = {
  id: string;
  name: string;
  kind: "CLUB" | "TEAM";
  description?: string | null;
  leaderUserId?: string | null;
  leader?: string | null;
  meets?: string | null;
  venue?: string | null;
  capacity?: number | null;
  signupOpen: boolean;
  active: boolean;
  enrolled: number;
  waiting: number;
  mine: boolean;
};
export type Member = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  status: "ENROLLED" | "WAITING";
  byFamily: boolean;
  presentToday?: boolean | null;
  attended: number;
  sessions: number;
};
export type Fixture = {
  id: string;
  title: string;
  opponent?: string | null;
  venue?: string | null;
  startsAt: string;
  status: "SCHEDULED" | "PLAYED" | "CANCELLED";
  result?: string | null;
  score?: string | null;
  note?: string | null;
};
export type Detail = { club: Club; date: string; members: Member[]; fixtures: Fixture[] };
export type Achievement = {
  id: string;
  studentName: string;
  classLabel?: string | null;
  club?: string | null;
  title: string;
  level: string;
  award?: string | null;
  achievedOn: string;
  number: string;
};

export const LEVEL: Record<string, string> = {
  SCHOOL: "School",
  INTER_SCHOOL: "Inter-school",
  DISTRICT: "District",
  STATE: "State",
  NATIONAL: "National",
  INTERNATIONAL: "International",
};
export const RESULT: Record<string, string> = {
  WON: "Won",
  LOST: "Lost",
  DRAW: "Draw",
  PLACED: "Placed",
};
