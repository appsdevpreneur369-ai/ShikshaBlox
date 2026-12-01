import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { FacilitiesPage } from "./facilities-page";

export const metadata: Metadata = { title: "Facilities" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("staff:self")) redirect("/dashboard");
  return <FacilitiesPage manage={permissions.includes("facilities:manage")} />;
}
