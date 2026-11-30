import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { ExternalExamsPage } from "./external-exams-page";

export const metadata: Metadata = { title: "Board entries" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("exams:manage")) redirect("/dashboard");
  return <ExternalExamsPage />;
}
