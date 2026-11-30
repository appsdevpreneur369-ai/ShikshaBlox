import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { GatePage } from "./gate-page";

export const metadata: Metadata = { title: "Gate & safety" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  const operate = permissions.includes("gate:operate");
  const manage = permissions.includes("gate:manage");
  if (!operate && !permissions.includes("attendance:mark")) redirect("/dashboard");
  return <GatePage operate={operate} manage={manage} />;
}
