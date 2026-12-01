import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { SafeguardingPage } from "./safeguarding-page";

export const metadata: Metadata = { title: "Safeguarding" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("staff:self")) redirect("/dashboard");
  return <SafeguardingPage />;
}
