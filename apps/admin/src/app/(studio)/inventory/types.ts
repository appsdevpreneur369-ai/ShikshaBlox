export type Vendor = {
  id: string;
  name: string;
  contact?: string | null;
  phone?: string | null;
  email?: string | null;
  gstin?: string | null;
  address?: string | null;
  active: boolean;
};
export type Item = {
  id: string;
  code: string;
  name: string;
  category?: string | null;
  unit: string;
  reorderLevel: number;
  active: boolean;
  inStock: number;
  low: boolean;
};
export type ItemDetail = {
  item: Item;
  movements: {
    id: string;
    kind: string;
    quantity: number;
    party?: string | null;
    reference?: string | null;
    note?: string | null;
    by?: string | null;
    at: string;
  }[];
};
export type Request = {
  id: string;
  number: string;
  reason: string;
  neededBy?: string | null;
  status: "SUBMITTED" | "APPROVED" | "REJECTED" | "DONE";
  decisionNote?: string | null;
  requestedBy?: string | null;
  requestedAt: string;
  lines: {
    id: string;
    itemId?: string | null;
    description: string;
    quantity: number;
    issued: number;
    inStock?: number | null;
  }[];
};
export type Mine = { requests: Request[]; items: { id: string; name: string; unit: string }[] };
export type Order = {
  id: string;
  number: string;
  vendor: string;
  status: "DRAFT" | "APPROVED" | "CLOSED" | "CANCELLED";
  expectedOn?: string | null;
  note?: string | null;
  createdBy?: string | null;
  approvedBy?: string | null;
  beforeTaxPaise: number;
  taxPaise: number;
  lines: {
    id: string;
    item: string;
    unit: string;
    quantity: number;
    unitPricePaise: number;
    taxPercent: number;
    received: number;
  }[];
};
export type Asset = {
  id: string;
  tag: string;
  name: string;
  category?: string | null;
  location?: string | null;
  custodian?: string | null;
  vendorId?: string | null;
  vendor?: string | null;
  purchasedOn?: string | null;
  costPaise: number;
  warrantyUntil?: string | null;
  status: string;
  note?: string | null;
  serviceEveryDays?: number | null;
  serviceDue?: string | null;
  dueSoon: boolean;
};
export type AssetDetail = {
  asset: Asset;
  services: { id: string; doneOn: string; note: string; costPaise: number; by?: string | null }[];
};

export const REQUEST_STATUS: Record<string, string> = {
  SUBMITTED: "Waiting",
  APPROVED: "Approved",
  REJECTED: "Refused",
  DONE: "Closed",
};
export const ORDER_STATUS: Record<string, string> = {
  DRAFT: "Draft",
  APPROVED: "Approved",
  CLOSED: "Closed",
  CANCELLED: "Cancelled",
};
export const MOVEMENT: Record<string, string> = {
  OPENING: "Opening stock",
  RECEIPT: "Received",
  ISSUE: "Issued",
  RETURN: "Returned",
  ADJUST: "Correction",
  SALE: "Sold",
  SALE_RETURN: "Sale returned",
};
export const ASSET_STATUS: Record<string, string> = {
  IN_USE: "In use",
  IN_STORE: "In store",
  REPAIR: "Under repair",
  DISPOSED: "Disposed",
};
