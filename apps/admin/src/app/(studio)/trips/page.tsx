import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { TripsPage } from "./trips-page";

export const metadata: Metadata = { title: "Excursions" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("trips:run")) redirect("/dashboard");
  return <TripsPage />;
}
