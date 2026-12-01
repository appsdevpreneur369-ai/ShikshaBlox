import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { LearningPage } from "./learning-page";

export const metadata: Metadata = { title: "Learning" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("lms:teach")) redirect("/dashboard");
  return <LearningPage />;
}
