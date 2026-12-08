import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getFeedItem, getPage, getSite } from "@/lib/api";
import { normaliseHost } from "@/lib/host";
import { RenderBlock } from "@/components/blocks/Blocks";
import { FeedDetail, isFeedPath } from "@/components/FeedDetail";
import { absoluteUrl, describe, enrich, firstImage } from "@/lib/seo";

type Params = { host: string; path?: string[] };

export const revalidate = 300;

/**
 * No pages are built ahead of time, but returning a list (even an empty one) lets each page be
 * built on its first visit and then served from cache (ISR) for `revalidate` seconds, with a
 * `s-maxage` header so Firebase Hosting's CDN keeps it too. Without this every request was
 * rendered afresh and sent `Cache-Control: no-store`. Publishing still refreshes the pages at once
 * through the `host:<host>` tag (the CDN copy within `revalidate` seconds).
 */
export async function generateStaticParams(): Promise<Params[]> {
  return [];
}

async function load(params: Promise<Params>) {
  const { host: rawHost, path = [] } = await params;
  const host = normaliseHost(decodeURIComponent(rawHost));
  if (!host) notFound();
  const segments = path.map((s) => decodeURIComponent(s));
  if (segments.some((s) => !/^[a-z0-9-]{1,80}$/.test(s))) notFound();
  const site = await getSite(host);
  if (!site) notFound();
  return { host, site, segments };
}

async function loadFeed(host: string, segments: string[]) {
  const kind = isFeedPath(segments);
  if (!kind) return null;
  const feed = await getFeedItem(host, kind, segments[1]!);
  const item = feed?.items[0];
  return item && feed ? { kind, item, media: feed.media } : null;
}

export async function generateMetadata({ params }: { params: Promise<Params> }): Promise<Metadata> {
  const { host, site, segments } = await load(params);
  const path = segments.join("/");
  const url = absoluteUrl(host, path);
  const page = await getPage(host, path);
  if (!page) {
    const f = await loadFeed(host, segments);
    if (!f) return { title: site.name };
    const title = `${f.item.title} | ${site.name}`;
    const description = enrich(f.item.summary || f.item.title, site);
    const img = f.item.imageId ? f.media[f.item.imageId]?.src : undefined;
    return {
      title,
      description,
      alternates: { canonical: url },
      openGraph: {
        title,
        description,
        url,
        siteName: site.name,
        images: img ? [img] : undefined,
        type: "article",
      },
      twitter: { card: img ? "summary_large_image" : "summary", title, description },
    };
  }
  const ogId = page.seo.ogImageId;
  const og =
    (ogId ? page.media[ogId]?.src : undefined) ?? firstImage(page.document.blocks, page.media);
  const title =
    page.seo.metaTitle ||
    (page.slug === ""
      ? `${site.name}${site.profile.tagline ? ` – ${site.profile.tagline}` : ""}`
      : `${page.title} | ${site.name}`);
  const description =
    page.seo.metaDescription ||
    enrich(describe(page.document.blocks, `${page.title} at ${site.name}`), site);
  return {
    title,
    description,
    alternates: { canonical: url },
    robots: page.seo.noindex ? { index: false, follow: true } : { index: true, follow: true },
    openGraph: {
      title,
      description,
      url,
      siteName: site.name,
      locale: "en_IN",
      images: og ? [og] : undefined,
      type: "website",
    },
    twitter: { card: og ? "summary_large_image" : "summary", title, description },
  };
}

export default async function SitePage({ params }: { params: Promise<Params> }) {
  const { host, site, segments } = await load(params);
  const page = await getPage(host, segments.join("/"));
  if (!page) {
    const f = await loadFeed(host, segments);
    if (!f) notFound();
    return <FeedDetail kind={f.kind} item={f.item} media={f.media} />;
  }
  const blocks = page.document.blocks;
  const startsWithHero = blocks[0]?.type === "hero";
  return (
    <>
      {!startsWithHero && (
        <section className="bg-primary-soft relative overflow-hidden">
          <div
            className="sb-blob"
            style={{
              width: 340,
              height: 340,
              right: -100,
              top: -140,
              backgroundImage:
                "radial-gradient(circle, var(--sb-color-accent) 0%, var(--sb-color-accent) 55%, transparent 72%)",
            }}
          />
          <div className="sb-container relative py-14 md:py-20">
            <p className="sb-eyebrow mb-3">{site.name}</p>
            <h1 className="text-4xl font-extrabold sm:text-5xl">{page.title}</h1>
          </div>
        </section>
      )}
      {blocks.map((b, i) => (
        <RenderBlock
          key={b.id}
          block={b}
          ctx={{
            host,
            site,
            media: page.media,
            lang: page.language,
            first: i === 0 && startsWithHero,
          }}
        />
      ))}
    </>
  );
}
