import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { ProgrammesPage } from "./programmes-page";

export const metadata: Metadata = { title: "Programmes" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("intl:teach")) redirect("/dashboard");
  return <ProgrammesPage />;
}
