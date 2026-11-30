import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { normaliseHost } from "@/lib/host";

const API = process.env.API_INTERNAL_URL ?? "http://localhost:8080";

type Params = { host: string; code: string };
type Verification = { school: string; valid: boolean; message: string };

// Each check is looked up live and never indexed.
export const dynamic = "force-dynamic";
export const metadata: Metadata = {
  title: "School identity card",
  robots: { index: false, follow: false },
};

/** Where a card's QR code leads. It shows nothing about the holder. */
export default async function CardPage({ params }: { params: Promise<Params> }) {
  const p = await params;
  const host = normaliseHost(decodeURIComponent(p.host));
  const code = decodeURIComponent(p.code).toUpperCase();
  if (!host || !/^[A-Z2-9]{12}$/.test(code)) notFound();
  const res = await fetch(
    `${API}/api/public/v1/id-cards/verify?host=${encodeURIComponent(host)}&code=${code}`,
    { cache: "no-store" },
  );
  const v = res.ok ? ((await res.json()) as Verification) : null;
  return (
    <section className="sb-section">
      <div className="sb-container max-w-xl">
        <h1 className="text-2xl font-bold">School identity card</h1>
        {!v ? (
          <p
            role="alert"
            className="mt-4 rounded-xl bg-red-50 px-4 py-3 font-semibold text-red-800"
          >
            {res.status === 429
              ? "Too many checks. Please try again in a few minutes."
              : "This school has no card with this code."}
          </p>
        ) : (
          <div className="sb-card mt-4 p-6">
            <p
              role="status"
              className={`text-lg font-bold ${v.valid ? "text-emerald-700" : "text-red-700"}`}
            >
              {v.valid ? "✓ " : "✗ "}
              {v.message}
            </p>
            <p className="mt-2 font-semibold">{v.school}</p>
            <p className="sb-muted mt-4 text-sm">
              If you have found this card, please hand it in at the school office. Details of the
              holder are not shown here.
            </p>
          </div>
        )}
      </div>
    </section>
  );
}
