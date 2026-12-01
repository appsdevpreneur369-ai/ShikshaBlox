import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { StorePage } from "./store-page";

export const metadata: Metadata = { title: "School store" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("store:sell")) redirect("/dashboard");
  return <StorePage manage={permissions.includes("store:manage")} />;
}
