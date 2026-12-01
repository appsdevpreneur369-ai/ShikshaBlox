import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { IntegrationsPage } from "./integrations-page";

export const metadata: Metadata = { title: "Integrations" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("integrations:manage")) redirect("/dashboard");
  return <IntegrationsPage />;
}
