export type Variant = {
  id: string;
  label: string;
  pricePaise: number;
  active: boolean;
  available: number;
  parts: { itemId: string; item: string; quantity: number }[];
};
export type Product = {
  id: string;
  name: string;
  category: string;
  description?: string | null;
  preorder: boolean;
  active: boolean;
  variants: Variant[];
};
export type Catalogue = {
  fees: boolean;
  products: Product[];
  items: { id: string; name: string }[];
};
export type Sale = {
  id: string;
  number: string;
  customer: string;
  payment: string;
  reference?: string | null;
  totalPaise: number;
  returnedPaise: number;
  soldBy?: string | null;
  soldAt: string;
  lines: { id: string; label: string; quantity: number; pricePaise: number; returned: number }[];
};
export type Day = {
  date: string;
  takings: { payment: string; salesPaise: number; refundsPaise: number }[];
  sales: Sale[];
};
export type Order = {
  id: string;
  number: string;
  studentName: string;
  classLabel?: string | null;
  status: "PLACED" | "READY" | "COLLECTED" | "CANCELLED";
  placedAt: string;
  totalPaise: number;
  lines: { variantId: string; label: string; quantity: number; pricePaise: number }[];
};

export const CATEGORY: Record<string, string> = {
  UNIFORM: "Uniform",
  BOOKS: "Books",
  STATIONERY: "Stationery",
  KIT: "Kit",
  OTHER: "Other",
};
export const PAYMENT: Record<string, string> = {
  CASH: "Cash",
  UPI: "UPI",
  CARD: "Card",
  FEES: "Added to fees",
};
export const ORDER_STATUS: Record<string, string> = {
  PLACED: "New",
  READY: "Ready",
  COLLECTED: "Collected",
  CANCELLED: "Cancelled",
};
