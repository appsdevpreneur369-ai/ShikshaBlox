"use client";

import { useState } from "react";
import { Btn, Field, inputCls } from "@/components/kit";
import { KIND_LABEL, toPaise, type Title } from "./types";

export function TitleForm({
  title,
  busy,
  withCopies,
  saveLabel,
  onSave,
  onCancel,
}: {
  title?: Title;
  busy: boolean;
  withCopies?: boolean;
  saveLabel: string;
  onSave: (body: unknown) => Promise<void>;
  onCancel: () => void;
}) {
  const [f, setF] = useState({
    kind: title?.kind ?? "BOOK",
    title: title?.title ?? "",
    authors: title?.authors ?? "",
    isbn: title?.isbn ?? "",
    publisher: title?.publisher ?? "",
    publishedYear: title?.publishedYear ? String(title.publishedYear) : "",
    category: title?.category ?? "",
    language: title?.language ?? "",
    shelf: title?.shelf ?? "",
    resourceUrl: title?.resourceUrl ?? "",
    copies: "1",
    price: "",
  });
  const online = f.kind === "ONLINE";
  const input = (k: keyof typeof f, label: string, type = "text") => (
    <Field label={label}>
      <input
        className={inputCls}
        type={type}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </Field>
  );
  return (
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="What is it?">
          <select
            className={inputCls}
            value={f.kind}
            onChange={(e) => setF({ ...f, kind: e.target.value as Title["kind"] })}
          >
            {Object.entries(KIND_LABEL).map(([k, v]) => (
              <option key={k} value={k}>
                {v}
              </option>
            ))}
          </select>
        </Field>
        {input("title", "Title")}
        {input("authors", "Author(s)")}
        {input("category", "Subject or category")}
        {input("language", "Language")}
        {online ? (
          input("resourceUrl", "Link (https://…)", "url")
        ) : (
          <>
            {input("shelf", "Shelf")}
            {input("isbn", "ISBN")}
            {input("publisher", "Publisher")}
            {input("publishedYear", "Year published", "number")}
            {withCopies && input("copies", "Number of copies", "number")}
            {withCopies && input("price", "Price of one copy (₹)", "number")}
          </>
        )}
      </div>
      <div className="flex gap-2">
        <Btn
          size="sm"
          variant="primary"
          busy={busy}
          disabled={!f.title.trim()}
          onClick={() =>
            void onSave({
              ...f,
              isbn: online ? "" : f.isbn,
              shelf: online ? "" : f.shelf,
              resourceUrl: online ? f.resourceUrl : "",
              publishedYear: f.publishedYear && !online ? Number(f.publishedYear) : null,
              copies: Number(f.copies || 0),
              pricePaise: f.price ? toPaise(f.price) : null,
            })
          }
        >
          {saveLabel}
        </Btn>
        <Btn size="sm" variant="ghost" onClick={onCancel}>
          Cancel
        </Btn>
      </div>
    </div>
  );
}
