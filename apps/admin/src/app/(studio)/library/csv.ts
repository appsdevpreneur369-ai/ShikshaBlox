/** Reads comma separated text, with quoted fields, into rows. */
export function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = "";
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i]!;
    if (quoted) {
      if (ch === '"' && text[i + 1] === '"') {
        cell += '"';
        i++;
      } else if (ch === '"') quoted = false;
      else cell += ch;
    } else if (ch === '"') quoted = true;
    else if (ch === ",") {
      row.push(cell);
      cell = "";
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && text[i + 1] === "\n") i++;
      row.push(cell);
      rows.push(row);
      row = [];
      cell = "";
    } else cell += ch;
  }
  if (cell || row.length) {
    row.push(cell);
    rows.push(row);
  }
  return rows.filter((r) => r.some((c) => c.trim()));
}

/** Rows with a heading line naming any of: title, authors, isbn, category, shelf, copies… */
export function toTitles(text: string) {
  const [head, ...rest] = parseCsv(text.replace(/^﻿/, ""));
  if (!head) return [];
  const names = head.map((h) => h.trim().toLowerCase());
  const at = (r: string[], name: string) => {
    const i = names.indexOf(name);
    return i < 0 ? "" : (r[i] ?? "").trim();
  };
  return rest.map((r) => ({
    title: at(r, "title"),
    authors: at(r, "authors"),
    isbn: at(r, "isbn"),
    publisher: at(r, "publisher"),
    publishedYear: at(r, "year") ? Number(at(r, "year")) : null,
    category: at(r, "category"),
    language: at(r, "language"),
    shelf: at(r, "shelf"),
    copies: at(r, "copies") ? Number(at(r, "copies")) : 1,
  }));
}
