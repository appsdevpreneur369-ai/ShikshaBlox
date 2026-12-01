import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { ItPage } from "./it-page";

export const metadata: Metadata = { title: "IT desk" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("staff:self")) redirect("/dashboard");
  return <ItPage manage={permissions.includes("it:manage")} />;
}
