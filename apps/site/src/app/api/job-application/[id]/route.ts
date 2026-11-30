import { NextResponse, type NextRequest } from "next/server";
import { normaliseHost } from "@/lib/host";

const API = process.env.API_INTERNAL_URL ?? "http://localhost:8080";
/** Two files of up to 5 MB each, plus the form fields. */
const MAX_BYTES = 11 * 1024 * 1024;

const tooLarge = () =>
  NextResponse.json({ detail: "The files are too large. Attach smaller copies." }, { status: 413 });

/**
 * Same-origin endpoint for the job application form: forwards to the backend with the school's host
 * and the visitor IP for rate limiting.
 */
export async function POST(request: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const host = normaliseHost(
    request.headers.get("x-forwarded-host") ?? request.headers.get("host"),
  );
  const type = request.headers.get("content-type") ?? "";
  if (!host || !/^[0-9a-f-]{36}$/i.test(id) || !type.startsWith("multipart/form-data")) {
    return NextResponse.json({ detail: "Bad request" }, { status: 400 });
  }
  if (Number(request.headers.get("content-length") ?? 0) > MAX_BYTES) return tooLarge();
  const body = await request.arrayBuffer();
  if (body.byteLength > MAX_BYTES) return tooLarge();
  // The last address is added by the hosting platform; earlier ones can be made up by the sender.
  const ip = request.headers.get("x-forwarded-for")?.split(",").at(-1)?.trim() ?? "";
  try {
    const res = await fetch(
      `${API}/api/public/v1/careers/${id}/applications?host=${encodeURIComponent(host)}`,
      {
        method: "POST",
        headers: { "Content-Type": type, "X-Client-IP": ip },
        body,
        cache: "no-store",
      },
    );
    return new NextResponse((await res.text()) || "{}", {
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
