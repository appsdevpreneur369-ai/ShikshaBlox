import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { StaffPage } from "./staff-page";

export const metadata: Metadata = { title: "Staff" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("hr:manage")) redirect("/dashboard");
  return <StaffPage />;
}
