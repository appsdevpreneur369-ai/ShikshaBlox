/**
 * Shown at once when a visitor opens another page, until that page arrives (the header and footer
 * stay in place). It mirrors the usual page shape: a title band, then text and a picture.
 */
export default function Loading() {
  return (
    <div aria-busy="true" aria-live="polite">
      <span className="sr-only">Loading page…</span>
      <section className="bg-primary-soft">
        <div className="sb-container py-14 md:py-20">
          <div className="sb-skeleton mb-4 h-4 w-32" />
          <div className="sb-skeleton h-10 w-3/4 max-w-xl sm:h-12" />
        </div>
      </section>
      <div className="sb-container grid gap-10 py-12 md:grid-cols-2 md:py-16">
        <div className="space-y-3">
          <div className="sb-skeleton h-5 w-full" />
          <div className="sb-skeleton h-5 w-11/12" />
          <div className="sb-skeleton h-5 w-4/5" />
          <div className="sb-skeleton h-5 w-full" />
          <div className="sb-skeleton h-5 w-2/3" />
        </div>
        <div className="sb-skeleton aspect-[4/3] w-full" />
      </div>
    </div>
  );
}
