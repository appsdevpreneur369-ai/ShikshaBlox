import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { AssistantPage } from "./assistant-page";

export const metadata: Metadata = { title: "Assistant" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("ai:use")) redirect("/dashboard");
  return <AssistantPage manage={permissions.includes("ai:manage")} />;
}
