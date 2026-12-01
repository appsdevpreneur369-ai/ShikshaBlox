import Image from "next/image";
import Link from "next/link";
import { Icon } from "@/components/Icon";
import { ErpPreview } from "@/components/visuals";
import {
  BrowserFrame,
  ButtonLink,
  CtaBand,
  FaqList,
  JsonLd,
  PhoneFrame,
  Photo,
  SectionHeading,
} from "@/components/ui";
import { homeFaqs } from "@/data/faqs";
import { allModules, catalogueGroups, type IconName } from "@/data/modules";
import { plans } from "@/data/plans";
import { profiles } from "@/data/profiles";
import { demoSchool } from "@/data/schools";
import { faqLd, pageMetadata, softwareLd } from "@/lib/seo";

export const metadata = pageMetadata({
  title: "ShikshaBlox: School ERP Software & School Website Platform in India",
  description:
    "Modern, modular School ERP for CBSE, ICSE, State Board and international schools. Start with a beautiful school website today; add admissions, attendance, fees, exams, parent app and WhatsApp as you grow.",
  path: "/",
});

const roles = [
  {
    role: "Principal & management",
    img: "/images/principal-tablet.webp",
    alt: "Principal reviewing school data on a tablet",
    points: [
      "Whole-school dashboard by 9:30 am",
      "Admissions funnel and fee collections live",
      "Approve notices from your phone",
    ],
  },
  {
    role: "Office & accounts",
    img: "/images/office-accounts.webp",
    alt: "School accountant working on a laptop",
    points: [
      "Receipts and reminders sent automatically",
      "Certificates and TCs in seconds",
      "Website updates without a developer",
    ],
  },
  {
    role: "Teachers",
    img: "/images/teacher-blackboard.webp",
    alt: "Teacher teaching at a blackboard",
    points: [
      "Attendance in 30 seconds on a phone",
      "Marks entry that builds the report card",
      "Homework and notices to the whole class",
    ],
  },
  {
    role: "Parents",
    img: "/images/parent-phone.webp",
    alt: "Parent reading a school update on her phone",
    points: [
      "Updates on WhatsApp, the app they already use",
      "Pay fees by UPI in two taps",
      "Attendance, homework and results in one place",
    ],
  },
];

const comparison = [
  [
    "Fit for your size",
    "Built for one segment: too heavy or too shallow",
    "Small, Medium and International profiles on one platform",
  ],
  [
    "Website",
    "Separate, dated static template",
    "Built-in CMS, synced with notices, events and admissions",
  ],
  [
    "Parent communication",
    "One-way SMS blasts, low app adoption",
    "WhatsApp-first, two-way, with acknowledgements",
  ],
  [
    "Report cards",
    "Hard-coded formats, custom scripts per board",
    "Versioned curriculum packs: CBSE, ICSE, State, IB",
  ],
  [
    "Onboarding",
    "Weeks of vendor-led setup",
    "Setup wizard + assisted import; small schools live in a day",
  ],
  ["Pricing", "Opaque quotes and hidden add-ons", "Published prices, pay only for active modules"],
];

const onboarding: [IconName, string, string][] = [
  [
    "video",
    "Free demo",
    "A 30-minute walkthrough of the modules your school needs, online or at your school.",
  ],
  [
    "layers",
    "Setup & data import",
    "We configure classes, fees and roles, and import students and balances from Excel or your old ERP.",
  ],
  [
    "users",
    "Staff training",
    "Short, role-wise training: teachers see three buttons, not three hundred.",
  ],
  [
    "zap",
    "Go live",
    "Switch on module by module. Billing for each starts only when it goes live for your school.",
  ],
];

