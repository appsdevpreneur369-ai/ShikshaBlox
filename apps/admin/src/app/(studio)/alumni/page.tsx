import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { AlumniPage } from "./alumni-page";

export const metadata: Metadata = { title: "Alumni" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("alumni:manage")) redirect("/dashboard");
  return <AlumniPage />;
}
