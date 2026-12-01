/**
 * The visitor's address, used by the backend to limit sign-ins and public forms.
 *
 * Every proxy appends the address it received the request from to `X-Forwarded-For`, and the sender
 * can put anything in front of that. So the address is counted from the end: the last one is added by
 * the hosting platform. `hops` is the number of further proxies of our own behind it (for example 1
 * behind a Google load balancer).
 */
export function visitorAddress(headers: Headers, hops = 0): string {
  const chain = (headers.get("x-forwarded-for") ?? "")
    .split(",")
    .map((a) => a.trim())
    .filter(Boolean);
  const skip = Number.isInteger(hops) && hops > 0 ? hops : 0;
  return chain[Math.max(chain.length - 1 - skip, 0)] ?? "";
}

/**
 * Headers by which one of our web servers tells the backend who the visitor is. The backend believes
 * the address only when the shared value comes with it, so a direct caller cannot choose its own.
 */
export function visitorHeaders(
  headers: Headers,
  options: { secret?: string; hops?: number } = {},
): Record<string, string> {
  const out: Record<string, string> = {};
  const address = visitorAddress(headers, options.hops);
  if (address) out["X-Client-IP"] = address;
  if (options.secret) out["X-SB-Proxy"] = options.secret;
  return out;
}
