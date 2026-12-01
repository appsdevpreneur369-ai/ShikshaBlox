/**
 * The visitor's address, used by the backend to limit how often a form can be sent.
 *
 * Every proxy appends the address it received the request from to `X-Forwarded-For`, and the sender
 * can put anything in front of that. So the address is counted from the end: the last one is added by
 * the hosting platform. `TRUSTED_PROXY_HOPS` is the number of further proxies of our own behind it
 * (for example 1 behind a Google load balancer).
 */
export function clientIp(
  headers: Headers,
  hops = Number(process.env.TRUSTED_PROXY_HOPS ?? 0),
): string {
  const chain = (headers.get("x-forwarded-for") ?? "")
    .split(",")
    .map((a) => a.trim())
    .filter(Boolean);
  const skip = Number.isInteger(hops) && hops > 0 ? hops : 0;
  return chain[Math.max(chain.length - 1 - skip, 0)] ?? "";
}
