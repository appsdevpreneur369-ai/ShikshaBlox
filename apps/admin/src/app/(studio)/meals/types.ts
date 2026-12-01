export type Item = {
  id: string;
  name: string;
  pricePaise: number;
  vegetarian: boolean;
  allergens: string[];
  active: boolean;
};
export type Home = {
  manager: boolean;
  day: string;
  allergens: string[];
  items: Item[];
  menu: { day: string; meal: string; items: Item[] }[];
};
export type Wallet = {
  studentId: string;
  name: string;
  classLabel?: string | null;
  profile: {
    diet: string;
    allergens: string[];
    note?: string | null;
    dailyLimitPaise?: number | null;
  };
  healthAllergies?: string | null;
  balancePaise: number;
  spentTodayPaise: number;
  offers: { item: Item; clashes: string[]; suitsDiet: boolean }[];
  entries: {
    id: string;
    kind: string;
    amountPaise: number;
    payment?: string | null;
    detail?: string | null;
    reversed: boolean;
    at: string;
  }[];
};
export type Diner = { studentId: string; name: string; served: boolean; warnings: string[] };
export type Report = {
  rows: {
    day: string;
    meal: string;
    marked: number;
    logged?: number | null;
    grainGrams?: number | null;
    note?: string | null;
  }[];
  topUpsPaise: number;
  salesPaise: number;
  heldPaise: number;
};

export const MEAL: Record<string, string> = {
  BREAKFAST: "Breakfast",
  LUNCH: "Lunch",
  SNACK: "Snack",
};
export const DIET: Record<string, string> = {
  ANY: "Eats everything",
  VEGETARIAN: "Vegetarian",
  EGGETARIAN: "Vegetarian with egg",
  JAIN: "Jain",
};
export const ENTRY: Record<string, string> = {
  TOPUP: "Top-up",
  PURCHASE: "Bought",
  REFUND: "Paid back",
  REVERSAL: "Undone",
};
export const allergenName = (code: string) =>
  code.charAt(0) + code.slice(1).toLowerCase().replace("_", " ");
