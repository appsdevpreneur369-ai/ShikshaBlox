import { NextResponse, type NextRequest } from "next/server";
import { clientIp } from "@/lib/client-ip";
import { normaliseHost } from "@/lib/host";

const API = process.env.API_INTERNAL_URL ?? "http://localhost:8080";
const ALLOWED = /^(register|events\/[0-9a-f-]{36}\/replies)$/;

/**
 * Same-origin endpoint for the alumni page's forms: forwards to the backend with the school's host
 * and the visitor's address for rate limiting.
 */
export async function POST(request: NextRequest, ctx: { params: Promise<{ path: string[] }> }) {
  const action = (await ctx.params).path.join("/");
  const host = normaliseHost(
    request.headers.get("x-forwarded-host") ?? request.headers.get("host"),
  );
  if (!host || !ALLOWED.test(action)) {
    return NextResponse.json({ detail: "Not found" }, { status: 404 });
  }
  const body = await request.text();
  if (body.length > 4000) return NextResponse.json({ detail: "Too large" }, { status: 413 });
  try {
    const res = await fetch(
      `${API}/api/public/v1/alumni/${action}?host=${encodeURIComponent(host)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Client-IP": clientIp(request.headers) },
        body,
        cache: "no-store",
      },
    );
    const text = await res.text();
    return new NextResponse(text || "{}", {
      status: res.status,
      headers: { "Content-Type": "application/json" },
    });
  } catch {
    return NextResponse.json(
      { detail: "The school could not be reached. Please try again." },
      { status: 502 },
    );
  }
}
