/**
 * What this server sends to the backend so that the limit on demo requests applies to the visitor.
 *
 * The hosting platforms append the address they received the request from to `X-Forwarded-For`, and
 * the sender can put anything in front of that, so the address is counted from the end.
 * `TRUSTED_PROXY_HOPS` is the number of further proxies after the one that saw the visitor. The
 * backend believes the address only when the shared value comes with it.
 */
export function visitorHeaders(
  headers: Headers,
  secret = process.env.SB_PROXY_SECRET,
  hops = Number(process.env.TRUSTED_PROXY_HOPS ?? 0),
): Record<string, string> {
  const chain = (headers.get("x-forwarded-for") ?? "")
    .split(",")
    .map((a) => a.trim())
    .filter(Boolean);
  const skip = Number.isInteger(hops) && hops > 0 ? hops : 0;
  const address = chain[Math.max(chain.length - 1 - skip, 0)];
  const out: Record<string, string> = {};
  if (address) out["X-Client-IP"] = address;
  if (secret) out["X-SB-Proxy"] = secret;
  return out;
}
