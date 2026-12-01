/** Calls the parent portal's same-origin bridge. */
export async function call<T>(
  path: string,
  method = "GET",
  body?: unknown,
): Promise<{ ok: boolean; status: number; data?: T; message?: string }> {
  try {
    const res = await fetch(`/api/portal/${path}`, {
      method,
      headers: { "Content-Type": "application/json", "X-Portal": "1" },
      body: body === undefined ? undefined : JSON.stringify(body),
      cache: "no-store",
    });
    const data = (await res.json().catch(() => undefined)) as (T & { detail?: string }) | undefined;
    if (res.ok) return { ok: true, status: res.status, data };
    return {
      ok: false,
      status: res.status,
      message:
        res.status === 429
          ? "Too many attempts. Please wait 15 minutes and try again."
          : (data?.detail ?? "Something went wrong. Please try again."),
    };
  } catch {
    return {
      ok: false,
      status: 0,
      message: "We could not reach the school. Please check your connection.",
    };
  }
}
