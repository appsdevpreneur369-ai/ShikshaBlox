import { ButtonLink } from "@/components/ui";

export default function NotFound() {
  return (
    <section className="bg-mesh">
      <div className="container-x flex min-h-[60vh] flex-col items-center justify-center py-20 text-center">
        <p className="font-display text-brand text-7xl font-extrabold">404</p>
        <h1 className="font-display text-ink mt-4 text-3xl font-extrabold sm:text-4xl">
          This page has left the classroom
        </h1>
        <p className="text-ink-2 mt-3 max-w-md text-lg">
          The page you&apos;re looking for doesn&apos;t exist or has moved.
        </p>
        <div className="mt-8 flex flex-wrap justify-center gap-3">
          <ButtonLink href="/" arrow>
            Back to home
          </ButtonLink>
          <ButtonLink href="/features" variant="secondary">
            Explore features
          </ButtonLink>
        </div>
      </div>
    </section>
  );
}
