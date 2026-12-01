"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useId, useState } from "react";
import type { NavItem } from "@/data/site";
import { Icon } from "./Icon";

/**
 * Mobile menu: a panel under the header that scrolls on its own. The page is never scroll-locked,
 * and every link (including sub-links) is visible without extra taps.
 */
export function MobileNav({ items }: { items: NavItem[] }) {
  const [open, setOpen] = useState(false);
  const [lastPath, setLastPath] = useState<string | null>(null);
  const pathname = usePathname();
  const id = useId();

  // Close after navigation (state is derived during render, no effect needed).
  if (pathname !== lastPath) {
    setLastPath(pathname);
    if (open) setOpen(false);
  }

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  return (
    <div className="lg:[@media(hover:hover)]:hidden">
      <button
        type="button"
        className="border-line bg-card text-ink grid size-11 place-items-center rounded-full border"
        aria-expanded={open}
        aria-controls={id}
        aria-label={open ? "Close menu" : "Open menu"}
        onClick={() => setOpen((v) => !v)}
      >
        <Icon name={open ? "close" : "menu"} className="size-5" />
      </button>
      <div
        id={id}
        hidden={!open}
        className="border-line bg-bg fixed inset-x-0 top-[4.25rem] bottom-0 z-40 overflow-y-auto overscroll-contain border-t px-4 pt-4 pb-10"
      >
        <nav aria-label="Mobile">
          <ul className="space-y-1">
            {items.map((item) => (
              <li key={item.label}>
                {item.children ? (
                  <div className="py-2">
                    <p className="text-ink-3 px-3 pb-1 text-xs font-bold tracking-[0.08em] uppercase">
                      {item.label}
                    </p>
                    <ul>
                      {item.children.map((c) => (
                        <li key={c.href}>
                          <Link
                            prefetch={false}
                            href={c.href}
                            className="text-ink hover:bg-bg-soft flex min-h-12 items-center justify-between rounded-xl px-3 text-[1.02rem] font-medium"
                          >
                            {c.label}
                            {c.note && <span className="text-ink-3 ml-3 text-xs">{c.note}</span>}
                          </Link>
                        </li>
                      ))}
                    </ul>
                  </div>
                ) : (
                  <Link
                    prefetch={false}
                    href={item.href}
                    className="text-ink hover:bg-bg-soft flex min-h-12 items-center rounded-xl px-3 text-[1.02rem] font-semibold"
                  >
                    {item.label}
                  </Link>
                )}
              </li>
            ))}
          </ul>
          <div className="border-line mt-6 grid gap-3 border-t pt-6">
            <Link
              prefetch={false}
              href="/contact"
              className="bg-brand text-brand-ink flex min-h-12 items-center justify-center rounded-full font-semibold"
            >
              Book a free demo
            </Link>
            <Link
              prefetch={false}
              href="/schools"
              className="border-line text-ink flex min-h-12 items-center justify-center rounded-full border font-semibold"
            >
              See a live school website
            </Link>
          </div>
        </nav>
      </div>
    </div>
  );
}
