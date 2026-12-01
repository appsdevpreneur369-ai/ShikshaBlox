import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { ActivitiesPage } from "./activities-page";

export const metadata: Metadata = { title: "Activities" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("activities:take")) redirect("/dashboard");
  return <ActivitiesPage />;
}
