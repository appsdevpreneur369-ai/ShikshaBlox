export type Design = {
  holderType: "STUDENT" | "STAFF";
  heading: string;
  accent: string;
  layout: "PORTRAIT" | "LANDSCAPE";
  showBirthDate: boolean;
  showBloodGroup: boolean;
  showPhone: boolean;
  signatory?: string | null;
  footer?: string | null;
  validUntil?: string | null;
  replacementPaise: number;
};
export type IdCard = {
  id: string;
  holderType: "STUDENT" | "STAFF";
  holderId: string;
  name: string;
  number?: string | null;
  group?: string | null;
  serial: string;
  code: string;
  rfid?: string | null;
  status: "ACTIVE" | "BLOCKED" | "REPLACED";
  issuedOn: string;
  validUntil?: string | null;
  blockedReason?: string | null;
  feePaise: number;
  feeStatus: "NONE" | "DUE" | "PAID" | "WAIVED" | "BILLED";
  photoUrl?: string | null;
  birthDate?: string | null;
  bloodGroup?: string | null;
  phone?: string | null;
  problem?: string | null;
  verifyUrl: string;
};
export type Person = {
  id: string;
  name: string;
  number?: string | null;
  group?: string | null;
  photoUrl?: string | null;
  cardId?: string | null;
  serial?: string | null;
  rfid?: string | null;
  cardStatus?: "ACTIVE" | "BLOCKED" | "REPLACED" | null;
};
export type Batch = {
  id: string;
  holderType: "STUDENT" | "STAFF";
  label: string;
  createdAt: string;
  cards: number;
};
export type Sheet = { school: string; batch?: Batch | null; design: Design; cards: IdCard[] };
export type Digital = { school: string; design: Design; card: IdCard };

export const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );
export const rupees = (paise: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(paise / 100);

/** A spreadsheet for a card printing firm. Text that a spreadsheet could run is quoted. */
export function vendorCsv(cards: IdCard[]) {
  const cell = (v: string | null | undefined) => {
    const t = v ?? "";
    const safe = /^[=+\-@\t\r]/.test(t) ? `'${t}` : t;
    return `"${safe.replaceAll('"', '""')}"`;
  };
  const head = [
    "serial",
    "name",
    "number",
    "class_or_designation",
    "date_of_birth",
    "blood_group",
    "phone",
    "valid_until",
    "qr_content",
    "chip_number",
  ];
  const rows = cards.map((c) =>
    [
      c.serial,
      c.name,
      c.number,
      c.group,
      c.birthDate,
      c.bloodGroup,
      c.phone,
      c.validUntil,
      c.verifyUrl,
      c.rfid,
    ]
      .map(cell)
      .join(","),
  );
  return [head.join(","), ...rows].join("\r\n");
}
