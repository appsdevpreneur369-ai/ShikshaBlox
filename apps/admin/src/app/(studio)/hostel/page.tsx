import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { HostelPage } from "./hostel-page";

export const metadata: Metadata = { title: "Hostel" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("hostel:run")) redirect("/dashboard");
  return <HostelPage />;
}
