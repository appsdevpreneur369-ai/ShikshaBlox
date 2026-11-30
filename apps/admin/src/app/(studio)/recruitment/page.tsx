import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { RecruitmentPage } from "./recruitment-page";

export const metadata: Metadata = { title: "Recruitment" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("recruitment:manage")) redirect("/dashboard");
  return <RecruitmentPage canApprove={permissions.includes("recruitment:approve")} />;
}