export default function Home() {
  const demo = demoSchool;
  return (
    <>
      <JsonLd
        data={[
          softwareLd([
            { name: "Web Free", price: 0 },
            { name: "Web Pro", price: 7999 },
            { name: "Lite", price: 19999 },
            { name: "Standard", price: 59999 },
            { name: "Global", price: 249999 },
          ]),
          faqLd(homeFaqs),
        ]}
      />

      {/* Hero */}
      <section className="bg-mesh relative overflow-hidden">
        <div
          className="bg-grid pointer-events-none absolute inset-0 opacity-70"
          aria-hidden="true"
        />
        <div className="container-x relative grid items-center gap-12 pt-12 pb-16 sm:pt-16 lg:grid-cols-[1fr_1.05fr] lg:gap-10 lg:pt-20 lg:pb-24">
          <div>
            <Link
              prefetch={false}
              href="/features"
              className="border-line bg-card text-ink-2 shadow-card hover:border-brand inline-flex max-w-full items-center gap-2 rounded-full border py-1.5 pr-3 pl-1.5 text-sm transition-colors"
            >
              <span className="bg-live-soft text-live rounded-full px-2.5 py-0.5 text-xs font-semibold">
                New
              </span>
              <span className="truncate">
                Website, admissions, fees &amp; parent app on one platform
              </span>
              <Icon name="arrow" className="size-4 shrink-0" />
            </Link>
            <h1 className="font-display text-ink mt-6 text-[2.6rem] leading-[1.05] font-extrabold tracking-tight text-balance sm:text-6xl lg:text-[4.1rem]">
              The School ERP that{" "}
              <span className="bg-gradient-to-r from-[#4338ca] via-[#6d28d9] to-[#c2410c] bg-clip-text text-transparent dark:from-[#a5b4fc] dark:via-[#c4b5fd] dark:to-[#fcd34d]">
                grows with your school
              </span>
            </h1>
            <p className="text-ink-2 mt-6 max-w-xl text-lg leading-relaxed text-pretty sm:text-xl">
              Start with a beautiful school website today. Snap on admissions, attendance, fees,
              exams, a parent app and WhatsApp as you grow. One platform, one login, no migrations.
            </p>
            <div className="mt-8 flex flex-col gap-3 sm:flex-row">
              <ButtonLink href="/contact" arrow>
                Book a free demo
              </ButtonLink>
              <ButtonLink href={demo.siteUrl} variant="secondary" external>
                See a sample school website <Icon name="external" className="size-4" />
              </ButtonLink>
            </div>
            <ul className="text-ink-3 mt-8 flex flex-wrap gap-x-5 gap-y-2 text-sm">
              {["CBSE", "ICSE / ISC", "State Boards", "IB · Cambridge · AP"].map((b) => (
                <li key={b} className="inline-flex items-center gap-1.5">
                  <Icon name="check" className="text-live size-4" strokeWidth={2.4} />
                  {b}
                </li>
              ))}
            </ul>
          </div>

          <div className="relative mx-auto w-full max-w-xl lg:max-w-none">
            <BrowserFrame
              src="/product/demo-desktop.webp"
              alt="Greenfield Demo School's website, a sample school website built on ShikshaBlox"
              url="greenfield.shikshablox.com · sample school"
              sizes="(min-width: 1024px) 600px, (min-width: 640px) 576px, 92vw"
              priority
            />
            <PhoneFrame
              src="/product/demo-mobile.webp"
              alt="The sample school website on a mobile phone"
              className="absolute -bottom-10 -left-3 w-[30%] max-w-[180px] sm:-left-8"
            />
            <div className="float-slow border-line bg-card shadow-pop absolute -top-5 -right-2 hidden w-60 rounded-2xl border p-3.5 sm:block lg:-right-6">
              <div className="flex items-center gap-3">
                <span className="bg-live-soft text-live grid size-10 shrink-0 place-items-center rounded-xl">
                  <Icon name="funnel" className="size-5" />
                </span>
                <div>
                  <p className="text-ink text-sm font-semibold">New admission enquiry</p>
                  <p className="text-ink-3 text-xs">From the website · Class 3</p>
                </div>
              </div>
            </div>
            <div className="border-line bg-card shadow-pop absolute right-3 -bottom-6 hidden rounded-2xl border px-4 py-3 sm:block">
              <p className="text-ink-3 text-xs">Notice published</p>
              <p className="text-ink text-sm font-semibold">Annual Day: 20 Dec ✓</p>
            </div>
          </div>
        </div>
      </section>

      {/* Product facts */}
      <section aria-label="ShikshaBlox at a glance" className="border-line bg-bg-soft border-y">
        <dl className="container-x grid grid-cols-2 gap-6 py-10 lg:grid-cols-4">
          {[
            [`${allModules.length}+`, "modules on one platform"],
            ["14", "website pages ready on day one"],
            ["3", "school profiles: small, medium, international"],
            ["0%", "platform fee on online fee payments"],
          ].map(([v, l]) => (
            <div key={l} className="text-center lg:text-left">
              <dt className="sr-only">{l}</dt>
              <dd>
                <span className="font-display text-brand block text-4xl font-extrabold tracking-tight sm:text-5xl">
                  {v}
                </span>
                <span className="text-ink-2 mt-1 block text-sm sm:text-base">{l}</span>
              </dd>
            </div>
          ))}
        </dl>
      </section>

      {/* Composable blocks */}
      <section className="container-x py-20 sm:py-28">
        <SectionHeading
          eyebrow="Composable by design"
          title="Start with a website. Snap on the blocks you need."
          lead="ShikshaBlox is built like LEGO: every module is a block that switches on with a click, on the same data, for the same login. Pay only for what's active."
          center
        />
        <div className="mt-14 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
          {catalogueGroups.slice(0, 4).map((g) => (
            <div key={g.title} className="card card-hover reveal p-6">
              <h3 className="font-display text-ink text-lg font-bold">{g.title}</h3>
              <p className="text-ink-3 mt-1 text-sm">{g.blurb}</p>
              <ul className="mt-5 space-y-3">
                {g.modules.slice(0, 4).map((m) => (
                  <li key={m.id} className="flex items-start gap-3">
                    <span className="bg-brand-soft text-brand grid size-9 shrink-0 place-items-center rounded-xl">
                      <Icon name={m.icon} className="size-[1.1rem]" />
                    </span>
                    <span className="min-w-0">
                      <span className="text-ink block text-sm leading-snug font-semibold">
                        {m.name}
                      </span>
                      <span className="text-ink-3 mt-0.5 block text-xs leading-snug">
                        {m.summary.split(",")[0]}
                      </span>
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </div>
        <div className="mt-10 flex flex-col items-center gap-3 text-center">
          <ButtonLink href="/features" variant="secondary" arrow>
            Explore all {allModules.length} modules
          </ButtonLink>
          <p className="text-ink-3 text-sm">
            Switch modules on as you grow · pay only for what&apos;s active
          </p>
        </div>
      </section>

      {/* A day at school */}
      <section className="bg-bg-soft py-20 sm:py-28">
        <div className="container-x">
          <SectionHeading
            eyebrow="A day at your school"
            title="Built for everyone who runs a school, and the parents who trust it"
            lead="Role-adaptive screens mean a teacher sees three buttons, not three hundred."
          />
          <div className="mt-12 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
            {roles.map((r) => (
              <article key={r.role} className="card card-hover reveal overflow-hidden">
                <div className="aspect-[4/3] overflow-hidden">
                  <Photo
                    src={r.img}
                    alt={r.alt}
                    sizes="(min-width: 1024px) 280px, (min-width: 640px) 45vw, 92vw"
                    className="h-full w-full"
                  />
                </div>
                <div className="p-6">
                  <h3 className="font-display text-ink text-lg font-bold">{r.role}</h3>
                  <ul className="text-ink-2 mt-3 space-y-2 text-sm">
                    {r.points.map((p) => (
                      <li key={p} className="flex gap-2">
                        <Icon
                          name="check"
                          className="text-brand mt-0.5 size-4 shrink-0"
                          strokeWidth={2.4}
                        />
                        {p}
                      </li>
                    ))}
                  </ul>
                </div>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* Product showcase */}
      <section className="container-x py-20 sm:py-28">
        <div className="grid items-center gap-12 lg:grid-cols-2">
          <div>
            <SectionHeading
              eyebrow="Website & CMS"
              title="A school website your office can run"
              lead="Pick a theme, add your photos, publish. Notices, events, gallery, admissions enquiries and mandatory disclosures, all edited in ShikshaBlox Studio with approvals and one-click rollback."
            />
            <ul className="mt-8 grid gap-3 sm:grid-cols-2">
              {[
                "14 ready-made pages",
                "24 ready content blocks",
                "Enquiry inbox with status",
                "Draft · review · publish",
                "Photo-consent checks",
                "Fast, SEO-ready pages",
              ].map((f) => (
                <li key={f} className="text-ink-2 flex items-center gap-2.5">
                  <span className="bg-live-soft text-live grid size-6 shrink-0 place-items-center rounded-full">
                    <Icon name="check" className="size-3.5" strokeWidth={3} />
                  </span>
                  {f}
                </li>
              ))}
            </ul>
            <div className="mt-8">
              <ButtonLink href="/features/website-cms" arrow>
                Website & CMS features
              </ButtonLink>
            </div>
          </div>
          <BrowserFrame
            src="/product/demo-gallery-desktop.webp"
            alt="Gallery page of the sample school website on ShikshaBlox"
            url="Gallery · Greenfield Demo School"
            sizes="(min-width: 1024px) 560px, 92vw"
            className="reveal"
          />
        </div>

        <div className="mt-24 grid items-center gap-12 lg:grid-cols-2">
          <div className="order-2 lg:order-1">
            <ErpPreview />
          </div>
          <div className="order-1 lg:order-2">
            <SectionHeading
              eyebrow="School ERP"
              title="The ERP that runs the rest of the day"
              lead="Student records, attendance, fees, report cards, WhatsApp and a parent app, on the same platform as your website. Built for small and medium schools first."
            />
            <div className="mt-8 flex flex-wrap gap-3">
              <ButtonLink href="/features" variant="secondary" arrow>
                Explore the modules
              </ButtonLink>
              <ButtonLink href="/contact?plan=lite" variant="ghost">
                Book a demo
              </ButtonLink>
            </div>
          </div>
        </div>
      </section>

      {/* Profiles */}
      <section className="bg-night py-20 text-white sm:py-28">
        <div className="container-x">
          <div className="max-w-3xl">
            <p className="eyebrow !text-amber-300">One platform, every kind of school</p>
            <h2 className="font-display mt-3 text-3xl leading-tight font-extrabold tracking-tight text-balance sm:text-4xl lg:text-[2.75rem]">
              Simple for a 150-student school. Deep enough for an IB campus.
            </h2>
            <p className="mt-4 text-lg text-indigo-100">
              Choose a profile and ShikshaBlox switches on the right modules, at the right depth, in
              the right UI mode.
            </p>
          </div>
          <div className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {profiles.map((p) => (
              <Link
                prefetch={false}
                key={p.slug}
                href={`/solutions/${p.slug}`}
                className="group reveal bg-night-2 overflow-hidden rounded-2xl border border-white/10 transition-all duration-300 hover:-translate-y-1 hover:border-white/30"
              >
                <div className="aspect-[16/10] overflow-hidden">
                  <Photo
                    src={p.image.src}
                    alt={p.image.alt}
                    sizes="(min-width: 1024px) 280px, (min-width: 640px) 45vw, 92vw"
                    className="h-full w-full transition-transform duration-500 group-hover:scale-105"
                  />
                </div>
                <div className="p-6">
                  <p className="text-xs font-semibold tracking-wide text-amber-300 uppercase">
                    {p.plan} plan
                  </p>
                  <h3 className="font-display mt-1 text-xl font-bold">{p.name}</h3>
                  <p className="mt-1 text-sm text-indigo-200">{p.short}</p>
                  <span className="mt-4 inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                    Explore{" "}
                    <Icon
                      name="arrow"
                      className="size-4 transition-transform group-hover:translate-x-1"
                    />
                  </span>
                </div>
              </Link>
            ))}
          </div>
        </div>
      </section>

      {/* Demo school */}
      <section className="container-x py-20 sm:py-28">
        <SectionHeading
          eyebrow="See it in action"
          title="Explore a complete school website built on ShikshaBlox"
          lead="Greenfield Demo School is a sample school we set up to show exactly what your school gets: every page, notice, event and enquiry form runs on ShikshaBlox."
          center
        />
        <article className="card reveal mt-12 grid overflow-hidden lg:grid-cols-[1fr_1.1fr]">
          <div className="flex flex-col justify-center p-7 sm:p-10">
            <Image
              src={demo.logo.src}
              alt={`${demo.name} logo`}
              width={demo.logo.w}
              height={demo.logo.h}
              className="h-14 w-auto self-start"
            />
            <h3 className="font-display text-ink mt-6 text-2xl font-extrabold">{demo.name}</h3>
            <p className="text-ink-3 mt-1">{demo.tagline}</p>
            <p className="text-ink-2 mt-4 leading-relaxed">{demo.summary}</p>
            <div className="mt-5 flex flex-wrap gap-2">
              {demo.highlights.map((m) => (
                <span
                  key={m}
                  className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-semibold"
                >
                  {m}
                </span>
              ))}
            </div>
            <div className="mt-7 flex flex-wrap gap-3">
              <ButtonLink href={demo.siteUrl} external>
                Open the demo website <Icon name="external" className="size-4" />
              </ButtonLink>
              <ButtonLink href="/schools" variant="ghost" arrow>
                Take the tour
              </ButtonLink>
            </div>
          </div>
          <div className="bg-bg-tint relative p-6 sm:p-10">
            <BrowserFrame
              src="/product/demo-facilities-desktop.webp"
              alt="Facilities page of the sample school website"
              url="Facilities · Greenfield Demo School"
              sizes="(min-width: 1024px) 560px, 92vw"
            />
          </div>
        </article>
        <p className="text-ink-3 mt-6 text-center text-sm">
          Want to see your own school like this?{" "}
          <Link
            prefetch={false}
            href="/contact"
            className="text-brand font-semibold underline-offset-4 hover:underline"
          >
            Book a free demo
          </Link>
          .
        </p>
      </section>

      {/* Comparison */}
      <section className="bg-bg-soft py-20 sm:py-28">
        <div className="container-x">
          <SectionHeading
            eyebrow="Why ShikshaBlox"
            title="Not another legacy ERP with a fresh coat of paint"
            center
          />
          <div className="reveal border-line bg-card mt-12 overflow-hidden rounded-2xl border">
            <div className="border-line bg-bg-soft text-ink-3 hidden grid-cols-[1fr_1.2fr_1.2fr] border-b text-sm font-semibold md:grid">
              <div className="p-5">&nbsp;</div>
              <div className="p-5">Typical legacy ERP</div>
              <div className="text-brand p-5">ShikshaBlox</div>
            </div>
            {comparison.map(([k, a, b]) => (
              <div
                key={k}
                className="border-line grid border-b last:border-0 md:grid-cols-[1fr_1.2fr_1.2fr]"
              >
                <div className="text-ink p-5 pb-1 font-semibold md:pb-5">{k}</div>
                <div className="text-ink-3 flex gap-2 px-5 py-1 md:py-5">
                  <Icon
                    name="close"
                    className="mt-0.5 size-4 shrink-0 text-red-500"
                    strokeWidth={2.4}
                  />
                  {a}
                </div>
                <div className="text-ink flex gap-2 px-5 pt-1 pb-5 md:pt-5">
                  <Icon
                    name="check"
                    className="text-live mt-0.5 size-4 shrink-0"
                    strokeWidth={2.6}
                  />
                  {b}
                </div>
              </div>
            ))}
          </div>
          <div className="mt-8 text-center">
            <ButtonLink href="/why-shikshablox" variant="secondary" arrow>
              Why schools switch
            </ButtonLink>
          </div>
        </div>
      </section>

      {/* Pricing teaser */}
      <section className="container-x py-20 sm:py-28">
        <SectionHeading
          eyebrow="Transparent pricing"
          title="Published prices. Pay only for what you use."
          lead="Prices in INR, excluding GST. Each module is billed from the day it goes live for your school."
          center
        />
        <div className="mt-12 grid gap-5 md:grid-cols-3">
          {plans.slice(0, 3).map((p) => (
            <div
              key={p.id}
              className={`card card-hover reveal flex flex-col p-7 ${p.highlight ? "ring-brand ring-2" : ""}`}
            >
              <h3 className="font-display text-ink text-xl font-bold">{p.name}</h3>
              <p className="text-ink-3 mt-1 text-sm">{p.for}</p>
              <p className="mt-5">
                <span className="font-display text-ink text-4xl font-extrabold">{p.price}</span>{" "}
                <span className="text-ink-3">{p.period}</span>
              </p>
              {p.priceNote && <p className="text-ink-3 mt-1 text-sm">{p.priceNote}</p>}
              <ul className="text-ink-2 mt-6 flex-1 space-y-2 text-sm">
                {p.features.slice(0, 4).map((f) => (
                  <li key={f} className="flex gap-2">
                    <Icon
                      name="check"
                      className="text-brand mt-0.5 size-4 shrink-0"
                      strokeWidth={2.4}
                    />
                    {f}
                  </li>
                ))}
              </ul>
              <ButtonLink
                href={p.cta.href}
                variant={p.highlight ? "primary" : "secondary"}
                className="mt-7 w-full"
              >
                {p.cta.label}
              </ButtonLink>
            </div>
          ))}
        </div>
        <p className="mt-8 text-center">
          <Link
            prefetch={false}
            href="/pricing"
            className="text-brand inline-flex min-h-11 items-center gap-1.5 font-semibold hover:underline"
          >
            Compare all plans, including Standard, Global and Seva{" "}
            <Icon name="arrow" className="size-4" />
          </Link>
        </p>
      </section>

      {/* Onboarding */}
      <section className="bg-bg-soft py-20 sm:py-28">
        <div className="container-x">
          <SectionHeading
            eyebrow="Getting started"
            title="From demo to go-live, with our team beside you"
            lead="No big-bang migration. We set up your school, import your data, train your staff and stay with you through the first term."
          />
          <ol className="mt-12 grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {onboarding.map(([icon, title, text], i) => (
              <li key={title} className="card reveal p-6">
                <div className="flex items-center gap-3">
                  <span className="bg-brand-soft text-brand grid size-11 place-items-center rounded-xl">
                    <Icon name={icon} />
                  </span>
                  <span className="font-display text-ink-3 text-sm font-bold">Step {i + 1}</span>
                </div>
                <h3 className="font-display text-ink mt-4 text-lg font-bold">{title}</h3>
                <p className="text-ink-2 mt-2 text-sm leading-relaxed">{text}</p>
              </li>
            ))}
          </ol>
          <div className="mt-8">
            <ButtonLink href="/contact" arrow>
              Book a free demo
            </ButtonLink>
          </div>
        </div>
      </section>

      {/* FAQ */}
      <section className="container-x grid gap-10 py-20 sm:py-28 lg:grid-cols-[0.8fr_1.2fr]">
        <SectionHeading
          eyebrow="FAQ"
          title="Questions school owners ask us"
          lead={
            <>
              Can&apos;t find your answer?{" "}
              <Link
                prefetch={false}
                href="/contact"
                className="text-brand font-semibold underline-offset-4 hover:underline"
              >
                Talk to us
              </Link>
              .
            </>
          }
        />
        <FaqList items={homeFaqs} />
      </section>

      <CtaBand />
    </>
  );
}
