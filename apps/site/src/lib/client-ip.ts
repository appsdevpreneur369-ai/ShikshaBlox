import { visitorAddress, visitorHeaders as proxyHeaders } from "@shikshablox/api-client";

const ownProxies = () => Number(process.env.TRUSTED_PROXY_HOPS ?? 0);

/** The visitor's address; see `visitorAddress` for why it is counted from the end. */
export function clientIp(headers: Headers, hops = ownProxies()): string {
  return visitorAddress(headers, hops);
}

/** What a route sends to the backend so that its limits apply to the visitor, not to this server. */
export function visitorHeaders(headers: Headers): Record<string, string> {
  return proxyHeaders(headers, { secret: process.env.SB_PROXY_SECRET, hops: ownProxies() });
}
