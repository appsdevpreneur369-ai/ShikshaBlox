import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { HealthPage } from "./health-page";

export const metadata: Metadata = { title: "Health room" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("health:manage")) redirect("/dashboard");
  return <HealthPage />;
}
