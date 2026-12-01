import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { AnalyticsPage } from "./analytics-page";

export const metadata: Metadata = { title: "Analytics" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("analytics:view")) redirect("/dashboard");
  return <AnalyticsPage />;
}
