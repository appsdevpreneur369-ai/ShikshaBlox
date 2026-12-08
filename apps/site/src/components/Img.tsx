import type { MediaMap } from "@/lib/types";

/**
 * Responsive image from the media map: a plain <img srcset> pointing at the pre-generated
 * variants (the media pipeline already produced WebP/JPEG sizes, so no Next optimizer is needed).
 * Renders nothing when the media is missing or was withheld (e.g. no consent).
 * `placeholder` paints a soft brand colour in the image's space until the photo arrives, so a slow
 * connection shows a calm block instead of an empty gap filling in line by line. Turn it off for
 * images with transparent parts, such as logos.
 */
export function Img({
  id,
  media,
  sizes = "100vw",
  className,
  priority = false,
  placeholder = true,
  alt,
}: {
  id: string | undefined;
  media: MediaMap;
  sizes?: string;
  className?: string;
  priority?: boolean;
  placeholder?: boolean;
  alt?: string;
}) {
  const m = id ? media[id] : undefined;
  if (!m?.src) return null;
  const srcSet = m.srcset?.length
    ? [...m.srcset]
        .sort((a, b) => a.width - b.width)
        .map((s) => `${s.url} ${s.width}w`)
        .join(", ")
    : undefined;
  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={m.src}
      srcSet={srcSet}
      sizes={srcSet ? sizes : undefined}
      width={m.width}
      height={m.height}
      alt={alt ?? m.alt ?? ""}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : undefined}
      decoding="async"
      className={className}
      style={placeholder ? { backgroundColor: "var(--sb-color-primary-soft)" } : undefined}
    />
  );
}
