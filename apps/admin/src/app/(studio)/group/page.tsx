import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { GroupPage } from "./group-page";

export const metadata: Metadata = { title: "Group" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("group:manage")) redirect("/dashboard");
  return <GroupPage />;
}
