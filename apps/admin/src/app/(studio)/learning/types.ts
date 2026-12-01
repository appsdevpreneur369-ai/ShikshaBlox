export type Course = {
  id: string;
  classLabel: string;
  subject: string;
  title: string;
  description?: string | null;
  teacher?: string | null;
  published: boolean;
  lessons: number;
  quizzes: number;
  learners: number;
};
export type Lesson = {
  id: string;
  kind: "READING" | "VIDEO" | "LIVE" | "RECORDING";
  title: string;
  body?: string | null;
  link?: string | null;
  liveAt?: string | null;
  published: boolean;
  done: number;
};
export type Quiz = {
  id: string;
  title: string;
  instructions?: string | null;
  closesAt?: string | null;
  attempts: number;
  published: boolean;
  attempted: number;
  questions: {
    id: string;
    prompt: string;
    choices: string[];
    correct: number;
    points: number;
  }[];
};
export type Detail = {
  course: Course;
  lessons: Lesson[];
  quizzes: Quiz[];
  progress: {
    studentId: string;
    name: string;
    lessonsDone: number;
    quizScore?: number | null;
    quizOutOf?: number | null;
  }[];
};

export const KIND: Record<string, string> = {
  READING: "Reading",
  VIDEO: "Video",
  LIVE: "Live class",
  RECORDING: "Recording",
};

/** An instant as the value of a date-time input, in India time. */
export const localInput = (iso?: string | null) =>
  iso ? new Date(new Date(iso).getTime() + 330 * 60000).toISOString().slice(0, 16) : null;
