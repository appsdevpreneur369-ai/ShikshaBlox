export type Alum = {
  id: string;
  name: string;
  batchYear: number;
  phone?: string | null;
  email?: string | null;
  city?: string | null;
  occupation?: string | null;
  mentoringAreas?: string | null;
  mayContact: boolean;
  status: "PENDING" | "VERIFIED" | "REJECTED";
  source: string;
  match?: string | null;
};
export type Event = {
  id: string;
  title: string;
  startsAt: string;
  venue?: string | null;
  details?: string | null;
  capacity?: number | null;
  published: boolean;
  coming: number;
};
export type Home = {
  alumni: Alum[];
  events: Event[];
  mentoring: {
    id: string;
    alumnus: string;
    student: string;
    topic: string;
    startedOn: string;
    endedOn?: string | null;
  }[];
  gifts: {
    id: string;
    donor: string;
    amountPaise: number;
    purpose: string;
    status: "PLEDGED" | "RECEIVED" | "CANCELLED";
    receivedOn?: string | null;
    reference?: string | null;
  }[];
  receivedPaise: number;
};
export type Send = (path: string, body: unknown, ok: string, method?: string) => Promise<boolean>;
