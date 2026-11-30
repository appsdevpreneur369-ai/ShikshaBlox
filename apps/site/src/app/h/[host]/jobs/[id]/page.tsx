import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getCareers, getSite } from "@/lib/api";
import { normaliseHost } from "@/lib/host";
import { absoluteUrl, clip } from "@/lib/seo";
import { JobApplicationForm } from "@/components/JobApplicationForm";

type Params = { host: string; id: string };

export const revalidate = 60;

const TYPE: Record<string, string> = {
  PERMANENT: "Permanent",
  PROBATION: "Permanent after probation",
  CONTRACT: "Contract",
  PART_TIME: "Part time",
  VISITING: "Visiting",
};

const day = (d: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "long", year: "numeric" }).format(
    new Date(`${d}T00:00:00`),
  );

async function load(params: Promise<Params>) {
  const { host: raw, id } = await params;
  const host = normaliseHost(decodeURIComponent(raw));
  if (!host) notFound();
  const [site, careers] = await Promise.all([getSite(host), getCareers(host)]);
  const job = careers?.vacancies.find((v) => v.id === id);
  if (!site || !careers || !job) notFound();
  return { host, site, careers, job };
}

export async function generateMetadata({ params }: { params: Promise<Params> }): Promise<Metadata> {
  const { host, site, job } = await load(params);
  const title = `${job.title} | Careers at ${site.name}`;
  const description = clip(`${job.title} at ${site.name}. ${job.description}`);
  const url = absoluteUrl(host, `jobs/${job.id}`);
  return {
    title,
    description,
    alternates: { canonical: url },
    openGraph: { title, description, url, siteName: site.name, locale: "en_IN", type: "website" },
    twitter: { card: "summary", title, description },
  };
}

export default async function JobPage({ params }: { params: Promise<Params> }) {
  const { site, careers, job } = await load(params);
  const facts = [
    job.department,
    job.location,
    TYPE[job.employmentType],
    job.openings > 1 ? `${job.openings} positions` : null,
    job.closesOn ? `Apply by ${day(job.closesOn)}` : null,
  ].filter(Boolean);
  return (
    <>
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
          <p className="sb-eyebrow mb-3">Careers at {site.name}</p>
          <h1 className="text-4xl font-extrabold sm:text-5xl">{job.title}</h1>
          <p className="sb-muted mt-4 max-w-2xl text-lg">{facts.join(" · ")}</p>
        </div>
      </section>
      <section className="sb-section">
        <div className="sb-container max-w-3xl space-y-10">
          <div className="space-y-6">
            <div>
              <h2 className="text-2xl font-bold">About the role</h2>
              <p className="mt-3 whitespace-pre-line">{job.description}</p>
            </div>
            {job.requirements && (
              <div>
                <h2 className="text-2xl font-bold">What we look for</h2>
                <p className="mt-3 whitespace-pre-line">{job.requirements}</p>
              </div>
            )}
          </div>
          <div>
            <h2 className="mb-5 text-2xl font-bold">Apply for this position</h2>
            <JobApplicationForm vacancyId={job.id} maxFileBytes={careers.maxFileBytes} />
          </div>
        </div>
      </section>
    </>
  );
}
