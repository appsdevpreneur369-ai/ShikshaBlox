import { visitorHeaders } from "@shikshablox/api-client";

/**
 * What the Studio server sends to the backend so that sign-in limits and the audit log carry the
 * person's address and not this server's.
 */
export function fromVisitor(headers: Headers): Record<string, string> {
  return visitorHeaders(headers, {
    secret: process.env.SB_PROXY_SECRET,
    hops: Number(process.env.TRUSTED_PROXY_HOPS ?? 0),
  });
}
