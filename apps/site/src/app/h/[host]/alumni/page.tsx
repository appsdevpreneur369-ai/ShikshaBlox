import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getPage, getSite } from "@/lib/api";
import { normaliseHost } from "@/lib/host";
import { absoluteUrl } from "@/lib/seo";
import { AlumniForms, type AlumniEvent } from "@/components/AlumniForms";
import SitePage, { generateMetadata as pageMetadata } from "../[[...path]]/page";

const API = process.env.API_INTERNAL_URL ?? "http://localhost:8080";

export const revalidate = 60;

type Params = { host: string };

// Built on first visit, then cached like the content pages (see [[...path]]/page.tsx).
export async function generateStaticParams(): Promise<Params[]> {
  return [];
}

/**
 * A school's own website page called "alumni" is kept: it introduces the forms where the school has
 * the alumni module, and stands alone where it does not.
 */
async function load(params: Promise<Params>) {
  const { host: raw } = await params;
  const host = normaliseHost(decodeURIComponent(raw));
  if (!host) notFound();
  const [site, own, res] = await Promise.all([
    getSite(host),
    getPage(host, "alumni"),
    fetch(`${API}/api/public/v1/alumni?host=${encodeURIComponent(host)}`, {
      next: { revalidate: 60 },
    }),
  ]);
  const events = res.ok ? ((await res.json()) as { events: AlumniEvent[] }).events : null;
  if (!site || (!own && !events)) notFound();
  const asSitePage = Promise.resolve({ host: raw, path: ["alumni"] });
  return { host, site, events, own: own ? asSitePage : null };
}

export async function generateMetadata({ params }: { params: Promise<Params> }): Promise<Metadata> {
  const { host, site, own } = await load(params);
  if (own) return pageMetadata({ params: own });
  const title = `Alumni | ${site.name}`;
  const description = `Former students of ${site.name}: keep in touch and hear about alumni events.`;
  const url = absoluteUrl(host, "alumni");
  return {
    title,
    description,
    alternates: { canonical: url },
    openGraph: { title, description, url, siteName: site.name, locale: "en_IN", type: "website" },
    twitter: { card: "summary", title, description },
  };
}

export default async function AlumniPage({ params }: { params: Promise<Params> }) {
  const { site, events, own } = await load(params);
  return (
    <>
      {own ? (
        <SitePage params={own} />
      ) : (
        <section className="bg-primary-soft">
          <div className="sb-container py-14 md:py-20">
            <p className="sb-eyebrow mb-3">{site.name}</p>
            <h1 className="text-4xl font-extrabold sm:text-5xl">Alumni</h1>
            <p className="sb-muted mt-4 max-w-2xl text-lg">
              Studied here? Keep in touch with your school and each other.
            </p>
          </div>
        </section>
      )}
      {events && (
        <section className="sb-section">
          <div className="sb-container max-w-3xl">
            <AlumniForms events={events} />
          </div>
        </section>
      )}
    </>
  );
}
