import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { GuidancePage } from "./guidance-page";

export const metadata: Metadata = { title: "Universities & careers" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("guidance:manage")) redirect("/dashboard");
  return <GuidancePage />;
}
