/**
 * Marks waiting to reach the school. A bus often has no signal, so marks are kept on the phone and
 * sent in order when it returns. The server ignores a repeat, so sending twice is safe.
 */
export type Mark = {
  studentId: string;
  action: "BOARD" | "ALIGHT" | "ABSENT" | "UNDO";
  at: string;
};

const key = (tripId: string) => `sb-trip-marks-${tripId}`;

export function pending(tripId: string): Mark[] {
  try {
    return JSON.parse(localStorage.getItem(key(tripId)) ?? "[]") as Mark[];
  } catch {
    return [];
  }
}

export function keep(tripId: string, marks: Mark[]) {
  try {
    if (marks.length) localStorage.setItem(key(tripId), JSON.stringify(marks));
    else localStorage.removeItem(key(tripId));
  } catch {
    // Private browsing: marks stay in memory only for this visit.
  }
}

const NEXT: Record<string, Partial<Record<Mark["action"], string>>> = {
  EXPECTED: { BOARD: "BOARDED", ABSENT: "ABSENT" },
  BOARDED: { ALIGHT: "ALIGHTED", UNDO: "EXPECTED" },
  ALIGHTED: { UNDO: "BOARDED" },
  ABSENT: { BOARD: "BOARDED", UNDO: "EXPECTED" },
};

/** What a child's state looks like once the waiting marks are applied. */
export function applied(state: string, marks: Mark[]): string {
  return marks.reduce((s, m) => NEXT[s]?.[m.action] ?? s, state);
}
