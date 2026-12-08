"use client";

import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";

/**
 * A thin bar at the top of the screen that starts the moment a visitor taps a link to another
 * page of the site and finishes when the new page is shown. Without it a slow connection looks
 * like a frozen site. Links that open elsewhere (new tab, other sites, downloads, #anchors on the
 * same page) are ignored.
 */
export function NavProgress() {
  const pathname = usePathname();
  const [state, setState] = useState<"idle" | "loading" | "done">("idle");
  const started = useRef<string | null>(null);

  useEffect(() => {
    const onClick = (e: MouseEvent) => {
      if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey)
        return;
      const a = (e.target as HTMLElement | null)?.closest("a");
      if (!a || !a.href || a.target === "_blank" || a.hasAttribute("download")) return;
      const url = new URL(a.href, location.href);
      if (url.origin !== location.origin) return;
      if (url.pathname === location.pathname) return; // same page (or a #section of it)
      started.current = location.pathname;
      setState("loading");
    };
    // The browser's back and forward buttons also load another page.
    const onPop = () => {
      started.current = location.pathname;
      setState("loading");
    };
    document.addEventListener("click", onClick, true);
    window.addEventListener("popstate", onPop);
    return () => {
      document.removeEventListener("click", onClick, true);
      window.removeEventListener("popstate", onPop);
    };
  }, []);

  // The new page is on screen: finish the bar, then hide it.
  useEffect(() => {
    if (started.current === null) return;
    started.current = null;
    setState("done");
    const t = setTimeout(() => setState("idle"), 350);
    return () => clearTimeout(t);
  }, [pathname]);

  // Never leave a bar running forever (for example when a link leads to a file download).
  useEffect(() => {
    if (state !== "loading") return;
    const t = setTimeout(() => setState("idle"), 30000);
    return () => clearTimeout(t);
  }, [state]);

  if (state === "idle") return null;
  return (
    <div
      className="sb-nav-progress"
      data-state={state}
      role="progressbar"
      aria-label="Loading page"
    >
      <span />
    </div>
  );
}
